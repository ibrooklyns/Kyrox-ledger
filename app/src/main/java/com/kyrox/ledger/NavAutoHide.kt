package com.kyrox.ledger

import androidx.compose.animation.core.animate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Velocity

// =============================================================================================
// Nav bar auto-hide (Settings > Appearance > Advanced).
//
// The pages and the nav bar live in two separate Compose views (see MainActivity), so they can't
// share state through composition. [NavAutoHide.offset] is snapshot state, like [PowerSave.on]:
// the page layer writes it from a scroll listener, the overlay layer reads it inside an offset
// lambda (layout phase only, so scrolling never recomposes anything).
// =============================================================================================
object NavAutoHide {
    /** 0f = nav bar shown, 1f = slid fully off the bottom. */
    var offset by mutableFloatStateOf(0f)
        internal set

    /** How far the bar travels, and how far a finger must scroll to take it from shown to hidden. */
    val Distance = 150.dp
}

/** Next offset after the content moved [dy] px: negative (scrolling down the page) hides, positive shows. */
internal fun navHideStep(current: Float, dy: Float, travelPx: Float): Float =
    if (travelPx <= 0f) current else (current - dy / travelPx).coerceIn(0f, 1f)

/** Where a half-hidden bar settles once the gesture ends. */
internal fun navHideSettle(current: Float): Float = if (current > 0.5f) 1f else 0f

/**
 * Listens to every scrollable page below it (lists and plain scroll columns alike) and drives
 * [NavAutoHide.offset]. Only scrolling that actually moved content counts, so a page too short to
 * scroll never hides the bar; pulling down at the very top always brings it back.
 */
internal class NavAutoHideConnection(private val travelPx: Float) : NestedScrollConnection {
    private var generation = 0

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        generation++
        if (available.y > 0f) {
            NavAutoHide.offset = 0f // dragging down with nothing left to scroll: the top
        } else if (consumed.y != 0f) {
            NavAutoHide.offset = navHideStep(NavAutoHide.offset, consumed.y, travelPx)
        }
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val mine = generation
        val from = NavAutoHide.offset
        val to = navHideSettle(from)
        if (from != to) {
            // pTween jumps straight there in power save mode.
            animate(from, to, animationSpec = pTween(180)) { v, _ ->
                if (generation == mine) NavAutoHide.offset = v
            }
        }
        return Velocity.Zero
    }
}
