package io.github.hazymorning.amsel.widget

import io.github.hazymorning.amsel.widget.CssProblem.Kind

/**
 * The declarations that hold by day or at night, later ones and !important ones winning, each var() replaced by the
 * custom property its part reads: as in CSS.
 */
internal class CssCascade(
    declarations: List<CssDeclaration>,
    scheme: CssScheme,
    private val problems: MutableSet<CssProblem>,
    /** The phone's custom properties ([SystemTokens]) for [scheme]. */
    tokens: Map<String, String> = emptyMap(),
) {
    private val held = HashMap<Pair<String, String>, CssDeclaration>()

    /** Each custom property's value on the part that holds it, var() replaced; absent where it has none. */
    private val customs = HashMap<Pair<String, String>, String>()

    init {
        // Held before the sheet's own, so any the sheet declares replaces the phone's.
        for ((name, value) in tokens) held[ROOT to name] = CssDeclaration(ROOT, name, value, false, CssScheme.Both, 0)
        for (declaration in declarations) {
            if (declaration.scheme != CssScheme.Both && declaration.scheme != scheme) continue
            val key = declaration.selector to declaration.property
            val earlier = held[key]
            if (earlier == null || declaration.important || !earlier.important) held[key] = declaration
        }
        resolveCustoms()
    }

    fun colors(): Map<InkRole, Int> = buildMap {
        for (role in InkRole.entries) {
            val (value, line) = value(role.part, role.property) ?: continue
            val color = colorOf(role.property, value)
            if (color == null) problems += CssProblem(line, Kind.Value, value) else put(role, color)
        }
    }

    /** The corners or the bird: the same by day and at night, since a launcher's theme cannot change them. */
    fun <T : Any> shape(part: String, property: String, night: CssCascade, read: (String) -> T?): T? {
        val (value, line) = value(part, property) ?: return null
        val shape = read(value)
        if (shape == null) {
            problems += CssProblem(line, Kind.Value, value)
        } else if (night.value(part, property)?.first?.let(read) != shape) {
            problems += CssProblem(line, Kind.Shape)
        }
        return shape
    }

    /** [property]'s value on [part], each var() replaced, and its line; null where it is left to Amsel. */
    private fun value(part: String, property: String): Pair<String, Int>? {
        val declared = held[part to property] ?: return null
        var missing: String? = null
        val value = substituted(declared.value, part) { missing = it }
        val line = declared.line
        val unset = missing
        // Without a var() to blame, the value grew too long.
        val problem = when {
            value == null && unset != null -> CssProblem(line, Kind.Unset, unset)
            value == null -> CssProblem(line, Kind.Value, declared.value)
            value.isBlank() -> CssProblem(line, Kind.Unset, declared.value)
            else -> null
        }
        problem?.let { problems += it }
        return value?.takeIf { problem == null && !isCssWide(it) }?.let { it to line }
    }

    /**
     * Works the custom properties out in rounds, each once those its var() name, in fallbacks too, are worked out.
     * As in CSS, one on a circle of var() has no value; here neither has one leading into a circle, nor one more
     * than [MAX_DEPTH] deep.
     */
    private fun resolveCustoms() {
        var waiting: Map<Pair<String, String>, CssDeclaration> = held.filterKeys { it.second.startsWith("--") }
        val named = waiting.mapValues { (key, declared) -> named(declared.value, key.first) }
        repeat(MAX_DEPTH) {
            val ready = waiting.filterKeys { key -> named.getValue(key).none { it in waiting } }
            if (ready.isEmpty()) return
            for ((key, declared) in ready) substituted(declared.value, key.first)?.let { customs[key] = it }
            waiting = waiting - ready.keys
        }
    }

    /** The custom properties [value]'s var() look up from [part], in fallbacks too. */
    private fun named(value: String, part: String): Set<Pair<String, String>> = buildSet {
        for (call in varCalls(value).orEmpty()) {
            holder(call.name, part)?.let(::add)
            call.fallback?.let { addAll(named(it, part)) }
        }
    }

    /** Where [part] finds the custom property [name]: on itself, or as inherited from the widget, then :root. */
    private fun holder(name: String, part: String): Pair<String, String>? {
        val chain = when (part) {
            ROOT -> listOf(ROOT)
            WIDGET -> listOf(WIDGET, ROOT)
            else -> listOf(part, WIDGET, ROOT)
        }
        return chain.map { it to name }.firstOrNull { it in held }
    }

    /**
     * [value] with each var() replaced as [part] reads it; null where one has neither a value nor a fallback, which
     * [missing] is told, or where the value grows past [MAX_VALUE].
     */
    private fun substituted(value: String, part: String, missing: (String) -> Unit = {}): String? {
        val out = StringBuilder()
        var at = 0
        for (call in varCalls(value) ?: return null) {
            val custom = holder(call.name, part)?.let(customs::get)
            val replaced = when {
                custom != null -> custom

                call.fallback != null -> substituted(call.fallback, part, missing) ?: return null

                else -> {
                    missing("var(${call.name})")
                    return null
                }
            }
            out.append(value, at, call.start).append(replaced)
            if (out.length > MAX_VALUE) return null
            at = call.end
        }
        out.append(value, at, value.length)
        return out.takeIf { it.length <= MAX_VALUE }?.toString()
    }
}

/** Longer than any colour, with room for spaces; it also keeps var() from growing a value without end. */
private const val MAX_VALUE = 256

/** Far deeper than a palette's custom properties go; it bounds the rounds. */
private const val MAX_DEPTH = 32
