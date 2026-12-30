package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.api.isLocal
import java.net.InetAddress
import java.net.UnknownHostException

/** For the log: without the server's address, tokens, ids and the names of headphones, which often name their owner. */
internal fun String.withoutPrivateParts(): String = replace(LongId, "‹id›")
    .replace(IpAddress) { if (isLocal(it.value)) "‹local address›" else "‹public address›" }
    .replace(HostName, "‹host›")
    .replace(AudioDevice, "‹device›")

private fun isLocal(address: String): Boolean = try {
    InetAddress.getByName(address).isLocal()
} catch (e: UnknownHostException) {
    false
}

// The id a crash of a release build carries leads to its line numbers.
private val LongId = Regex("""(?<![\w-])(?!r8-map-id-)(?=[\w-]*\d)[\w-]{32,}""")

private val IpAddress = run {
    val byte = """(?:25[0-5]|2[0-4]\d|1?\d?\d)"""
    val group = "[0-9a-f]{1,4}"
    Regex(
        """(?<![\w.])$byte(?:\.$byte){3}(?![\w.]*\w)""" +
            """|(?<![\w:])(?:$group:){7}$group(?![\w:])""" +
            """|(?<![\w:])(?:$group(?::$group)*)?::(?:$group(?::$group)*)?(?![\w:])""",
    )
}

/** In a url, quoted, before its address, or by its form; a class or a file in a stack trace is none. */
private val HostName = Regex(
    """(?<=://)[\w.-]+|(?<=host ")[^"]+|[\w.-]+(?=/‹(?:local|public) address›)""" +
        """|(?<![\w.$/-])(?!io\.github\.hazymorning)(?:[a-z0-9][a-z0-9-]*\.)+[a-z]{2,}(?![\w$-]|\.\w)""",
)

private val AudioDevice = Regex("""(?<=routed to ).*(?= type=)""")
