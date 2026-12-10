package com.kyrox.ledger

import java.time.LocalDate
import java.time.ZoneId
import java.time.YearMonth

/** Date for a subscription billing day, clamped to the month's last calendar day. Month is 1..12. */
fun renewalDate(day: Int, year: Int, month: Int): LocalDate {
    require(day in 1..31) { "Billing day must be 1..31" }
    val ym = YearMonth.of(year, month)
    return ym.atDay(day.coerceAtMost(ym.lengthOfMonth()))
}

/** This month's renewal if it is today or later, otherwise the next month's renewal. */
fun nextRenewal(day: Int, today: LocalDate): LocalDate {
    val thisMonth = renewalDate(day, today.year, today.monthValue)
    return if (!thisMonth.isBefore(today)) thisMonth else {
        val next = today.plusMonths(1)
        renewalDate(day, next.year, next.monthValue)
    }
}

fun daysUntil(renewal: LocalDate, today: LocalDate): Long = java.time.temporal.ChronoUnit.DAYS.between(today, renewal)

/** Local 09:00 on renewal date minus lead days. */
fun reminderTime(renewal: LocalDate, leadDays: Int, zone: ZoneId): Long =
    renewal.minusDays(leadDays.coerceAtLeast(0).toLong()).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

/** Sum budgets for paid accounts whose clamped renewal date in this month is today or later. */
fun upcomingTotalThisMonth(accounts: List<Account>, today: LocalDate): Double = accounts
    .filter { it.plan == Plan.PAID && it.billingDay?.let { day -> day in 1..31 } == true && it.budget != null }
    .filter { renewalDate(it.billingDay!!, today.year, today.monthValue) >= today }
    .sumOf { it.budget ?: 0.0 }

fun renewalDisplay(day: Int, today: LocalDate): String {
    val target = nextRenewal(day, today)
    val remaining = daysUntil(target, today)
    return if (remaining == 0L) "Renews today" else "Renews in $remaining days"
}
