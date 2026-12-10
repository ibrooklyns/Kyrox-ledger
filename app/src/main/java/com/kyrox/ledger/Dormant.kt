package com.kyrox.ledger

import java.time.Instant
import java.time.ZoneId

private const val DAY_MILLIS = 86_400_000L

/** Full elapsed days since the last check-in; null means the account has never been checked in. */
fun idleDays(lastCheckIn: Long, now: Long): Int? {
    if (lastCheckIn <= 0L) return null
    val elapsed = if (now <= lastCheckIn) 0L else now - lastCheckIn
    return (elapsed / DAY_MILLIS).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

/** True only for active, previously-used accounts idle for at least the configured full-day threshold. */
fun isDormant(a: Account, now: Long, thresholdDays: Int): Boolean {
    if (!a.active || thresholdDays <= 0 || a.lastCheckIn <= 0L) return false
    return (idleDays(a.lastCheckIn, now) ?: return false) >= thresholdDays
}

/** Next local 09:00 alarm time. If it is already 09:00 or later, use tomorrow. */
fun nextDormantAlertAt(now: Long, zone: ZoneId): Long {
    val localNow = Instant.ofEpochMilli(now).atZone(zone)
    val todayNine = localNow.toLocalDate().atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
    return if (todayNine > now) todayNine else localNow.toLocalDate().plusDays(1)
        .atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
}
