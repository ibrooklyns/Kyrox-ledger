package com.kyrox.ledger

import android.os.SystemClock
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val LOOP_BLOCKS = 200
private const val MIN_HAPTIC_GAP_MS = 35L
private val RowHeight = 36.dp
private val LabelHeight = 24.dp

/** 1.0 in the middle row, [a1] one row away, [a2] two or more rows away; linear in between. */
private fun ring(d: Float, a0: Float, a1: Float, a2: Float): Float = when {
    d <= 1f -> a0 + (a1 - a0) * d
    d <= 2f -> a1 + (a2 - a1) * (d - 1f)
    else -> a2
}

/** The item whose centre is closest to the middle row. Offsets are relative to the content area, whose height is exactly one row. */
private fun LazyListState.middleIndex(): Int =
    layoutInfo.visibleItemsInfo.minByOrNull { abs(it.offset) }?.index ?: -1

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WheelPicker(
    count: Int,
    value: Int,
    onValueChange: (Int) -> Unit,
    format: (Int) -> String,
    label: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    /** Height of one row. The selection band drawn by the caller must use the same value. */
    rowHeight: Dp = RowHeight,
    fontSize: TextUnit = 22.sp,
    /** true = endless wheel (hours, minutes, months, days); false = stops at the first and last value (years). */
    loop: Boolean = true
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val reduceMotion = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val total = if (loop) count * LOOP_BLOCKS else count
    val centreBase = if (loop) count * (LOOP_BLOCKS / 2) else 0
    val startIndex = centreBase + value.coerceIn(0, count - 1)

    // Item index i is placed at the top of the content area, which is the middle row (2 rows of padding above).
    val state = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val fling = rememberSnapFlingBehavior(state)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestValue by rememberUpdatedState(value)
    var middle by remember { mutableIntStateOf(startIndex) }
    // The value the wheel currently stands on. Programmatic moves set it first, so they stay silent.
    var shown by remember { mutableIntStateOf(value) }
    val lastHaptic = remember { longArrayOf(0L) }

    // Middle value changed (user scroll or fling): haptic (rate-limited) + callback.
    LaunchedEffect(state, count) {
        snapshotFlow { state.middleIndex() }
            .distinctUntilChanged()
            .collect { idx ->
                if (idx < 0) return@collect
                middle = idx
                val v = idx % count
                if (v == shown) return@collect
                shown = v
                val t = SystemClock.uptimeMillis()
                if (t - lastHaptic[0] >= MIN_HAPTIC_GAP_MS) {
                    lastHaptic[0] = t
                    haptic(Haptic.TICK)
                }
                latestOnChange(v)
            }
    }

    // Value changed from outside: shortest way round, no haptic, no callback.
    LaunchedEffect(value) {
        if (value != shown) {
            snapshotFlow { state.isScrollInProgress }.first { !it }
            val target = latestValue.coerceIn(0, count - 1)
            if (target != shown) {
                shown = target
                state.scrollToItem(if (loop) nearestIndex(middle, target, count) else target)
            }
        }
    }

    // Silent re-centre once the wheel is at rest near either end of the loop.
    LaunchedEffect(state, count) {
        snapshotFlow { state.isScrollInProgress }.filter { !it }.collect {
            val idx = state.middleIndex()
            if (loop && idx >= 0 && (idx < count || idx >= total - count)) {
                state.scrollToItem(centreBase + idx % count)
            }
        }
    }

    val goTo: (Int) -> Unit = { target ->
        val t = target.coerceIn(0, total - 1)
        scope.launch {
            if (reduceMotion) state.scrollToItem(t) else state.animateScrollToItem(t)
        }
    }
    val desc = contentDescription

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().height(LabelHeight).clearAndSetSemantics { },
            contentAlignment = Alignment.Center
        ) {
            Text(label, color = p.faint, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        LazyColumn(
            state = state,
            flingBehavior = fling,
            contentPadding = PaddingValues(vertical = rowHeight * 2),
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight * 5)
                .semantics {
                    this.contentDescription = desc
                    stateDescription = format(middle % count)
                    customActions = listOf(
                        CustomAccessibilityAction("Next value") { goTo(middle + 1); true },
                        CustomAccessibilityAction("Previous value") { goTo(middle - 1); true }
                    )
                }
        ) {
            items(total) { index ->
                val isMiddle by remember(index) { derivedStateOf { middle == index } }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        .pointerInput(index) {
                            detectTapGestures { if (index != middle) goTo(index) }
                        }
                        .graphicsLayer {
                            val info = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                            val d = if (info == null) 3f else abs(info.offset) / rowHeight.toPx()
                            alpha = ring(d, 1f, 0.55f, 0.25f)
                            val s = ring(d, 1f, 0.88f, 0.78f)
                            scaleX = s
                            scaleY = s
                        }
                        .clearAndSetSemantics { },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        format(index % count),
                        color = if (isMiddle) p.text else p.sub,
                        fontSize = fontSize,
                        fontWeight = if (isMiddle) FontWeight.Bold else FontWeight.Normal,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Hours and minutes as two independent looping wheels with a shared band and a ':' between them. */
@Composable
fun WheelTimePicker(
    hour: Int,
    minute: Int,
    onChange: (hour: Int, minute: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val latestHour by rememberUpdatedState(hour)
    val latestMinute by rememberUpdatedState(minute)
    val latestOnChange by rememberUpdatedState(onChange)
    val midOffset = LabelHeight + RowHeight * 2

    Box(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = midOffset)
                .fillMaxWidth()
                .height(RowHeight)
                .clip(AppPillShape)
                .background(p.insetSurface)
                .clearAndSetSemantics { }
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 36.dp)) {
            WheelPicker(
                count = 24, value = hour,
                onValueChange = { latestOnChange(it, latestMinute) },
                format = { String.format("%02d", it) },
                label = "H", contentDescription = "Hours",
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(32.dp))
            WheelPicker(
                count = 60, value = minute,
                onValueChange = { latestOnChange(latestHour, it) },
                format = { String.format("%02d", it) },
                label = "M", contentDescription = "Minutes",
                modifier = Modifier.weight(1f)
            )
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = midOffset)
                .height(RowHeight)
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center
        ) {
            Text(":", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = "tnum"))
        }
    }
}

