package com.kyrox.ledger

import java.time.Instant
import java.time.ZoneId

/** Where a wheel time lands: [targetMs] is the moment, [minutesAway] is rounded UP to whole minutes. */
data class WheelTarget(val targetMs: Long, val minutesAway: Int, val isTomorrow: Boolean)

/**
 * Same rule as [nextOccurrence]: today at hour:minute (seconds 0) if that is strictly after now,
 * otherwise tomorrow. Exactly "now" counts as passed.
 */
fun wheelTarget(hour: Int, minute: Int, nowMs: Long, zone: ZoneId): WheelTarget {
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    var target = today.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    var tomorrow = false
    if (target <= nowMs) {
        target = today.plusDays(1).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
        tomorrow = true
    }
    val minutes = ((target - nowMs + 59_999L) / 60_000L).toInt()
    return WheelTarget(target, minutes, tomorrow)
}

/** '45m', '1h 40m', '1h 0m', '24h 0m' (hours only, never days). */
fun fmtInHm(minutes: Int): String {
    val m = minutes.coerceAtLeast(0)
    val h = m / 60
    return if (h > 0) "${h}h ${m % 60}m" else "${m}m"
}

/** The index showing [value] that is closest to [currentIndex], going either way round a loop of [count]. */
fun nearestIndex(currentIndex: Int, value: Int, count: Int): Int {
    val base = currentIndex - Math.floorMod(currentIndex, count) + value
    return listOf(base, base + count, base - count).minByOrNull { Math.abs(it - currentIndex) }!!
}
