package ua.olex.library.windows

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlin.system.exitProcess
import kotlinx.coroutines.Dispatchers
import ua.olex.family.FamilyTheme
import ua.olex.family.Messages
import ua.olex.library.CoverStore
import ua.olex.library.Finder
import ua.olex.library.LazyRecord
import ua.olex.library.LibraryApp
import ua.olex.library.LocalCovers
import ua.olex.library.LocalFinder
import ua.olex.library.LocalGameDesk
import ua.olex.library.Tab
import ua.olex.family.Load
import ua.olex.library.RecordModel
import ua.olex.library.SettingsActions
import ua.olex.library.core.Catalogues
import ua.olex.library.core.Day
import ua.olex.library.core.Export
import ua.olex.library.core.HttpWeb
import ua.olex.library.core.Library
import ua.olex.library.core.fileDriver

/**
 * Where Omni keeps the record, the games and the covers on this PC: the user's roaming app data, apart from the installed
 * program. Builds before the name Omni kept them in a Library folder; the first start moves it.
 */
internal fun dataFolder(): File {
    val roaming = File(System.getenv("APPDATA") ?: System.getProperty("user.home"))
    val folder = File(roaming, "Omni")
    val old = File(roaming, "Library")
    if (!folder.exists() && File(old, "device").isFile) old.renameTo(folder)
    return folder.apply { mkdirs() }
}

/** This PC's record. The device id is made once and names this PC's changes in the log. */
internal fun openRecord(folder: File): Library = Library(fileDriver(File(folder, "record.db").path), deviceId(folder))

internal fun deviceId(folder: File): String {
    val idFile = File(folder, "device")
    return idFile.takeIf { it.isFile }?.readText()?.trim()?.ifEmpty { null }
        ?: UUID.randomUUID().toString().also { idFile.writeText(it) }
}

/** The version jpackage gave the installed app; "dev" when run from the build. */
internal val version: String get() = System.getProperty("jpackage.app-version") ?: "dev"

fun main(args: Array<String>) {
    if ("--check-sync" in args) exitProcess(if (checkSync()) 0 else 1)
    val shown = mutableStateOf("--tray" !in args)
    if (!firstOmni { shown.value = true }) exitProcess(0)
    startWithWindows()
    pc(shown)
}

/**
 * One Omni at a time. The first holds a lock in its data folder and listens on loopback; a second start (the Start menu
 * while Omni sits in the tray) knocks there so the first shows its window, and ends.
 */
private fun firstOmni(show: () -> Unit): Boolean {
    val folder = dataFolder()
    val portFile = File(folder, "instance.port")
    val lock = java.io.RandomAccessFile(File(folder, "instance.lock"), "rw").channel.tryLock()
    if (lock == null) {
        runCatching { java.net.Socket(java.net.InetAddress.getLoopbackAddress(), portFile.readText().trim().toInt()).use { it.getOutputStream().write(1) } }
        return false
    }
    val server = java.net.ServerSocket(0, 4, java.net.InetAddress.getLoopbackAddress())
    portFile.writeText(server.localPort.toString())
    Thread {
        while (true) runCatching { server.accept().use { show() } }
    }.apply { isDaemon = true; name = "omni-knock" }.start()
    return true
}

/**
 * The installed app starts with Windows, quietly in the tray, so play time is counted from the first game. Run is the
 * per-user list Task Manager's Startup apps reads: turning it off there wins, as Windows keeps that choice apart.
 */
private fun startWithWindows() {
    // reg reads its command line the C way, so the quotes around the program's path go in as \" to survive.
    val exe = System.getProperty("jpackage.app-path") ?: return
    Thread {
        runCatching {
            ProcessBuilder("reg", "add", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run", "/v", "Omni",
                "/t", "REG_SZ", "/d", "\\\"$exe\\\" --tray", "/f").redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start().waitFor()
        }
    }.apply { isDaemon = true }.start()
}

/**
 * For the install check: makes a certificate, serves on loopback and pairs a phone client with it through the pinned
 * connection, using only the installed runtime. Proves the MSI carries what sync needs (TLS, EC keys, the HTTP server).
 */
private fun checkSync(): Boolean = runCatching {
    val dir = java.nio.file.Files.createTempDirectory("pc-check").toFile()
    try {
        val record = LazyRecord { Library(ua.olex.library.core.memoryDriver(), "pc-check") }
        val host = ua.olex.library.core.SyncHost("pc-check", "PC", record, ua.olex.library.core.Peers(null) {},
            ua.olex.library.core.FolderCovers(File(dir, "covers")), ua.olex.library.core.JavaCrypto, System::currentTimeMillis)
        val server = ua.olex.library.core.SyncServer(host, ua.olex.library.core.SyncIdentity.open(File(dir, "pc.p12")), preferredPort = 0)
        server.start()
        try {
            val offer = server.offer().copy(hosts = listOf("127.0.0.1"))
            val phone = LazyRecord { Library(ua.olex.library.core.memoryDriver(), "phone-check") }
            ua.olex.library.core.SyncClient("phone-check", "Check", phone, ua.olex.library.core.FolderCovers(File(dir, "phone")))
                .pair(offer, ua.olex.library.core.PinnedLink(offer.hosts, offer.port, offer.fingerprint)).device == "pc-check"
        } finally { server.stop() }
    } finally { dir.deleteRecursively() }
}.getOrDefault(false)

