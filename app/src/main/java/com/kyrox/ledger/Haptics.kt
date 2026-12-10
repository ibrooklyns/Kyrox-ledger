package com.kyrox.ledger

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** One switch (Settings → Haptic feedback) controls every vibration the app makes. */
object Haptics {
    @Volatile
    var enabled: Boolean = true

    /** Vibrator service, resolved once. Null when the device has none. */
    @Volatile
    internal var vibrator: Vibrator? = null

    @Volatile
    internal var vibratorResolved: Boolean = false

    /** Which composition primitives the motor can play (API 30+), resolved once. */
    @Volatile
    internal var primitives: Set<Int>? = null
}

/**
 * TICK / SELECT / CONFIRM / START / ERROR are the original feedback kinds and keep their meaning.
 * STEP, MAJOR and EDGE are the slider detents: a firm click per step, a heavier click on a landmark
 * value (e.g. every full hour of the tracking window) and a double thud at either end of the track.
 */
enum class Haptic { TICK, SELECT, CONFIRM, START, ERROR, STEP, MAJOR, EDGE }

@Suppress("DEPRECATION")
private fun View.resolveVibrator(): Vibrator? {
    if (Haptics.vibratorResolved) return Haptics.vibrator
    val app = context.applicationContext ?: context
    val v: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= 31) {
            (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Exception) {
        null
    }
    Haptics.vibrator = v?.takeIf { it.hasVibrator() }
    Haptics.vibratorResolved = true
    return Haptics.vibrator
}

private fun Vibrator.supportedPrimitives(): Set<Int> {
    Haptics.primitives?.let { return it }
    val found = HashSet<Int>()
    if (Build.VERSION.SDK_INT >= 30) {
        val all = intArrayOf(
            VibrationEffect.Composition.PRIMITIVE_CLICK,
            VibrationEffect.Composition.PRIMITIVE_TICK,
            THICK
        )
        val ok = try { arePrimitivesSupported(*all) } catch (_: Exception) { BooleanArray(all.size) }
        all.forEachIndexed { i, id -> if (ok[i]) found += id }
    }
    Haptics.primitives = found
    return found
}

private class Pulse(val primitive: Int, val scale: Float, val delayMs: Int = 0)

/** What one [Haptic] plays: primitives first (crisp, on modern motors), then a timed one-shot. */
private class Pattern(
    val pulses: List<Pulse>,
    val oneShotMs: Long,
    val oneShotAmp: Int
)

// Compile-time constants (inlined), so referencing them is safe below API 30.
private const val CLICK = VibrationEffect.Composition.PRIMITIVE_CLICK
private const val TICK_P = VibrationEffect.Composition.PRIMITIVE_TICK
// PRIMITIVE_THICK_CLICK is only declared from API 31 but its id (2) is valid input on API 30, where
// arePrimitivesSupported() simply reports it unsupported; a literal keeps compilation independent of that.
private const val THICK = 2

/** Every pattern is deliberately a notch stronger than the platform's default constant for that kind. */
private fun patternFor(kind: Haptic): Pattern? = when (kind) {
    Haptic.TICK -> Pattern(listOf(Pulse(CLICK, 0.7f)), 14, 200)
    Haptic.SELECT -> Pattern(listOf(Pulse(CLICK, 0.85f)), 18, 220)
    Haptic.CONFIRM -> Pattern(listOf(Pulse(THICK, 0.9f), Pulse(TICK_P, 0.7f, 45)), 30, 255)
    Haptic.START -> Pattern(listOf(Pulse(THICK, 1.0f)), 42, 255)
    Haptic.STEP -> Pattern(listOf(Pulse(CLICK, 1.0f)), 16, 240)
    Haptic.MAJOR -> Pattern(listOf(Pulse(THICK, 1.0f), Pulse(CLICK, 0.8f, 35)), 34, 255)
    Haptic.EDGE -> Pattern(listOf(Pulse(THICK, 1.0f), Pulse(THICK, 1.0f, 40)), 46, 255)
    Haptic.ERROR -> null // has its own rhythm below
}

/** Plays [kind] on the vibrator directly. Returns false when that was not possible (caller falls back). */
private fun View.vibratePattern(kind: Haptic): Boolean = try {
    val v = resolveVibrator()
    val pattern = patternFor(kind)
    if (v == null || pattern == null) {
        false
    } else {
        val prims = v.supportedPrimitives()
        if (Build.VERSION.SDK_INT >= 30 && pattern.pulses.all { it.primitive in prims }) {
            val c = VibrationEffect.startComposition()
            pattern.pulses.forEach { c.addPrimitive(it.primitive, it.scale, it.delayMs) }
            v.vibrate(c.compose())
            true
        } else if (Build.VERSION.SDK_INT >= 26 && v.hasAmplitudeControl()) {
            v.vibrate(VibrationEffect.createOneShot(pattern.oneShotMs, pattern.oneShotAmp))
            true
        } else {
            false
        }
    }
} catch (_: Exception) {
    false
}

/**
 * Error rhythm: three sharp pulses (short, short, longer) so it feels different from the single
 * soft CONFIRM tap and from the long buzz of START. Uses the haptic primitives where the motor
 * supports them, otherwise a timed waveform. Returns false when no vibrator could play it.
 */
@Suppress("DEPRECATION")
private fun View.vibrateError(): Boolean = try {
    val v: Vibrator? = resolveVibrator()
    if (v == null) {
        false
    } else if (Build.VERSION.SDK_INT >= 30 &&
        v.areAllPrimitivesSupported(
            VibrationEffect.Composition.PRIMITIVE_CLICK,
            VibrationEffect.Composition.PRIMITIVE_TICK
        )
    ) {
        v.vibrate(
            VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 55)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 55)
                .compose()
        )
        true
    } else if (Build.VERSION.SDK_INT >= 26) {
        val timings = longArrayOf(0, 22, 50, 22, 50, 38)
        val amps = intArrayOf(0, 255, 0, 255, 0, 255)
        v.vibrate(
            if (v.hasAmplitudeControl()) VibrationEffect.createWaveform(timings, amps, -1)
            else VibrationEffect.createWaveform(timings, -1)
        )
        true
    } else {
        v.vibrate(longArrayOf(0, 22, 50, 22, 50, 38), -1)
        true
    }
} catch (_: Exception) {
    false
}

@Suppress("DEPRECATION")
fun View.haptic(kind: Haptic) {
    if (!Haptics.enabled) return
    if (kind == Haptic.ERROR && vibrateError()) return
    if (kind != Haptic.ERROR && vibratePattern(kind)) return
    // Fallback (no usable vibrator motor control): the platform's own haptic constants.
    val constant = when (kind) {
        Haptic.TICK -> HapticFeedbackConstants.CLOCK_TICK
        Haptic.SELECT -> HapticFeedbackConstants.CONTEXT_CLICK
        Haptic.CONFIRM ->
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.START ->
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.GESTURE_START
            else HapticFeedbackConstants.LONG_PRESS
        Haptic.ERROR ->
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT
            else HapticFeedbackConstants.LONG_PRESS
        Haptic.STEP -> HapticFeedbackConstants.CONTEXT_CLICK
        Haptic.MAJOR, Haptic.EDGE ->
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.LONG_PRESS
    }
    // Our own toggle is the authority, so ignore the phone-wide "touch feedback" setting.
    performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
}

@Composable
fun rememberHaptic(): (Haptic) -> Unit {
    val view = LocalView.current
    return remember(view) { { kind: Haptic -> view.haptic(kind) } }
}
