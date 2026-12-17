package ua.olex.library

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ua.olex.family.*

// M0: the shell that CI signs and delivers. The record and its screens arrive in M1 and M2 (PLAN.md).
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val reveal = RevealState(start = 1f)
        SplashHandoff.install(this, reveal)
        setContent {
            FamilyTheme { LibraryHome(stringResource(R.string.app_name), Modifier.splashReveal(reveal)) }
        }
    }
}

@Composable
internal fun LibraryHome(title: String, modifier: Modifier = Modifier) {
    PageScaffold(title, onBack = null, modifier = modifier) {
        EmptyState(Glyph.BOOKMARK, "Nothing here yet", "Games, books, films and shows you finish will appear here.")
    }
}
