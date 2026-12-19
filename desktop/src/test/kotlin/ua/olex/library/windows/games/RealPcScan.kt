package ua.olex.library.windows.games

import java.io.File
import kotlin.test.Test
import org.junit.Assume.assumeTrue

/** Run by hand on the owner's PC (LIBRARY_REAL_SCAN=1): reads this PC's real stores and prints what it finds. Changes nothing. */
class RealPcScan {
    @Test fun printWhatThisPcHas() {
        assumeTrue(System.getenv("LIBRARY_REAL_SCAN") == "1")
        val machine = Machine(WindowsRegistry(), File(System.getenv("ProgramData") ?: "C:\\ProgramData"), File.listRoots().toList())
        for ((store, scanner) in SCANNERS) {
            val found = scanner.scan(machine)
            println("${store.label}: ${found.size}")
            found.forEach { println("  ${it.title} | ${it.folder} | ${it.launch} | ${it.minutes} min | art ${it.art}") }
        }
    }
}
