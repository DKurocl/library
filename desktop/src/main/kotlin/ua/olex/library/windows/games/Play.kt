package ua.olex.library.windows.games

import java.io.File

/** Starts [launch]: a store link through Windows' own handler, or the program in its folder. */
fun start(launch: Launch) {
    val process = when (launch) {
        is Launch.Link -> ProcessBuilder("rundll32.exe", "url.dll,FileProtocolHandler", launch.uri)
        is Launch.Program -> ProcessBuilder(listOf(launch.exe) + launch.args)
            .directory(File(launch.dir ?: File(launch.exe).parent ?: "."))
    }
    process.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
}

/** The full paths of the programs running now, as far as this user may see them. */
fun runningPrograms(): List<String> = ProcessHandle.allProcesses().use { s -> s.toList() }.mapNotNull { p -> p.info().command().orElse(null) }

/**
 * Counts time played: a game is running while any program inside its folder runs. A game counts as stopped only after
 * [grace] checks without it, so a launcher that restarts the game does not split a session. Call [tick] every few seconds.
 */
class PlayWatcher(
    private val folders: () -> Map<String, String>,
    private val programs: () -> List<String>,
    private val now: () -> Long,
    private val started: (key: String) -> Unit,
    private val ended: (key: String, start: Long, end: Long) -> Unit,
    private val grace: Int = 2,
) {
    private class Run(val start: Long, var last: Long, var missed: Int = 0)
    private val runs = HashMap<String, Run>()

    /** The games running now, by key. */
    val running: Set<String> @Synchronized get() = runs.keys.toSet()

    @Synchronized
    fun tick() {
        val t = now()
        val paths = programs().map { it.lowercase().replace('/', '\\') }
        val seen = folders().filterValues { folder ->
            val prefix = folder.lowercase().replace('/', '\\').trimEnd('\\') + "\\"
            prefix.length > 4 && paths.any { it.startsWith(prefix) }
        }.keys
        for (key in seen) {
            val run = runs[key]
            if (run == null) { runs[key] = Run(t, t); started(key) } else { run.last = t; run.missed = 0 }
        }
        val gone = runs.filterKeys { it !in seen }
        for ((key, run) in gone) {
            run.missed++
            if (run.missed >= grace) { runs.remove(key); ended(key, run.start, run.last) }
        }
    }

    /** Ends every running session now, when the app quits. */
    @Synchronized
    fun stopAll() {
        runs.forEach { (key, run) -> ended(key, run.start, run.last) }
        runs.clear()
    }
}
