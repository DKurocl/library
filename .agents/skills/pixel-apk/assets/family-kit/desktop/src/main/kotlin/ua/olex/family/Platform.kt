package ua.olex.family

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.PathEasing
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.DynamicColor
import com.materialkolor.dynamiccolor.MaterialDynamicColors
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeTonalSpot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackEventCompat
import androidx.compose.ui.backhandler.PredictiveBackHandler
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.awt.GraphicsEnvironment
import java.awt.DisplayMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/*
 * The kit on the PC: what the phone does its own way (family/src/android), done the PC's way.
 */

/** Google Sans Flex at [weight], from the kit's font file on the class path. */
internal fun familyFont(weight: FontWeight, settings: FontVariation.Settings): Font =
    androidx.compose.ui.text.platform.Font("google_sans_flex.ttf", weight, FontStyle.Normal, settings)

/**
 * The seed of the PC's colours. Null (the app) takes Windows' accent colour, which Windows itself can take from the wallpaper;
 * renders and tests set one, so they never depend on the machine.
 */
val LocalFamilySeed = staticCompositionLocalOf<Color?> { null }

/**
 * Material You roles from a seed, as Android builds them from the wallpaper: the tonal-spot scheme of the 2025 colour spec, the
 * phone's own. Light or dark follows Windows (FamilyTheme's default).
 */
@Composable
internal fun familyColors(dark: Boolean): ColorScheme {
    val seed = LocalFamilySeed.current ?: WindowsAccent.color
    return remember(seed, dark) { schemeFrom(seed, dark) }
}

/** Windows' accent colour (Settings, Personalization, Colors), read once; Material's baseline purple when there is none. */
internal object WindowsAccent {
    private val BASELINE = Color(0xFF6750A4)

    val color: Color by lazy { read() ?: BASELINE }

    private fun read(): Color? = runCatching {
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) return null
        val process = ProcessBuilder("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\DWM", "/v", "AccentColor")
            .redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        if (!process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS) || process.exitValue() != 0) return null
        // REG_DWORD 0xAABBGGRR.
        val value = Regex("0x([0-9a-fA-F]{1,8})").find(text)?.groupValues?.get(1)?.toLong(16) ?: return null
        val r = value and 0xFF
        val g = (value shr 8) and 0xFF
        val b = (value shr 16) and 0xFF
        Color(0xFF000000 or (r shl 16) or (g shl 8) or b)
    }.getOrNull()
}

/** Every Material 3 role from [seed]. */
internal fun schemeFrom(seed: Color, dark: Boolean): ColorScheme {
    val scheme = SchemeTonalSpot(Hct.fromInt(seed.toArgb()), dark, 0.0, ColorSpec.SpecVersion.SPEC_2025, DynamicScheme.Platform.PHONE)
    val roles = MaterialDynamicColors()
    fun c(role: DynamicColor) = Color(role.getArgb(scheme))
    return ColorScheme(
        primary = c(roles.primary()), onPrimary = c(roles.onPrimary()),
        primaryContainer = c(roles.primaryContainer()), onPrimaryContainer = c(roles.onPrimaryContainer()),
        inversePrimary = c(roles.inversePrimary()),
        secondary = c(roles.secondary()), onSecondary = c(roles.onSecondary()),
        secondaryContainer = c(roles.secondaryContainer()), onSecondaryContainer = c(roles.onSecondaryContainer()),
        tertiary = c(roles.tertiary()), onTertiary = c(roles.onTertiary()),
        tertiaryContainer = c(roles.tertiaryContainer()), onTertiaryContainer = c(roles.onTertiaryContainer()),
        background = c(roles.background()), onBackground = c(roles.onBackground()),
        surface = c(roles.surface()), onSurface = c(roles.onSurface()),
        surfaceVariant = c(roles.surfaceVariant()), onSurfaceVariant = c(roles.onSurfaceVariant()),
        surfaceTint = c(roles.surfaceTint()),
        inverseSurface = c(roles.inverseSurface()), inverseOnSurface = c(roles.inverseOnSurface()),
        error = c(roles.error()), onError = c(roles.onError()),
        errorContainer = c(roles.errorContainer()), onErrorContainer = c(roles.onErrorContainer()),
        outline = c(roles.outline()), outlineVariant = c(roles.outlineVariant()), scrim = c(roles.scrim()),
        surfaceBright = c(roles.surfaceBright()), surfaceDim = c(roles.surfaceDim()),
        surfaceContainer = c(roles.surfaceContainer()), surfaceContainerHigh = c(roles.surfaceContainerHigh()),
        surfaceContainerHighest = c(roles.surfaceContainerHighest()), surfaceContainerLow = c(roles.surfaceContainerLow()),
        surfaceContainerLowest = c(roles.surfaceContainerLowest()),
        primaryFixed = c(roles.primaryFixed()), primaryFixedDim = c(roles.primaryFixedDim()),
        onPrimaryFixed = c(roles.onPrimaryFixed()), onPrimaryFixedVariant = c(roles.onPrimaryFixedVariant()),
        secondaryFixed = c(roles.secondaryFixed()), secondaryFixedDim = c(roles.secondaryFixedDim()),
        onSecondaryFixed = c(roles.onSecondaryFixed()), onSecondaryFixedVariant = c(roles.onSecondaryFixedVariant()),
        tertiaryFixed = c(roles.tertiaryFixed()), tertiaryFixedDim = c(roles.tertiaryFixedDim()),
        onTertiaryFixed = c(roles.onTertiaryFixed()), onTertiaryFixedVariant = c(roles.onTertiaryFixedVariant()),
    )
}

