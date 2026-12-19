@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ua.olex.family

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Google Sans Flex: weight and optical size follow each style; [round] is the ROND axis (0 = the family's standard cut). */
private fun flex(style: TextStyle, round: Float): TextStyle {
    val weight = style.fontWeight ?: FontWeight.Normal
    val size = if (style.fontSize.isSp) style.fontSize.value else 14f
    // One entry per weight, so asking for Medium or Bold anywhere really gets that weight of the variable font.
    fun entry(w: FontWeight) = familyFont(w, FontVariation.Settings(
        FontVariation.weight(w.weight), FontVariation.Setting("opsz", size.coerceIn(6f, 144f)), FontVariation.Setting("ROND", round)))
    val weights = listOf(FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
    return style.copy(fontFamily = FontFamily(weights.map(::entry)), fontWeight = weight)
}

/** The family's type: Google Sans Flex on every Material style; the same in every app. */
fun familyTypography(round: Float = 0f): Typography = Typography().let { t ->
    fun f(s: TextStyle) = flex(s, round)
    Typography(
        displayLarge = f(t.displayLarge), displayMedium = f(t.displayMedium), displaySmall = f(t.displaySmall),
        headlineLarge = f(t.headlineLarge), headlineMedium = f(t.headlineMedium), headlineSmall = f(t.headlineSmall),
        titleLarge = f(t.titleLarge), titleMedium = f(t.titleMedium), titleSmall = f(t.titleSmall),
        bodyLarge = f(t.bodyLarge), bodyMedium = f(t.bodyMedium), bodySmall = f(t.bodySmall),
        labelLarge = f(t.labelLarge), labelMedium = f(t.labelMedium), labelSmall = f(t.labelSmall),
        displayLargeEmphasized = f(t.displayLargeEmphasized), displayMediumEmphasized = f(t.displayMediumEmphasized),
        displaySmallEmphasized = f(t.displaySmallEmphasized), headlineLargeEmphasized = f(t.headlineLargeEmphasized),
        headlineMediumEmphasized = f(t.headlineMediumEmphasized), headlineSmallEmphasized = f(t.headlineSmallEmphasized),
        titleLargeEmphasized = f(t.titleLargeEmphasized), titleMediumEmphasized = f(t.titleMediumEmphasized),
        titleSmallEmphasized = f(t.titleSmallEmphasized), bodyLargeEmphasized = f(t.bodyLargeEmphasized),
        bodyMediumEmphasized = f(t.bodyMediumEmphasized), bodySmallEmphasized = f(t.bodySmallEmphasized),
        labelLargeEmphasized = f(t.labelLargeEmphasized), labelMediumEmphasized = f(t.labelMediumEmphasized),
        labelSmallEmphasized = f(t.labelSmallEmphasized),
    )
}

/** Material 3 Expressive with the wallpaper's colours, Google Sans Flex and the expressive springs, in every owner app. */
@Composable
fun FamilyTheme(round: Float = 0f, motion: MotionScheme = MotionScheme.expressive(), dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = familyColors(dark)
    val typography = androidx.compose.runtime.remember(round) { familyTypography(round) }
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = motion, typography = typography) {
        CompositionLocalProvider(LocalFamilyDark provides dark, LocalPowerSave provides rememberPowerSave(),
            LocalAnimationsDisabled provides rememberAnimationsDisabled(), content = content)
    }
}

internal val LocalFamilyDark = androidx.compose.runtime.compositionLocalOf { false }
/** Host override for Remove animations in rendered previews and tests. */
val LocalAnimationsDisabled = androidx.compose.runtime.compositionLocalOf { false }

internal val decorationOff: Boolean
    @Composable get() = LocalPowerSave.current || LocalAnimationsDisabled.current

private val LocalInstrumentSurfaces = staticCompositionLocalOf { false }

/** Clock and Calculator use a deeper dark canvas than Settings on the same Pixel palette. */
@Composable
fun InstrumentSurfaces(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalInstrumentSurfaces provides true, content = content)
}

object Surfaces {
    val page: Color @Composable get() =
        if (LocalFamilyDark.current && LocalInstrumentSurfaces.current) MaterialTheme.colorScheme.surface
        else MaterialTheme.colorScheme.surfaceContainer

    val card: Color @Composable get() {
        val colors = MaterialTheme.colorScheme
        return if (LocalFamilyDark.current && LocalInstrumentSurfaces.current)
            androidx.compose.ui.graphics.lerp(colors.surfaceContainerLow, colors.surfaceContainer, .5f)
        else colors.surfaceBright
    }

    val control: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHighest
}

object UiTokens {
    val pageGutter = 16.dp
    /** The widest a page of rows grows on a wide window; past it the page stays centred, as a column of text does. */
    val pageMaxWidth = 840.dp
    val rowGap = 2.dp
    val rowOuterCorner = 20.dp
    val outerCorner = 28.dp
    val innerCorner = 4.dp
    val rowMinHeight = 72.dp
    val sectionTitleGap = 8.dp
    // Fitted Display subpage baselines, relative to the block after its 8 dp content inset.
    val sectionBaselineFromTop = 30.dp
    val sectionBaselineToGroup = (49f / 3f).dp
}

/** Battery Saver: decoration that costs power stops while it is on. Provided by [FamilyTheme]. */
val LocalPowerSave = staticCompositionLocalOf { false }

/** Tests and design galleries draw dialogs and sheets inline (a real window is missed by a capture). */
val LocalInline = staticCompositionLocalOf { false }
