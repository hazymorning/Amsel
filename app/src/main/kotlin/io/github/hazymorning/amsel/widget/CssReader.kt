package io.github.hazymorning.amsel.widget

internal enum class CssScheme { Both, Light, Dark }

internal class CssDeclaration(
    val selector: String,
    val property: String,
    val value: String,
    val important: Boolean,
    val scheme: CssScheme,
    val line: Int,
)

/**
 * Tells what keeps a rule from being read: a selector other than the parts ([CssParts]), another at-rule, a brace too
 * many or too few. Reads in time linear in the text's length, whatever the text.
 */
internal class CssReader(source: String) {
    private val blanked = Blanked(source)

    private val text = blanked.masked

    private val plain = blanked.plain
    private val breaks = source.indices.filter { source[it] == '\n' }.toIntArray()
    val declarations = mutableListOf<CssDeclaration>()
    val problems = mutableListOf<CssProblem>()

    init {
        rules(0, text.length, CssScheme.Both)
    }

    private fun rules(start: Int, end: Int, scheme: CssScheme) {
        var at = start
        while (true) {
            at = skipSpace(at, end)
            if (at >= end) return
            val stop = indexOfAny(at, end, '{', ';', '}')
            when {
                stop == end -> return problem(at, CssProblem.Kind.Brace)

                text[stop] == '{' -> {
                    val close = closingBracket(text, stop, end) ?: end
                    // As in CSS, a block left open ends with the sheet; unlike CSS, it is told.
                    if (close == end) problem(stop, CssProblem.Kind.Brace)
                    block(plain.substring(at, stop).trim(), at, stop + 1, close, scheme)
                    at = close + 1
                }

                else -> {
                    // A statement such as @import is never followed, or a } without its {.
                    problem(at, if (text[at] == '@') CssProblem.Kind.AtRule else CssProblem.Kind.Brace)
                    at = stop + 1
                }
            }
        }
    }

    private fun block(prelude: String, at: Int, start: Int, end: Int, scheme: CssScheme) {
        when {
            prelude.isEmpty() -> problem(at, CssProblem.Kind.Brace)

            prelude.startsWith(MEDIA, ignoreCase = true) && scheme == CssScheme.Both -> {
                val inner = schemeOf(prelude.substring(MEDIA.length)) ?: return problem(at, CssProblem.Kind.AtRule)
                rules(start, end, inner)
            }

            prelude.startsWith('@') -> problem(at, CssProblem.Kind.AtRule)

            else -> {
                val parts = mutableListOf<String>()
                var from = at
                for (piece in prelude.split(',')) {
                    val selector = piece.trim()
                    val own = from + piece.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
                    if (selector in CssParts) {
                        parts += selector
                    } else {
                        problem(own, CssProblem.Kind.Part, selector.ifEmpty { prelude })
                    }
                    from += piece.length + 1
                }
                declarations(start, end, parts.distinct(), scheme)
            }
        }
    }

    private fun declarations(start: Int, end: Int, selectors: List<String>, scheme: CssScheme) {
        var at = start
        while (at < end) {
            val stop = indexOfAny(at, end, ';', '{')
            if (stop < end && text[stop] == '{') {
                // A rule within a rule, as CSS nesting writes it, is not read.
                problem(skipSpace(at, stop), CssProblem.Kind.Brace)
                at = (closingBracket(text, stop, end) ?: end) + 1
                continue
            }
            declaration(at, stop, selectors, scheme)
            at = stop + 1
        }
    }

    private fun declaration(start: Int, end: Int, selectors: List<String>, scheme: CssScheme) {
        val from = skipSpace(start, end)
        if (from >= end) return
        val written = plain.substring(from, end).trim()
        val colon = written.indexOf(':')
        if (colon <= 0) return problem(from, CssProblem.Kind.Property, written)
        val name = written.substring(0, colon).trim().let { if (it.startsWith("--")) it else it.lowercase() }
        val (value, important) = important(written.substring(colon + 1).trim())
        val property = if (name == "background-color") BACKGROUND else name
        for (selector in selectors) {
            declarations += CssDeclaration(selector, property, value, important, scheme, lineOf(from))
        }
    }

    private fun important(value: String): Pair<String, Boolean> {
        if (!value.endsWith(IMPORTANT, ignoreCase = true)) return value to false
        val before = value.dropLast(IMPORTANT.length).trimEnd()
        return if (before.endsWith('!')) before.dropLast(1).trimEnd() to true else value to false
    }

    private fun indexOfAny(from: Int, end: Int, vararg wanted: Char): Int {
        for (at in from until end) if (text[at] in wanted) return at
        return end
    }

    private fun skipSpace(from: Int, end: Int): Int {
        var at = from
        while (at < end && text[at].isWhitespace()) at++
        return at
    }

    private fun lineOf(position: Int): Int {
        val found = breaks.binarySearch(position)
        return 1 + if (found >= 0) found else -(found + 1)
    }

    private fun problem(position: Int, kind: CssProblem.Kind, what: String = "") {
        problems += CssProblem(lineOf(position), kind, what)
    }
}

/** Only light and dark: no other media condition can be known when a launcher draws the widget. */
private fun schemeOf(condition: String): CssScheme? = when (condition.filterNot { it.isWhitespace() }.lowercase()) {
    "(prefers-color-scheme:light)" -> CssScheme.Light
    "(prefers-color-scheme:dark)" -> CssScheme.Dark
    else -> null
}

private class Blanked(source: String) {
    val plain: String
    val masked: String

    init {
        val plain = StringBuilder(source)
        val masked = StringBuilder(source)
        var at = 0
        while (at < source.length) {
            at = when {
                source.startsWith("/*", at) -> {
                    val end = source.indexOf("*/", at + 2).let { if (it < 0) source.length else it + 2 }
                    for (i in at until end) {
                        if (source[i] != '\n') {
                            plain[i] = ' '
                            masked[i] = ' '
                        }
                    }
                    end
                }

                source[at] == '"' || source[at] == '\'' -> maskString(source, masked, at)

                else -> at + 1
            }
        }
        this.plain = plain.toString()
        this.masked = masked.toString()
    }
}

private fun maskString(source: String, masked: StringBuilder, open: Int): Int {
    val quote = source[open]
    var at = open + 1
    while (at < source.length && source[at] != quote && source[at] != '\n') {
        val escaped = source[at] == '\\' && at + 1 < source.length && source[at + 1] != '\n'
        masked[at] = MASK
        if (escaped) masked[at + 1] = MASK
        at += if (escaped) 2 else 1
    }
    return at + 1
}

private const val MEDIA = "@media"
private const val IMPORTANT = "important"
private const val MASK = 'x'
