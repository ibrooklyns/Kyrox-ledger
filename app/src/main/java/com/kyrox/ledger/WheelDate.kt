package com.kyrox.ledger

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** A calendar date chosen on the wheels. [month] is 1-12. */
data class WheelYmd(val year: Int, val month: Int, val day: Int)

/** 28, 29, 30 or 31. [month] is 1-12 (out-of-range months are clamped). */
fun daysInMonth(year: Int, month: Int): Int = YearMonth.of(year, month.coerceIn(1, 12)).lengthOfMonth()

/** [day] limited to 1..last day of that month, so Feb 30 becomes Feb 28 / 29. */
fun clampDay(year: Int, month: Int, day: Int): Int = day.coerceIn(1, daysInMonth(year, month))

/** That date at 12:00 local time (seconds and millis zero), the same convention the stock picker used for due dates. */
fun dateToMillis(year: Int, month: Int, day: Int, zone: ZoneId): Long {
    val d = clampDay(year, month, day)
    return LocalDate.of(year, month.coerceIn(1, 12), d).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
}

fun millisToYmd(millis: Long, zone: ZoneId): WheelYmd {
    val d = java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    return WheelYmd(d.year, d.monthValue, d.dayOfMonth)
}
