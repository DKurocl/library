package ua.olex.family

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * The family's haptic vocabulary on the PC, where there is no motor to play it: the same calls as on the phone, each doing
 * nothing, so a shared part asks for its feedback the same way on both.
 */
class Haptics internal constructor() {
    fun play() = Unit
    fun pause() = Unit
    fun skip(forward: Boolean) = Unit
    fun like(on: Boolean) = Unit
    fun spin() = Unit
    fun scrub(speed: Float) = Unit
    fun edge() = Unit
    fun toggle(on: Boolean) = Unit
    fun threshold() = Unit
    fun tick() = Unit
    fun longPress() = Unit
    fun confirm() = Unit
}

@Composable
fun rememberHaptics(): Haptics = remember { Haptics() }
