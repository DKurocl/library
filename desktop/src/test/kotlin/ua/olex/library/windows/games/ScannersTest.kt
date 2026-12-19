package ua.olex.library.windows.games

import java.io.File
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Each store's files laid out as the store writes them (shapes taken from a real Steam install and the stores' formats). */
class ScannersTest {
    private fun machine(f: Fixture, keys: Map<String, Map<String, String>> = emptyMap(), packages: Map<String, String> = emptyMap()) =
        Machine(regDump(keys), f.dir("ProgramData"), listOf(f.dir("drive")), { packages })

    @Test fun steamFindsEveryLibraryWithTimePlayedAndArt(): Unit = Fixture().use { f ->
        val steam = f.dir("Steam")
        val other = f.dir("Other Library")
        f.file("Steam/steamapps/libraryfolders.vdf", """
            "libraryfolders"
            {
                "0" { "path" "${steam.path.replace("\\", "\\\\")}" "apps" { "570" "1" } }
                "1" { "path" "${other.path.replace("\\", "\\\\")}" "apps" { } }
            }
        """.trimIndent())
        f.file("Steam/steamapps/appmanifest_570.acf", """
            "AppState" { "appid" "570" "name" "Dota 2" "StateFlags" "4" "installdir" "dota 2 beta" "LastPlayed" "1797531911" "LastOwner" "76561199270772756" }
        """.trimIndent())
        f.file("Other Library/steamapps/appmanifest_208650.acf", """
            "AppState" { "appid" "208650" "name" "Batman™: Arkham Knight" "StateFlags" "4" "installdir" "Batman Arkham Knight" }
        """.trimIndent())
        f.file("Steam/steamapps/appmanifest_228980.acf", """"AppState" { "appid" "228980" "name" "Steamworks Common Redistributables" "StateFlags" "4" "installdir" "Steamworks Shared" }""")
        f.file("Steam/steamapps/appmanifest_999.acf", """"AppState" { "appid" "999" "name" "Half Downloaded" "StateFlags" "1026" "installdir" "x" }""")
        f.file("Steam/userdata/1310507028/config/localconfig.vdf", """
            "UserLocalConfigStore" { "Software" { "Valve" { "Steam" { "apps" {
                "570" { "LastPlayed" "1797531911" "Playtime" "68584" }
                "208650" { "Playtime" "95" }
            } } } } }
        """.trimIndent())
        f.bytes("Steam/appcache/librarycache/208650/f6c2/library_600x900.jpg", byteArrayOf(1))
        val found = SteamScanner.scan(machine(f, mapOf("HKEY_CURRENT_USER\\Software\\Valve\\Steam" to mapOf("SteamPath" to steam.path.replace('\\', '/')))))
            .associateBy { it.id }
        assertEquals(setOf("570", "208650"), found.keys)
        val dota = found.getValue("570")
        assertEquals("Dota 2", dota.title)
        assertEquals(68584, dota.minutes)
        assertEquals(1797531911000L, dota.lastPlayed)
        assertEquals(File(steam, "steamapps\\common\\dota 2 beta").path, dota.folder)
        assertEquals(Launch.Link("steam://rungameid/570"), dota.launch)
        assertTrue(dota.art!!.startsWith("https://"))
        val batman = found.getValue("208650")
        assertEquals("Batman: Arkham Knight", batman.title)
        assertEquals(95, batman.minutes)
        assertTrue(batman.art!!.endsWith("library_600x900.jpg") && File(batman.art!!).isFile)
        assertEquals(File(other, "steamapps\\common\\Batman Arkham Knight").path, batman.folder)
    }