private fun pc(shownState: androidx.compose.runtime.MutableState<Boolean>) = application {
    val icon = remember { BitmapPainter(useResource("omni.png", ::loadImageBitmap)) }
    var shown by shownState
    val app = remember { WindowsApp() }
    DisposableEffect(app) { onDispose { app.desk?.stop() } }
    // Closing the window keeps Omni in the tray (SPEC.md); Quit in the tray's menu ends it. The games played last are
    // one click away there.
    val trayIcon = remember { TrayGlyph.forTaskbar() }
    Tray(trayIcon, tooltip = "Omni", onAction = { shown = true }, menu = {
        Item("Open Omni", onClick = { shown = true })
        app.desk?.let { desk ->
            val recent = desk.installed.values.mapNotNull { g -> desk.lastPlayed(g.key)?.let { g to it } }.sortedByDescending { it.second }.take(5)
            if (recent.isNotEmpty()) {
                Separator()
                recent.forEach { (game, _) -> Item(game.title, onClick = { desk.play(game) }) }
                Separator()
            }
        }
        Item("Quit", onClick = { app.desk?.stop(); exitApplication() })
    })
    val state = rememberWindowState(size = DpSize(1180.dp, 760.dp), position = WindowPosition.PlatformDefault)
    Window({ shown = false }, state, visible = shown, title = "Omni", icon = icon) {
        PcApp(app) { kind, write -> save(window, kind, write) }
    }
}

/** What the window and the tray share: the games desk, once the window has made it. */
internal class WindowsApp {
    var desk by mutableStateOf<WindowsDesk?>(null)
}

/** The app in the window: the shared Library screens on the PC's record, covers and catalogues. */
@Composable
internal fun PcApp(app: WindowsApp = remember { WindowsApp() }, save: (String, (File) -> Unit) -> Unit) {
    val folder = remember { dataFolder() }
    val scope = rememberCoroutineScope()
    val record = remember { LazyRecord { openRecord(folder) } }
    val model = remember { RecordModel(record, Dispatchers.IO, scope) }
    LaunchedEffect(model) { model.refresh() }
    val sync = remember { HostSync(folder, record, deviceId(folder)) { model.refresh() } }
    DisposableEffect(sync) {
        sync.start()
        onDispose { sync.stop() }
    }
    val messages = remember { Messages() }
    val covers = remember { CoverStore(File(folder, "covers")) }
    val desk = remember { WindowsDesk(folder, record, model, covers, messages, scope) }
    LaunchedEffect(desk) { app.desk = desk; desk.start() }
    // The desk matches installed games to the record as the screens see it.
    LaunchedEffect(model.items) { (model.items as? Load.Ready)?.value?.let(desk::itemsChanged) }
    val pages = remember { Desk(desk) }
    val finder = remember {
        val web = HttpWeb()
        Finder({ Catalogues.forKind(it, web) }, web::bytes, Dispatchers.IO)
    }
    val today = LocalDate.now()
    fun export(name: String, text: Library.() -> String) = save(name) { file ->
        model.run({ file.writeText(text()) }) { result -> messages.show(if (result.isSuccess) "Record exported" else "Could not save the file") }
    }
    FamilyTheme {
        CompositionLocalProvider(LocalCovers provides covers, LocalFinder provides finder, LocalGameDesk provides pages) {
            LibraryApp(
                model, messages, Day(today.year, today.monthValue, today.dayOfMonth),
                SettingsActions(
                    exportJson = { export("library-$today.json") { exportJson() } },
                    exportCsv = { export("library-$today.csv") { Export.csv(items()) } },
                    import = {
                        open()?.let { file ->
                            model.run({ importJson(file.readText()) }) { result ->
                                messages.show(result.fold({ if (it == 0) "Nothing new in that file" else "Record updated" },
                                    { it.message ?: "Could not read that file" }))
                            }
                        }
                    },
                    version = version,
                    sync = sync.panel(System.currentTimeMillis()),
                ),
                // A launcher opens on its covers.
                startTab = Tab.LIBRARY,
            )
        }
    }
}

/** Windows' own Save dialog for [name]; [write] gets the file chosen. */
private fun save(owner: Frame, name: String, write: (File) -> Unit) {
    val dialog = FileDialog(owner, "Export", FileDialog.SAVE).apply { file = name; isVisible = true }
    val chosen = dialog.file ?: return
    write(File(dialog.directory, chosen))
}

/** Windows' own Open dialog for a JSON export; null when cancelled. */
private fun open(): File? {
    val dialog = FileDialog(null as Frame?, "Import", FileDialog.LOAD).apply { file = "*.json"; isVisible = true }
    return dialog.file?.let { File(dialog.directory, it) }
}
