package com.kyrox.ledger

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * When a Ready account's alert is held back by quiet hours: the later alert time, or 0 when nothing is held back
 * (alerts off, no reset time, not Ready, quiet hours off, or the alert time has already passed).
 */
fun heldAlertAt(a: Account, now: Long, quietOn: Boolean, startMin: Int, endMin: Int, zone: ZoneId): Long {
    if (!quietOn || !a.active || !a.notifyOn || a.resetAt <= 0L || !a.isReady(now)) return 0L
    val at = alertTime(a.resetAt, startMin, endMin, zone)
    return if (at > now) at else 0L
}

/** Returns the notification time, deferring resets that fall inside the configured quiet period. */
fun alertTime(resetAt: Long, startMin: Int, endMin: Int, zone: ZoneId): Long {
    val start = startMin.coerceIn(0, 1439)
    val end = endMin.coerceIn(0, 1439)
    if (start == end) return resetAt

    val reset = Instant.ofEpochMilli(resetAt).atZone(zone)
    val minute = reset.hour * 60 + reset.minute
    val quiet = if (start < end) minute >= start && minute < end
    else minute >= start || minute < end
    if (!quiet) return resetAt

    val endDate: LocalDate = when {
        start < end -> reset.toLocalDate()
        minute >= start -> reset.toLocalDate().plusDays(1)
        else -> reset.toLocalDate()
    }
    return endDate.atTime(end / 60, end % 60).atZone(zone).toInstant().toEpochMilli()
}