    @Test fun epicReadsManifestsSkipsAddOnsAndFindsCovers(): Unit = Fixture().use { f ->
        val m = machine(f)
        f.file("ProgramData/Epic/EpicGamesLauncher/Data/Manifests/A.item", """
            {"DisplayName":"Alan Wake 2","AppName":"Dodo","CatalogNamespace":"dc9d2e","CatalogItemId":"4f0c","InstallLocation":"D:/Epic/AlanWake2",
             "AppCategories":["public","games","applications"],"bIsIncompleteInstall":false,"MainGameAppName":"Dodo"}
        """.trimIndent())
        f.file("ProgramData/Epic/EpicGamesLauncher/Data/Manifests/B.item", """{"DisplayName":"Unreal Engine","AppName":"UE_5.4","AppCategories":["engines"],"InstallLocation":"D:/UE"}""")
        f.file("ProgramData/Epic/EpicGamesLauncher/Data/Manifests/C.item", """{"DisplayName":"Night Springs","AppName":"DodoDlc","MainGameAppName":"Dodo","AppCategories":["games"],"InstallLocation":"D:/Epic/AlanWake2"}""")
        f.file("ProgramData/Epic/EpicGamesLauncher/Data/Manifests/D.item", """{"DisplayName":"Half","AppName":"Half","AppCategories":["games"],"bIsIncompleteInstall":true,"InstallLocation":"D:/x"}""")
        val cache = """[{"id":"4f0c","namespace":"dc9d2e","keyImages":[{"type":"DieselGameBox","url":"https://x/wide.jpg"},{"type":"DieselGameBoxTall","url":"https://x/tall.jpg"}]}]"""
        f.file("ProgramData/Epic/EpicGamesLauncher/Data/Catalog/catcache.bin", Base64.getEncoder().encodeToString(cache.toByteArray()))
        val found = EpicScanner.scan(m)
        assertEquals(1, found.size)
        val game = found.single()
        assertEquals("Alan Wake 2", game.title)
        assertEquals("D:\\Epic\\AlanWake2", game.folder)
        assertEquals(Launch.Link("com.epicgames.launcher://apps/dc9d2e%3A4f0c%3ADodo?action=launch&silent=true"), game.launch)
        assertEquals("https://x/tall.jpg", game.art)
    }

    @Test fun gogReadsRegistryAndSkipsDlc(): Unit = Fixture().use { f ->
        val root = "HKEY_LOCAL_MACHINE\\SOFTWARE\\WOW6432Node\\GOG.com\\Games"
        val found = GogScanner.scan(machine(f, mapOf(
            "$root\\1207664643" to mapOf("gameID" to "1207664643", "gameName" to "Cyberpunk 2077", "path" to "D:\\GOG\\Cyberpunk 2077",
                "exe" to "D:\\GOG\\Cyberpunk 2077\\bin\\x64\\Cyberpunk2077.exe", "launchParam" to "--launcher-skip -skipStartScreen", "dependsOn" to ""),
            "$root\\1256803456" to mapOf("gameName" to "Phantom Liberty", "path" to "D:\\GOG\\Cyberpunk 2077", "dependsOn" to "1207664643"),
        )))
        val game = found.single()
        assertEquals("Cyberpunk 2077", game.title)
        assertEquals(Launch.Program("D:\\GOG\\Cyberpunk 2077\\bin\\x64\\Cyberpunk2077.exe", listOf("--launcher-skip", "-skipStartScreen"),
            "D:\\GOG\\Cyberpunk 2077\\bin\\x64"), game.launch)
    }

    @Test fun riotReadsProductSettings(): Unit = Fixture().use { f ->
        val game = f.dir("Riot Games/VALORANT/live")
        f.file("ProgramData/Riot Games/RiotClientInstalls.json", """{"rc_default":"C:/Riot Games/Riot Client/RiotClientServices.exe"}""")
        f.file("ProgramData/Riot Games/Metadata/valorant.live/valorant.live.product_settings.yaml",
            "product_install_full_path: \"${game.path.replace('\\', '/')}\"\nproduct_install_root: \"C:/Riot Games\"\n")
        f.file("ProgramData/Riot Games/Metadata/riot_client/riot_client.product_settings.yaml", "product_install_full_path: \"C:/Riot Games/Riot Client\"\n")
        val found = RiotScanner.scan(machine(f)).single()
        assertEquals("VALORANT", found.title)
        assertEquals(game.path, found.folder)
        assertEquals(Launch.Program("C:\\Riot Games\\Riot Client\\RiotClientServices.exe", listOf("--launch-product=valorant", "--launch-patchline=live")), found.launch)
    }

