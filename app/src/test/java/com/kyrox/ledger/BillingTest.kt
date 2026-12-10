package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class BillingTest {
    @Test fun day31ClampsInNonLeapFebruary() {
        assertEquals(LocalDate.of(2025, 2, 28), renewalDate(31, 2025, 2))
    }

    @Test fun day31ClampsInLeapFebruary() {
        assertEquals(LocalDate.of(2024, 2, 29), renewalDate(31, 2024, 2))
    }

    @Test fun day30And31ClampInThirtyDayMonths() {
        assertEquals(LocalDate.of(2026, 4, 30), renewalDate(31, 2026, 4))
        assertEquals(LocalDate.of(2026, 4, 30), renewalDate(30, 2026, 4))
    }

    @Test fun renewalTodayIsThisMonth() {
        val today = LocalDate.of(2026, 5, 15)
        assertEquals(today, nextRenewal(15, today))
    }

    @Test fun rolloverAcrossMonthAndYear() {
        assertEquals(LocalDate.of(2026, 6, 1), nextRenewal(1, LocalDate.of(2026, 5, 31)))
        assertEquals(LocalDate.of(2027, 1, 5), nextRenewal(5, LocalDate.of(2026, 12, 6)))
    }

    @Test fun reminderAtNineLocalMinusLeadDays() {
        val zone = ZoneId.of("America/New_York")
        val target = LocalDate.of(2026, 6, 10)
        val actual = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(reminderTime(target, 2, zone)), zone)
        assertEquals(LocalDate.of(2026, 6, 8), actual.toLocalDate())
        assertEquals(9, actual.hour)
        assertEquals(0, actual.minute)
    }

    @Test fun upcomingSumExcludesRenewalsAlreadyPassedAndFreeAccounts() {
        val today = LocalDate.of(2026, 6, 15)
        val accounts = listOf(
            Account(1, "A", "a", plan = Plan.PAID, budget = 20.0, billingDay = 20),
            Account(2, "B", "b", plan = Plan.PAID, budget = 30.0, billingDay = 10),
            Account(3, "C", "c", plan = Plan.FREE, budget = 40.0, billingDay = 20),
            Account(4, "D", "d", plan = Plan.PAID, budget = null, billingDay = 20)
        )
        assertEquals(20.0, upcomingTotalThisMonth(accounts, today), 0.001)
    }
}
