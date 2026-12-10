package com.kyrox.ledger

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// =============================================================================================
// Power save mode.
//
// ONE switch (Settings > Appearance > Power save) that turns off everything in the app that costs
// battery: live backdrop blur, every animation, per-frame redraw loops and endless pulses.
//
// RULE FOR FUTURE FEATURES: anything that spends battery (a blur, an animation, an endless loop,
// polling, a wake-up) MUST be gated on [PowerSave.on] or built from the helpers below, so this one
// switch always controls it:
//   * animation specs ..... pTween(...) / pSpring(...)   (instead of tween / spring)
//   * lazy list motion .... Modifier.animateItem(...) is skipped when PowerSave.on
//   * live blur ........... BlurPanel / Modifier.blur are skipped when PowerSave.on
//   * endless animations .. don't start them when PowerSave.on
// PowerSave.on is Compose snapshot state, so composables that read it update by themselves.
// =============================================================================================
object PowerSave {
    /** True while power save mode is on. Set by MainViewModel; read anywhere. */
    var on by mutableStateOf(false)
        internal set

    /** [normal] normally, [saving] while power save is on. */
    inline fun <T> pick(normal: T, saving: T): T = if (on) saving else normal
}

/** Drop-in for tween(): zero length (so it jumps) while power save is on. */
fun <T> pTween(
    durationMillis: Int = 300,
    delayMillis: Int = 0,
    easing: Easing = FastOutSlowInEasing
): TweenSpec<T> =
    if (PowerSave.on) tween(0, 0, easing) else tween(durationMillis, delayMillis, easing)

/** Drop-in for spring(): so stiff (settles inside a frame) that it jumps while power save is on. */
fun <T> pSpring(
    dampingRatio: Float = Spring.DampingRatioNoBouncy,
    stiffness: Float = Spring.StiffnessMedium,
    visibilityThreshold: T? = null
): SpringSpec<T> =
    if (PowerSave.on) spring(1f, 1_000_000f, visibilityThreshold)
    else spring(dampingRatio, stiffness, visibilityThreshold)

/** Lazy list item motion (fade / glide to a new place): none while power save is on. */
@Suppress("UnusedReceiverParameter")
fun LazyItemScope.motionItem(): Modifier =
    if (PowerSave.on) Modifier else Modifier.animateItem()