    @Test fun battleNetEaUbisoftFromUninstallEntries(): Unit = Fixture().use { f ->
        val un = "HKEY_LOCAL_MACHINE\\SOFTWARE\\WOW6432Node\\Microsoft\\Windows\\CurrentVersion\\Uninstall"
        val ea = f.dir("EA Games/Battlefield 2042")
        f.file("EA Games/Battlefield 2042/__Installer/installerdata.xml", "<DiPManifest><contentIDs><contentID>196216</contentID><contentID>1</contentID></contentIDs></DiPManifest>")
        val m = machine(f, mapOf(
            "$un\\Battle.net" to mapOf("DisplayName" to "Battle.net", "Publisher" to "Blizzard Entertainment", "InstallLocation" to "C:\\Program Files (x86)\\Battle.net"),
            "$un\\Diablo IV" to mapOf("DisplayName" to "Diablo IV", "Publisher" to "Blizzard Entertainment", "InstallLocation" to "D:\\Diablo IV",
                "UninstallString" to "\"C:\\ProgramData\\Battle.net\\Agent\\Blizzard Uninstaller.exe\" --lang=enUS --uid=fenris --displayname=\"Diablo IV\""),
            "$un\\Hearthstone" to mapOf("DisplayName" to "Hearthstone", "Publisher" to "Blizzard Entertainment", "InstallLocation" to "D:\\Hearthstone",
                "UninstallString" to "\"C:\\ProgramData\\Battle.net\\Agent\\Blizzard Uninstaller.exe\" --uid=hs_beta --displayname=\"Hearthstone\""),
            "$un\\{EA-BF}" to mapOf("DisplayName" to "Battlefield 2042", "Publisher" to "Electronic Arts", "InstallLocation" to ea.path),
            "$un\\EA app" to mapOf("DisplayName" to "EA app", "Publisher" to "Electronic Arts", "InstallLocation" to "C:\\Program Files\\Electronic Arts\\EA Desktop"),
            "$un\\Uplay Install 4553" to mapOf("DisplayName" to "Far Cry 6"),
            "HKEY_LOCAL_MACHINE\\SOFTWARE\\WOW6432Node\\Ubisoft\\Launcher\\Installs\\4553" to mapOf("InstallDir" to "D:/Ubisoft/Far Cry 6/"),
        ))
        val bnet = BattleNetScanner.scan(m).associateBy { it.id }
        assertEquals(setOf("fenris", "hs_beta"), bnet.keys)
        assertEquals(Launch.Program("C:\\Program Files (x86)\\Battle.net\\Battle.net.exe", listOf("--exec=launch Fen")), bnet.getValue("fenris").launch)
        assertEquals("D:\\Diablo IV", bnet.getValue("fenris").folder)
        val eaGame = EaScanner.scan(m).single()
        assertEquals("Battlefield 2042", eaGame.title)
        assertEquals(Launch.Link("origin2://game/launch?offerIds=196216&autoDownload=1"), eaGame.launch)
        val ubi = UbisoftScanner.scan(m).single()
        assertEquals("Far Cry 6", ubi.title)
        assertEquals("D:\\Ubisoft\\Far Cry 6", ubi.folder)
        assertEquals(Launch.Link("uplay://launch/4553/0"), ubi.launch)
    }

    @Test fun xboxReadsGameConfigs(): Unit = Fixture().use { f ->
        f.file("drive/XboxGames/Forza Horizon 5/Content/MicrosoftGame.config", """
            <?xml version="1.0" encoding="utf-8"?>
            <Game configVersion="1">
              <Identity Name="Microsoft.624F8B84B80" Publisher="CN=A" Version="3.0.0.0"/>
              <ExecutableList><Executable Name="ForzaHorizon5.exe" Id="Game" TargetDeviceFamily="PC"/></ExecutableList>
              <ShellVisuals DefaultDisplayName="Forza Horizon 5" PublisherDisplayName="Xbox Game Studios"/>
            </Game>
        """.trimIndent())
        val game = XboxScanner.scan(machine(f, packages = mapOf("Microsoft.624F8B84B80" to "Microsoft.624F8B84B80_8wekyb3d8bbwe"))).single()
        assertEquals("Forza Horizon 5", game.title)
        assertEquals(Launch.Program("explorer.exe", listOf("shell:AppsFolder\\Microsoft.624F8B84B80_8wekyb3d8bbwe!Game")), game.launch)
    }

    @Test fun nothingInstalledFindsNothing(): Unit = Fixture().use { f ->
        val m = machine(f)
        SCANNERS.forEach { (store, scanner) -> assertEquals(emptyList(), scanner.scan(m), store.label) }
    }
}
