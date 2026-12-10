package com.kyrox.ledger

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

fun startFromOffset(now: Long, minutes: Int): Long = now - minutes.coerceAtLeast(0) * MINUTE_MS

/** Most recent local occurrence of hour:minute, provided it is no more than 12 hours old. */
fun startFromClock(now: Long, hour: Int, minute: Int, zone: ZoneId): Long? {
    if (hour !in 0..23 || minute !in 0..59) return null
    val current = Instant.ofEpochMilli(now).atZone(zone)
    var candidate = ZonedDateTime.of(current.toLocalDate(), LocalTime.of(hour, minute), zone)
    if (candidate.toInstant().toEpochMilli() > now) candidate = candidate.minusDays(1)
    val result = candidate.toInstant().toEpochMilli()
    return result.takeIf { now - it <= 12L * HOUR_MS }
}
