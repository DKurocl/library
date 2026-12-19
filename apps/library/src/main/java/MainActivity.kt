package ua.olex.library

import android.os.Build
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import ua.olex.family.FamilyTheme
import ua.olex.family.Messages
import ua.olex.family.RevealState
import ua.olex.family.SplashHandoff
import ua.olex.family.splashReveal
import ua.olex.library.core.Day
import ua.olex.library.core.Export
import ua.olex.library.core.Library

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val reveal = RevealState(start = 1f)
        SplashHandoff.install(this, reveal)
        val context = applicationContext
        setContent {
            val scope = rememberCoroutineScope()
            val model = remember { RecordModel(PhoneRecord.get(context), Dispatchers.IO, scope) }
            // The first read starts once the screen is up: the scope may not launch while it is still being composed.
            LaunchedEffect(model) { model.refresh() }
            val messages = remember { Messages() }
            val sync = remember { PhoneSync(context) { scope.launch { model.refresh() } } }
            // Sync when the app comes to the front, and a few seconds after the last edit.
            LifecycleResumeEffect(sync) { sync.syncNow(); onPauseOrDispose { } }
            var edits by remember { mutableIntStateOf(0) }
            LaunchedEffect(model) { model.onEdit = { edits++ } }
            LaunchedEffect(edits) { if (edits > 0) { delay(4_000); sync.syncNow() } }
            val show: (String) -> Unit = { text -> scope.launch { messages.show(text) } }
            val scanner = rememberLauncherForActivityResult(ScanCode()) { code -> if (code != null) sync.pair(code, show) }
            // Android 17 asks before an app reaches devices on the home network; pairing is when Library needs it.
            val network = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) scanner.launch(Unit) else show("Library needs to find devices on your Wi-Fi to pair")
            }
            val resolver = contentResolver
            fun write(text: (Library) -> String, uri: android.net.Uri?, done: String) {
                if (uri == null) return
                model.run({ resolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(text(this)) } }) { result ->
                    messages.show(if (result.isSuccess) done else "Could not save the file")
                }
            }
            val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
                write(Library::exportJson, it, "Record exported")
            }
            val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
                write({ Export.csv(it.items()) }, it, "Record exported")
            }
            val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                model.run({ importJson(resolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }) }) { result ->
                    messages.show(result.fold({ if (it == 0) "Nothing new in that file" else "Record updated" }, { it.message ?: "Could not read that file" }))
                }
            }
            val today = LocalDate.now()
            val covers = remember { CoverStore(java.io.File(context.filesDir, "covers")) }
            val finder = remember {
                val web = ua.olex.library.core.HttpWeb()
                Finder({ ua.olex.library.core.Catalogues.forKind(it, web) }, web::bytes, Dispatchers.IO)
            }
            FamilyTheme {
                androidx.compose.runtime.CompositionLocalProvider(LocalCovers provides covers, LocalFinder provides finder) {
                    LibraryApp(
                        model, messages, Day(today.year, today.monthValue, today.dayOfMonth),
                        SettingsActions(
                            exportJson = { exportJson.launch("library-${today}.json") },
                            exportCsv = { exportCsv.launch("library-${today}.csv") },
                            import = { import.launch(arrayOf("application/json", "application/octet-stream")) },
                            version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(),
                            sync = SyncPanel(
                                devices = listOfNotNull(sync.pairing?.let { PairedDevice(it.device, it.name, it.lastSync) }),
                                isHost = false,
                                pairTitle = if (sync.pairing == null) "Pair with your PC" else "Pair again",
                                pairSummary = "Scan the code Library shows on your PC, in Settings, Pair a phone",
                                onPair = {
                                    if (Build.VERSION.SDK_INT < 37 || checkSelfPermission(LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) scanner.launch(Unit)
                                    else network.launch(LOCAL_NETWORK)
                                },
                                onUnpair = { sync.unpair(show) },
                                onSyncNow = { sync.syncNow(show) },
                                busy = sync.busy,
                                status = sync.status,
                                now = System.currentTimeMillis(),
                            ),
                        ),
                        Modifier.splashReveal(reveal),
                    )
                }
            }
        }
    }
}

/** Android 17's permission for the home network; before 17 the Internet permission covers it. */
private const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
