package ua.olex.library.windows.games

/**
 * Valve's KeyValues text, as Steam writes `libraryfolders.vdf`, `appmanifest_*.acf` and `localconfig.vdf`. Keys are
 * matched without regard to case, as Steam itself does ("apps" and "Apps" both occur).
 */
class Vdf private constructor(private val entries: List<Pair<String, Any>>) {
    /** The text value of [key], or null when it is missing or a block. */
    fun text(key: String): String? = entries.firstOrNull { it.first.equals(key, ignoreCase = true) }?.second as? String

    /** The block at [key], or null. */
    fun block(key: String): Vdf? = entries.firstOrNull { it.first.equals(key, ignoreCase = true) }?.second as? Vdf

    /** The block found by following [keys] one level at a time. */
    fun path(vararg keys: String): Vdf? = keys.fold(this as Vdf?) { node, key -> node?.block(key) }

    /** Every key at this level, in file order. */
    val keys: List<String> get() = entries.map { it.first }

    /** Every child block with its key. */
    val blocks: List<Pair<String, Vdf>> get() = entries.mapNotNull { (k, v) -> (v as? Vdf)?.let { k to it } }

    companion object {
        fun parse(text: String): Vdf = Reader(text).block(top = true)
    }

    private class Reader(private val text: String) {
        private var at = 0

        fun block(top: Boolean): Vdf {
            val entries = mutableListOf<Pair<String, Any>>()
            while (true) {
                val key = token() ?: if (top) break else throw IllegalArgumentException("Unclosed block")
                if (key === CLOSE) {
                    require(!top) { "Unexpected }" }
                    break
                }
                require(key !== OPEN) { "A block needs a key" }
                val value = token() ?: throw IllegalArgumentException("No value for $key")
                entries += key to when {
                    value === OPEN -> block(top = false)
                    value === CLOSE -> throw IllegalArgumentException("No value for $key")
                    else -> value
                }
                // A conditional such as [$WIN32] may follow a value; it is not needed here.
                skipSpace()
                if (at < text.length && text[at] == '[') at = text.indexOf(']', at).let { if (it < 0) text.length else it + 1 }
            }
            return Vdf(entries)
        }

        private fun skipSpace() {
            while (at < text.length) {
                val c = text[at]
                when {
                    c.isWhitespace() -> at++
                    c == '/' && text.startsWith("//", at) -> at = text.indexOf('\n', at).let { if (it < 0) text.length else it }
                    else -> return
                }
            }
        }

        /** The next string, or [OPEN] / [CLOSE] for braces; null at the end of the text. */
        private fun token(): String? {
            skipSpace()
            if (at >= text.length) return null
            return when (val c = text[at]) {
                '{' -> { at++; OPEN }
                '}' -> { at++; CLOSE }
                '"' -> {
                    at++
                    val out = StringBuilder()
                    while (at < text.length && text[at] != '"') {
                        val ch = text[at++]
                        if (ch == '\\' && at < text.length) {
                            when (val e = text[at++]) {
                                'n' -> out.append('\n')
                                't' -> out.append('\t')
                                else -> out.append(e)
                            }
                        } else out.append(ch)
                    }
                    at++
                    out.toString()
                }
                else -> {
                    val start = at
                    while (at < text.length && !text[at].isWhitespace() && text[at] != '{' && text[at] != '}' && text[at] != '"') at++
                    if (start == at) { at++; c.toString() } else text.substring(start, at)
                }
            }
        }
    }
}

// Braces are returned as these markers; a quoted "{" can never be confused with them because quotes are stripped
// into fresh strings, and these are compared by identity below.
private val OPEN = String(charArrayOf('{'))
private val CLOSE = String(charArrayOf('}'))
