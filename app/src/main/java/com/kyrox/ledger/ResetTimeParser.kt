package com.kyrox.ledger

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ParsedTime(val resetAt: Long)

/** Parses the time formats commonly shown by service reset timers. */
fun parseResetTime(text: String, now: Long, zone: ZoneId): ParsedTime? {
    val input = text.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    if (input.isEmpty()) return null

    val durationText = input.removePrefix("in ").takeIf { it != input } ?: input
    val durationPattern = Regex("^(?:(\\d+)\\s*(?:h|hr|hrs|hour|hours))?\\s*(?:(\\d+)\\s*(?:m|min|mins|minute|minutes))?$")
    if (durationPattern.matches(durationText)) {
        val match = durationPattern.matchEntire(durationText) ?: return null
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: 0L
        if (match.groupValues[1].isEmpty() && match.groupValues[2].isEmpty()) return null
        val total = hours * 60L + minutes
        if (total <= 0L || total > 7L * 24L * 60L) return null
        val exact = now + total * 60_000L
        val rounded = ((exact + 59_999L) / 60_000L) * 60_000L
        return ParsedTime(rounded)
    }

    if (input.startsWith("in ") || input.contains(" today") || input.startsWith("today ") ||
        input.contains(" tomorrow") || input.startsWith("tomorrow ")) {
        // Day words are only valid with clock expressions, never durations.
        if (input.startsWith("in ")) return null
    }

    val tokens = input.split(' ').toMutableList()
    val day = when {
        tokens.firstOrNull() in setOf("today", "tomorrow") -> tokens.removeAt(0)
        tokens.lastOrNull() in setOf("today", "tomorrow") -> tokens.removeAt(tokens.lastIndex)
        else -> null
    }
    val clock = tokens.joinToString(" ")
    if (clock.isBlank() || tokens.any { it in setOf("today", "tomorrow") }) return null

    val twelve = Regex("^(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)$").matchEntire(clock)
    val twentyFour = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(clock)
    val time = when {
        twelve != null -> {
            val h = twelve.groupValues[1].toIntOrNull() ?: return null
            val m = twelve.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            if (h !in 1..12 || m !in 0..59) return null
            LocalTime.of((h % 12) + if (twelve.groupValues[3] == "pm") 12 else 0, m)
        }
        twentyFour != null -> {
            val h = twentyFour.groupValues[1].toIntOrNull() ?: return null
            val m = twentyFour.groupValues[2].toIntOrNull() ?: return null
            if (h !in 0..23 || m !in 0..59) return null
            LocalTime.of(h, m)
        }
        else -> return null
    }
    val current = Instant.ofEpochMilli(now).atZone(zone)
    val today = current.toLocalDate()
    val date = when (day) {
        "today" -> today
        "tomorrow" -> today.plusDays(1)
        else -> if (time.isAfter(current.toLocalTime())) today else today.plusDays(1)
    }
    if (day == "today" && !time.isAfter(current.toLocalTime())) return null
    val result = ZonedDateTime.of(date, time, zone).toInstant().toEpochMilli()
    return result.takeIf { it > now }?.let(::ParsedTime)
}

fun describeReset(p: ParsedTime, now: Long, zone: ZoneId): String {
    val currentDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val reset = Instant.ofEpochMilli(p.resetAt).atZone(zone)
    val day = when (reset.toLocalDate()) {
        currentDate -> "today"
        currentDate.plusDays(1) -> "tomorrow"
        else -> reset.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
    }
    return "Resets $day at ${reset.format(DateTimeFormatter.ofPattern("HH:mm"))}"
}
