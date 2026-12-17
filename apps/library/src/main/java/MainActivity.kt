package ua.olex.library

import android.content.Context
import androidx.core.content.edit
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import ua.olex.family.FamilyTheme
import ua.olex.family.Messages
import ua.olex.family.RevealState
import ua.olex.family.SplashHandoff
import ua.olex.family.splashReveal
import ua.olex.library.core.Day
import ua.olex.library.core.Export
import ua.olex.library.core.Library
import ua.olex.library.core.androidDriver

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val reveal = RevealState(start = 1f)
        SplashHandoff.install(this, reveal)
        val context = applicationContext
        setContent {
            val scope = rememberCoroutineScope()
            val model = remember { RecordModel({ openRecord(context) }, Dispatchers.IO, scope) }
            // The first read starts once the screen is up: the scope may not launch while it is still being composed.
            LaunchedEffect(model) { model.refresh() }
            val messages = remember { Messages() }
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
            FamilyTheme {
                LibraryApp(
                    model, messages, Day(today.year, today.monthValue, today.dayOfMonth),
                    SettingsActions(
                        exportJson = { exportJson.launch("library-${today}.json") },
                        exportCsv = { exportCsv.launch("library-${today}.csv") },
                        import = { import.launch(arrayOf("application/json", "application/octet-stream")) },
                        version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(),
                    ),
                    Modifier.splashReveal(reveal),
                )
            }
        }
    }
}

/** This phone's record. The device id is made once and names this phone's changes in the log. */
private fun openRecord(context: Context): Library {
    val prefs = context.getSharedPreferences("record", Context.MODE_PRIVATE)
    val device = prefs.getString("device", null) ?: UUID.randomUUID().toString().also { prefs.edit { putString("device", it) } }
    return Library(androidDriver(context), device)
}
