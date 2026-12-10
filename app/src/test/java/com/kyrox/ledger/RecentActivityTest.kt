package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentActivityTest {
    private val now = 1_800_000_000_000L
    private val today0 = startOfDay(now)

    private fun entry(id: Long, ts: Long) = HistoryEntry(id = id, accountId = 1L, ts = ts, task = "")

    @Test fun groupsByCalendarDayOldestFirst() {
        val list = listOf(
            entry(1, today0 - 3 * HOUR_MS),   // yesterday
            entry(2, today0 + 1 * HOUR_MS),
            entry(3, today0 + 5 * HOUR_MS)
        )
        val days = groupActivityByDay(list)
        assertEquals(2, days.size)
        assertEquals(startOfDay(today0 - 1L), days[0].dayStart)
        assertEquals(listOf(1L), days[0].entries.map { it.id })
        assertEquals(listOf(2L, 3L), days[1].entries.map { it.id })
    }

    @Test fun emptyLogHasNoDays() {
        assertEquals(0, groupActivityByDay(emptyList()).size)
    }

    @Test fun dayHeaders() {
        assertEquals("Today", fmtDayHeader(today0, today0))
        assertEquals("Yesterday", fmtDayHeader(startOfDay(today0 - 1L), today0))
    }
}
