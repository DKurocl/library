package ua.olex.library.windows.games

import java.util.concurrent.TimeUnit

/** Read-only view of the Windows registry, by full key paths such as `HKLM\SOFTWARE\WOW6432Node\GOG.com\Games`. */
interface Registry {
    /** The values of [key] by name (the default value is named "(Default)"), or null when the key does not exist. */
    fun values(key: String): Map<String, String>?

    /** The names of [key]'s sub-keys. */
    fun children(key: String): List<String>
}

/** The registry as `reg query <key> /s` prints it; used for the live registry and for recorded dumps in tests. */
class RegDump(text: String) : Registry {
    private val keys = LinkedHashMap<String, MutableMap<String, String>>()

    init {
        var current: MutableMap<String, String>? = null
        for (raw in text.lineSequence()) {
            val line = raw.trimEnd('\r')
            if (line.isBlank()) continue
            if (line.startsWith("HKEY_")) {
                current = keys.getOrPut(normal(line.trim())) { linkedMapOf() }
                continue
            }
            val match = VALUE.matchEntire(line) ?: continue
            current?.put(match.groupValues[1], match.groupValues[3])
        }
    }

    override fun values(key: String): Map<String, String>? = keys[normal(key)]

    override fun children(key: String): List<String> {
        val prefix = normal(key) + "\\"
        return keys.keys.filter { it.startsWith(prefix) && it.indexOf('\\', prefix.length) < 0 }.map { original(it.substring(prefix.length)) }
    }

    // Names keep their case for display; lookups ignore it, as Windows does.
    private val names = HashMap<String, String>().also { map ->
        text.lineSequence().map { it.trim() }.filter { it.startsWith("HKEY_") }.forEach { full ->
            full.split('\\').forEach { part -> map.putIfAbsent(part.uppercase(), part) }
        }
    }

    private fun original(upper: String): String = names[upper] ?: upper

    companion object {
        private val VALUE = Regex("^ {4}(.*?) {4}(REG_[A-Z_]+)(?: {4}(.*))?$")
        private val ROOTS = mapOf("HKLM" to "HKEY_LOCAL_MACHINE", "HKCU" to "HKEY_CURRENT_USER", "HKCR" to "HKEY_CLASSES_ROOT", "HKU" to "HKEY_USERS")

        /** Full root names, no trailing separator, upper case. */
        fun normal(key: String): String {
            val trimmed = key.trim().trimEnd('\\')
            val root = trimmed.substringBefore('\\')
            val full = ROOTS[root.uppercase()] ?: root.uppercase()
            val rest = trimmed.substringAfter('\\', "")
            return (if (rest.isEmpty()) full else "$full\\$rest").uppercase()
        }
    }
}

/** This PC's registry, read with Windows' own `reg.exe`; each key asked for is read once, with its sub-keys. */
class WindowsRegistry : Registry {
    private val dumps = HashMap<String, RegDump?>()

    @Synchronized
    private fun dumpFor(key: String): RegDump? {
        val normal = RegDump.normal(key)
        // A dump of a parent already holds this key.
        dumps.entries.firstOrNull { (k, v) -> v != null && (normal == k || normal.startsWith("$k\\")) }?.let { return it.value }
        return dumps.getOrPut(normal) { query(key) }
    }

    override fun values(key: String): Map<String, String>? = dumpFor(key)?.values(key)
    override fun children(key: String): List<String> = dumpFor(key)?.children(key).orEmpty()

    private fun query(key: String): RegDump? = runCatching {
        // UTF-8 output, so names in any language survive; reg.exe otherwise prints in the console's code page.
        val process = ProcessBuilder("cmd.exe", "/d", "/c", "chcp 65001 >nul & reg.exe query \"${key.replace("\"", "")}\" /s")
            .redirectErrorStream(false).start()
        process.outputStream.close()
        val text = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        process.errorStream.close()
        if (!process.waitFor(20, TimeUnit.SECONDS)) { process.destroy(); return null }
        if (process.exitValue() != 0) null else RegDump(text)
    }.getOrNull()
}