/** Windows' "Animation effects" switch is not read yet; the kit's motion plays. */
@Composable
internal fun rememberAnimationsDisabled(): Boolean = false

/** The PC has no Battery Saver signal the kit reads; decoration stays on. */
@Composable
fun rememberPowerSave(): Boolean = false

internal fun cubicCurve(x1: Float, y1: Float, x2: Float, y2: Float): FamilyCurve =
    CubicBezierEasing(x1, y1, x2, y2).let { curve -> FamilyCurve(curve::transform) }

internal fun pathCurve(build: Path.() -> Unit): FamilyCurve =
    PathEasing(Path().apply(build)).let { curve -> FamilyCurve(curve::transform) }

/** Clock's own icon gestures are drawn on the phone only; on the PC those icons draw their resting outline. */
@Suppress("UNUSED_PARAMETER")
internal fun clockGlyph(name: String, into: Path, fill: Float, phase: Float): Boolean = false

/** Back on the PC: the Esc key and the mouse's back button, as Compose for Desktop reports them. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun FamilyBackHandler(enabled: Boolean, onBack: suspend (Flow<FamilyBackEvent>) -> Unit) {
    PredictiveBackHandler(enabled) { events ->
        onBack(events.map { e ->
            FamilyBackEvent(e.progress, e.touchY, e.swipeEdge == BackEventCompat.EDGE_RIGHT, System.nanoTime() / 1_000_000)
        })
    }
}

/** Windows 11 rounds a window's corners by 8 px at 100 %; the refresh rate is the main screen's. */
@Composable
internal fun rememberWindowFacts(): WindowFacts {
    val corner = with(LocalDensity.current) { 8.dp.toPx() }
    return remember(corner) {
        WindowFacts(
            cornerRadiusPx = { corner },
            refreshRate = {
                if (GraphicsEnvironment.isHeadless()) null
                else GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.displayMode.refreshRate
                    .takeIf { it != DisplayMode.REFRESH_RATE_UNKNOWN && it > 0 }?.toFloat()
            },
        )
    }
}

/** Compose for Desktop draws a dialog's scrim itself. */
@Composable
internal fun PixelDialogDim() = Unit

/** Back with no gesture of its own, while [enabled]: the system's Back on the phone, Esc or the mouse's back button on the PC. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FamilyBack(enabled: Boolean = true, onBack: () -> Unit) = androidx.compose.ui.backhandler.BackHandler(enabled, onBack)
