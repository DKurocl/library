package ua.olex.library

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ua.olex.family.ButtonKind
import ua.olex.family.FamilyButton
import ua.olex.family.FamilyDialog
import ua.olex.family.FamilyGroup
import ua.olex.family.FamilyRow
import ua.olex.family.Glyph
import ua.olex.family.PageScaffold
import ua.olex.family.Symbol

/** A device this one is paired with, as Settings shows it. */
data class PairedDevice(val id: String, val name: String, val lastSync: Long?)

/**
 * Sync in Settings, from the platform: the paired devices, the last sync's outcome, and what pairing does. On the PC
 * pairing opens a page with the code ([pairCode]); on the phone it starts the camera ([onPair]).
 */
data class SyncPanel(
    val devices: List<PairedDevice>,
    /** True on the PC, which shows the code; false on the phone, which scans it. */
    val isHost: Boolean,
    val pairTitle: String,
    val pairSummary: String,
    val onPair: () -> Unit,
    val onUnpair: (PairedDevice) -> Unit,
    /** The QR code's modules, row by row, while the pairing page is open on the PC; null on the phone. */
    val pairCode: List<BooleanArray>? = null,
    /** The pairing page closed: the PC stops accepting its code. */
    val onPairClosed: () -> Unit = {},
    val onSyncNow: (() -> Unit)? = null,
    val busy: Boolean = false,
    /** What the last sync did or why it failed, for the Sync now row. */
    val status: String? = null,
    val now: Long = 0,
)

/** How long ago [then] was, in words for a row. */
internal fun ago(then: Long, now: Long): String {
    val minutes = (now - then).coerceAtLeast(0) / 60_000
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 48 * 60 -> "${minutes / 60} h ago"
        else -> "${minutes / (24 * 60)} days ago"
    }
}

@Composable
internal fun SyncGroup(sync: SyncPanel, openPair: () -> Unit) {
    var leaving by remember { mutableStateOf<PairedDevice?>(null) }
    val rows = buildList<@Composable (ua.olex.family.RowPlace) -> Unit> {
        sync.devices.forEach { device ->
            add { place ->
                FamilyRow(place, device.name, device.lastSync?.let { "Last synced " + ago(it, sync.now) } ?: "Not synced yet",
                    leading = { Symbol(if (sync.isHost) Glyph.SMARTPHONE else Glyph.COMPUTER) },
                    onClick = { leaving = device })
            }
        }
        if (sync.onSyncNow != null && sync.devices.isNotEmpty()) add { place ->
            FamilyRow(place, if (sync.busy) "Syncing" else "Sync now", sync.status, enabled = !sync.busy,
                leading = { Symbol(Glyph.SYNC) }, onClick = sync.onSyncNow)
        }
        add { place ->
            FamilyRow(place, sync.pairTitle, sync.pairSummary, leading = { Symbol(Glyph.QR_CODE) }, modifier = Modifier.testTag("pair"),
                onClick = { sync.onPair(); if (sync.isHost) openPair() })
        }
    }
    FamilyGroup("Devices", rows)
    leaving?.let { device ->
        FamilyDialog("Unpair ${device.name}?", { leaving = null },
            confirmButton = { FamilyButton("Unpair", { leaving = null; sync.onUnpair(device) }, kind = ButtonKind.TEXT) },
            dismissButton = { FamilyButton("Cancel", { leaving = null }, kind = ButtonKind.TEXT) },
        ) { Text("The two stop syncing. What each already has stays. Pair again any time.") }
    }
}

/** The PC's pairing page: the code to scan, and what to do on the phone. */
@Composable
internal fun PairPage(sync: SyncPanel, back: () -> Unit) {
    // A phone that pairs while the page is open ends it: the new phone shows in the Devices list.
    val before = remember { sync.devices.map { it.id }.toSet() }
    if (sync.devices.any { it.id !in before }) LaunchedEffect(Unit) { back() }
    DisposableEffect(Unit) { onDispose { sync.onPairClosed() } }
    PageScaffold("Pair a phone", back) {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val code = sync.pairCode
            if (code != null) QrCode(code, Modifier.widthIn(max = 320.dp).fillMaxWidth())
            Text("On your phone, open Library, then Settings, then Pair with your PC, and point the camera at this code.",
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
            Text("The code works once, for 10 minutes, on this Wi-Fi. Nothing leaves your home network.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        }
    }
}

/** A QR code drawn dark on white with its quiet zone, whatever the theme, so any camera reads it. */
@Composable
internal fun QrCode(modules: List<BooleanArray>, modifier: Modifier = Modifier) {
    Box(modifier.aspectRatio(1f).background(Color.White, RoundedCornerShape(16.dp)).padding(20.dp)
        .semantics { contentDescription = "Pairing code" }) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
            val n = modules.size
            val cell = size.width / n
            modules.forEachIndexed { y, row ->
                row.forEachIndexed { x, dark ->
                    // Each module overlaps its neighbour by a hair, so no seams show between dark modules.
                    if (dark) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
                }
            }
        }
    }
}
