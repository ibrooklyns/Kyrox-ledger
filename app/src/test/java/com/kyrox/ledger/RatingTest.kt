package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RatingTest {
    private fun r(hist: Long, ts: Long, lasted: Int? = null, outcome: Int? = null, account: Long = 1L) =
        WindowRating(account, hist, ts, lasted = lasted, outcome = outcome)

    @Test fun noLastedAnswerMeansNoPower() {
        assertNull(powerOf(emptyList()))
        assertNull(powerOf(listOf(r(1, 1, outcome = 3))))
        assertNull(powerOf(listOf(r(1, 1))))
    }

    @Test fun powerAveragesTheLastFiveLastedAnswers() {
        val list = (1..7).map { r(it.toLong(), it.toLong(), lasted = if (it <= 2) 1 else 5) }
        val p = powerOf(list)!!
        assertEquals(5, p.windows)
        assertEquals(5.0, p.value, 0.0001)
        assertEquals(5, p.filled)
    }

    @Test fun powerRoundsToFilledSegments() {
        val p = powerOf(listOf(r(1, 1, lasted = 2), r(2, 2, lasted = 3)))!!
        assertEquals(2.5, p.value, 0.0001)
        assertEquals(3, p.filled)
        assertEquals("4.0", fmtPower(4.0))
    }

    @Test fun skippedWindowsAreIgnoredByPower() {
        val p = powerOf(listOf(r(1, 1, lasted = 4), r(2, 2), r(3, 3, outcome = 1)))!!
        assertEquals(1, p.windows)
        assertEquals(4.0, p.value, 0.0001)
        assertEquals(1.0, p.averages[RatingQ.OUTCOME]!!, 0.0001)
    }

    @Test fun powerIsPerAccount() {
        val map = powerByAccount(listOf(r(1, 1, lasted = 5, account = 1), r(2, 2, lasted = 1, account = 2), r(3, 3, account = 3)))
        assertEquals(2, map.size)
        assertEquals(5, map[1L]!!.filled)
        assertEquals(1, map[2L]!!.filled)
    }

    private val now = 100L * 3_600_000L
    private fun acct(id: Long, checkIn: Long, hist: Long, active: Boolean = true) =
        Account(id = id, name = "A$id", email = "a$id@x.com", active = active, lastCheckIn = checkIn, currentCheckInId = hist)

    @Test fun pendingNeedsAnAgeBetweenMinAndMax() {
        assertNull(pendingWindow(listOf(acct(1, now - 60_000L, 10)), emptyList(), now))
        assertNotNull(pendingWindow(listOf(acct(1, now - RATING_MIN_AGE_MS, 10)), emptyList(), now))
        assertNotNull(pendingWindow(listOf(acct(1, now - RATING_MAX_AGE_MS, 10)), emptyList(), now))
        assertNull(pendingWindow(listOf(acct(1, now - RATING_MAX_AGE_MS - 1, 10)), emptyList(), now))
    }

    @Test fun pendingSkipsRatedDismissedInactiveAndNeverCheckedIn() {
        val rated = listOf(WindowRating(1, 10, now))
        assertNull(pendingWindow(listOf(acct(1, now - 600_000L, 10)), rated, now))
        assertNull(pendingWindow(listOf(acct(1, now - 600_000L, 10, active = false)), emptyList(), now))
        assertNull(pendingWindow(listOf(acct(1, 0L, 0)), emptyList(), now))
    }

    @Test fun pendingPicksTheNewestCheckIn() {
        val list = listOf(acct(1, now - 3_600_000L, 10), acct(2, now - 600_000L, 11))
        assertEquals(2L, pendingWindow(list, emptyList(), now)!!.id)
    }

    @Test fun answersAreReadAndReplacedByQuestion() {
        var w = WindowRating(1, 1, 1)
        assertTrue(!w.hasAnswers)
        w = w.with(RatingQ.CONTEXT, 3)
        assertEquals(3, w.answer(RatingQ.CONTEXT))
        assertTrue(w.hasAnswers)
        assertEquals("Mostly", RatingQ.UNDERSTOOD.options[2])
        assertEquals("Good", optionLabel(RatingQ.OUTCOME, 2.6))
    }
}
