package ua.olex.library.windows.games

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ParsersTest {
    @Test fun vdfReadsNestedBlocksIgnoringCase() {
        val vdf = Vdf.parse(
            """
            // a comment
            "libraryfolders"
            {
                "0" { "path" "D:\\Steam" "apps" { "570" "83060840543" } }
                "1" { "Path" "E:\\Steam Library" "label" "say \"hi\"" } [${'$'}WIN32]
            }
            """.trimIndent(),
        )
        val top = assertNotNull(vdf.block("LibraryFolders"))
        assertEquals(listOf("0", "1"), top.keys)
        assertEquals("D:\\Steam", top.block("0")?.text("path"))
        assertEquals("E:\\Steam Library", top.block("1")?.text("path"))
        assertEquals("say \"hi\"", top.block("1")?.text("label"))
        assertEquals("83060840543", top.path("0", "APPS")?.text("570"))
        assertNull(top.text("0"))
    }

    @Test fun vdfQuotedBraceIsText() {
        assertEquals("}", Vdf.parse("\"a\" \"}\" \"b\" { }").text("a"))
    }

    @Test fun regDumpReadsKeysValuesAndChildren() {
        val r = RegDump(
            """
            HKEY_LOCAL_MACHINE\SOFTWARE\WOW6432Node\GOG.com\Games\1207658924
                gameName    REG_SZ    The Witcher 3
                path    REG_SZ    C:\GOG Games\The Witcher 3
                empty    REG_SZ
                (Default)    REG_SZ    x

            HKEY_LOCAL_MACHINE\SOFTWARE\WOW6432Node\GOG.com\Games\1207658924\sub
                a    REG_DWORD    0x1
            """.trimIndent().replace("\n", "\r\n"),
        )
        assertEquals(listOf("1207658924"), r.children("HKLM\\SOFTWARE\\WOW6432Node\\GOG.com\\Games"))
        val v = assertNotNull(r.values("hklm\\software\\wow6432node\\gog.com\\games\\1207658924\\"))
        assertEquals("The Witcher 3", v["gameName"])
        assertEquals("C:\\GOG Games\\The Witcher 3", v["path"])
        assertEquals("", v["empty"])
        assertEquals("x", v["(Default)"])
        assertEquals(listOf("sub"), r.children("HKLM\\SOFTWARE\\WOW6432Node\\GOG.com\\Games\\1207658924"))
        assertNull(r.values("HKLM\\SOFTWARE\\Nothing"))
    }

    @Test fun peReadsWindowsOwnFiles() {
        val system = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32")
        val d3d11 = assertNotNull(Pe.read(File(system, "d3d11.dll")))
        assertTrue(d3d11.is64)
        assertNotNull(d3d11.version)
        assertTrue(d3d11.imports.isNotEmpty())
        assertEquals("Microsoft® Windows® Operating System", d3d11.productName)
        val java = assertNotNull(Pe.read(File(System.getProperty("java.home"), "bin\\java.exe")))
        assertTrue(java.imports.any { it.equals("KERNEL32.dll", ignoreCase = true) }, java.imports.toString())
        assertNull(Pe.read(File(system, "drivers\\etc\\hosts")))
    }

    @Test fun versionsCompareByNumber() {
        assertTrue(Versions.compare("310.9.16.0", "3.10.0.0") > 0)
        assertTrue(Versions.compare("2.5.1", "2.5.1.0") == 0)
        assertEquals(listOf("1.0", "2.7.1", "310.9.16"), listOf("310.9.16.0", "1.0.0.0", "2.7.1.0").sortedWith(Versions).map(Versions::short))
    }

    @Test fun splitArgsKeepsQuotes() {
        assertEquals(listOf("-a", "C:\\Program Files\\x", "", "b"), splitArgs("-a \"C:\\Program Files\\x\" \"\" b"))
    }
}