private fun monthName(month1to12: Int): String =
    java.time.Month.of(month1to12.coerceIn(1, 12))
        .getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())

/**
 * Month, Day and Year as three wheels with a shared selection band. Month and Day loop, Year stops at
 * [minYear] / [maxYear]. The Day wheel follows the month's length; a day that no longer exists is clamped
 * (Jan 31 then February gives Feb 28 / 29). [month] is 1-12.
 */
@Composable
fun WheelDatePicker(
    year: Int,
    month: Int,
    day: Int,
    onChange: (year: Int, month: Int, day: Int) -> Unit,
    modifier: Modifier = Modifier,
    minYear: Int = 2000,
    maxYear: Int = 2100
) {
    val p = LocalPalette.current
    val rowH = 40.dp
    val fs = 20.sp
    val y = year.coerceIn(minYear, maxYear)
    val m = month.coerceIn(1, 12)
    val dim = daysInMonth(y, m)
    val d = day.coerceIn(1, dim)
    val latestY by rememberUpdatedState(y)
    val latestM by rememberUpdatedState(m)
    val latestD by rememberUpdatedState(d)
    val latestOnChange by rememberUpdatedState(onChange)
    val midOffset = LabelHeight + rowH * 2

    Box(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = midOffset)
                .fillMaxWidth()
                .height(rowH)
                .clip(AppPillShape)
                .background(p.insetSurface)
                .clearAndSetSemantics { }
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            WheelPicker(
                count = 12, value = m - 1,
                onValueChange = { nm ->
                    val month2 = nm + 1
                    latestOnChange(latestY, month2, clampDay(latestY, month2, latestD))
                },
                format = { monthName(it + 1) },
                label = "Month", contentDescription = "Month",
                modifier = Modifier.weight(1.8f),
                rowHeight = rowH, fontSize = fs
            )
            Spacer(Modifier.width(8.dp))
            // Recreated when the month length changes, because the wheel's item count is fixed per instance.
            key(dim) {
                WheelPicker(
                    count = dim, value = d - 1,
                    onValueChange = { nd -> latestOnChange(latestY, latestM, nd + 1) },
                    format = { (it + 1).toString() },
                    label = "Day", contentDescription = "Day",
                    modifier = Modifier.weight(0.8f),
                    rowHeight = rowH, fontSize = fs
                )
            }
            Spacer(Modifier.width(8.dp))
            WheelPicker(
                count = maxYear - minYear + 1, value = y - minYear,
                onValueChange = { ny ->
                    val year2 = minYear + ny
                    latestOnChange(year2, latestM, clampDay(year2, latestM, latestD))
                },
                format = { (minYear + it).toString() },
                label = "Year", contentDescription = "Year",
                modifier = Modifier.weight(1.1f),
                rowHeight = rowH, fontSize = fs, loop = false
            )
        }
    }
}
