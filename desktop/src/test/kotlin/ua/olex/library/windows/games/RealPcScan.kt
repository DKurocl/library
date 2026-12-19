package ua.olex.library.windows.games

import java.io.File
import kotlin.test.Test
import org.junit.Assume.assumeTrue
import ua.olex.library.core.Library
import ua.olex.library.core.memoryDriver

/**
 * Run by hand on the owner's PC (LIBRARY_REAL_SCAN=1): reads this PC's real stores and games, and prints what Library
 * would add to a record and what tools it finds. Writes nothing to the games or to the owner's record.
 */
class RealPcScan {
    @Test fun printWhatThisPcHas() {
        assumeTrue(System.getenv("LIBRARY_REAL_SCAN") == "1")
        val machine = Machine(WindowsRegistry(), File(System.getenv("ProgramData") ?: "C:\\ProgramData"), File.listRoots().toList())
        val (found, problems) = scanAll(machine)
        println("Problems: $problems")
        for (g in found) {
            println("${g.store.label}: ${g.title} | ${g.folder} | ${g.launch} | ${g.minutes} min | art ${g.art}")
            val dir = g.folder?.let(::File) ?: continue
            val exe = mainExe(dir)
            val pe = exe?.let(Pe::read)
            println("  program ${exe?.path} | ${if (pe?.is64 == true) "64" else "32"} bit | ${pe?.let(GraphicsApi::of)} | imports ${pe?.imports?.filter { it.lowercase().let { n -> n.startsWith("d3d") || n.startsWith("dxgi") || n.startsWith("opengl") || n.startsWith("vulkan") } }}")
            println("  anti-cheat ${antiCheat(dir)} | ReShade ${exe?.parentFile?.let(ReShade::state)} | OptiScaler ${exe?.parentFile?.let(OptiScaler::state)}")
            findUpscalers(dir).forEach { println("  ${it.kind.label} ${it.version} at ${it.file}") }
        }
        val record = Library(memoryDriver(), "real-scan")
        val added = reconcile(record, found, System.currentTimeMillis()) { null }
        println("Would add $added games:")
        record.items().forEach { println("  ${it.title} | ${it.status} | ${it.progress} | ${it.externalIds}") }
        // A second scan adds nothing.
        check(reconcile(record, found, System.currentTimeMillis()) { null } == 0)
    }
}
