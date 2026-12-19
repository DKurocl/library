package ua.olex.family

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import android.view.RoundedCorner
import android.view.animation.PathInterpolator
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/*
 * The kit on Android: what the phone does its own way. The PC has the same functions in family/desktop.
 */

/** Google Sans Flex at [weight], from the app's fonts. */
internal fun familyFont(weight: FontWeight, settings: FontVariation.Settings): Font =
    Font(R.font.google_sans_flex, weight = weight, variationSettings = settings)

/**
 * The wallpaper's colours. Robolectric's wallpaper palette has the wrong tones (its containers come out mid-grey, where a Pixel's
 * are light in the light theme), so a render would judge colours that no phone shows. Renders take Material's own expressive
 * scheme instead: the same tone structure as the wallpaper's, only another hue. A phone always gets the wallpaper's colours.
 */
@Composable
internal fun familyColors(dark: Boolean): ColorScheme {
    val context = LocalContext.current
    val renders = android.os.Build.FINGERPRINT == "robolectric"
    return when {
        renders -> if (dark) androidx.compose.material3.darkColorScheme() else androidx.compose.material3.expressiveLightColorScheme()
        dark -> dynamicDarkColorScheme(context)
        else -> dynamicLightColorScheme(context)
    }
}

@Composable
internal fun rememberAnimationsDisabled(): Boolean {
    val context = LocalContext.current
    var disabled by remember { mutableStateOf(!android.animation.ValueAnimator.areAnimatorsEnabled()) }
    DisposableEffect(context) {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { disabled = !android.animation.ValueAnimator.areAnimatorsEnabled() }
        }
        context.contentResolver.registerContentObserver(android.provider.Settings.Global.getUriFor(
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        observer.onChange(false)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return disabled
}


@Composable
fun rememberPowerSave(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var on by remember { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { on = power?.isPowerSaveMode == true }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return on
}

/** The platform owns the dialog scrim. Run inside the dialog composition. */
@Composable
internal fun PixelDialogDim() {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        window?.setDimAmount(.60f)
    }
}

internal fun cubicCurve(x1: Float, y1: Float, x2: Float, y2: Float): FamilyCurve =
    PathInterpolator(x1, y1, x2, y2).let { curve -> FamilyCurve(curve::getInterpolation) }

internal fun pathCurve(build: Path.() -> Unit): FamilyCurve =
    PathInterpolator(Path().apply(build).asAndroidPath()).let { curve -> FamilyCurve(curve::getInterpolation) }

private val globe by lazy { ClockGlobe() }

/** Clock's bedtime and language icons, drawn with the platform's stroking; false for every other icon. */
internal fun clockGlyph(name: String, into: Path, fill: Float, phase: Float): Boolean = when (name) {
    "bedtime" -> { ClockBedtime.build(into.asAndroidPath(), fill, phase); true }
    "language" -> { globe.build(into.asAndroidPath(), phase, fill); true }
    else -> false
}

/** The system's predictive back: the gesture's progress as it happens, ending in a commit or a cancel. */
@Composable
internal fun FamilyBackHandler(enabled: Boolean, onBack: suspend (Flow<FamilyBackEvent>) -> Unit) {
    PredictiveBackHandler(enabled) { events ->
        onBack(events.map { e ->
            FamilyBackEvent(e.progress, e.touchY, e.swipeEdge == BackEventCompat.EDGE_RIGHT,
                e.frameTimeMillis.takeIf { it > 0 } ?: SystemClock.uptimeMillis())
        })
    }
}

/** The screen's corner radius and refresh rate, from the window the app is in. */
@Composable
internal fun rememberWindowFacts(): WindowFacts {
    val view = LocalView.current
    return remember(view) {
        WindowFacts(
            cornerRadiusPx = {
                val insets = view.rootWindowInsets
                listOf(RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
                    RoundedCorner.POSITION_BOTTOM_LEFT, RoundedCorner.POSITION_BOTTOM_RIGHT)
                    .maxOf { insets?.getRoundedCorner(it)?.radius ?: 0 }.toFloat()
            },
            refreshRate = { view.display?.refreshRate },
        )
    }
}

/**
 * Draws [glyph] at gesture time [t] into a native canvas whose 0..960 square is the symbol: the
 * outlined form, with the filled form revealed inside a circle growing from the centre as [fill]
 * goes from 0 to 1.
 */
fun MotionGlyph.render(canvas: android.graphics.Canvas, fill: Float, t: Float, paint: android.graphics.Paint, empty: Path, solid: Path, pose: Pose) {
    canvas.save()
    canvas.translate(0f, 960f)
    when {
        fill <= 0.002f -> { buildPath(0f, t, empty, pose); canvas.drawPath(empty.asAndroidPath(), paint) }
        fill >= 0.998f -> { buildPath(1f, t, solid, pose); canvas.drawPath(solid.asAndroidPath(), paint) }
        else -> {
            buildPath(0f, t, empty, pose); buildPath(1f, t, solid, pose)
            val wipe = android.graphics.Path().apply { addCircle(480f, -480f, 700f * fill, android.graphics.Path.Direction.CW) }
            canvas.save(); canvas.clipOutPath(wipe); canvas.drawPath(empty.asAndroidPath(), paint); canvas.restore()
            canvas.save(); canvas.clipPath(wipe); canvas.drawPath(solid.asAndroidPath(), paint); canvas.restore()
        }
    }
    canvas.restore()
}

/** Back with no gesture of its own, while [enabled]: the system's Back on the phone, Esc or the mouse's back button on the PC. */
@Composable
fun FamilyBack(enabled: Boolean = true, onBack: () -> Unit) = androidx.activity.compose.BackHandler(enabled, onBack)
