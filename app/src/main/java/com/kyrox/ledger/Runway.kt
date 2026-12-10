package com.kyrox.ledger

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class RunwayVerdict { COVERED, TIGHT, SHORT, NONE }

data class RunwaySlot(
    val accountId: Long,
    val at: Long,
    val bookedThreadId: Long? = null
)

data class RunwayPeriod(
    val date: LocalDate,
    val slots: List<RunwaySlot>,
    val duePlans: List<WorkThread>,
    val verdict: RunwayVerdict
)

data class RunwayResult(val today: RunwayPeriod, val tomorrow: RunwayPeriod)

fun runway(
    accounts: List<Account>,
    threads: List<WorkThread>,
    bookings: List<SlotBooking>,
    now: Long,
    zone: ZoneId
): RunwayResult {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    fun period(date: LocalDate): RunwayPeriod {
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val slots = accounts.asSequence().filter { it.active }.mapNotNull { account ->
            val at = if (account.isReady(now)) now else account.resetAt
            at.takeIf { it >= start && it < end }?.let { RunwaySlot(account.id, it) }
        }.sortedBy { it.at }.map { slot ->
            val booking = bookings.firstOrNull { !it.done && it.accountId == slot.accountId && it.slotAt >= start && it.slotAt < end }
            slot.copy(bookedThreadId = booking?.threadId)
        }.toList()
        val due = threads.filter { it.status != ThreadStatus.DONE && it.due != null && it.due >= start && it.due < end }
            .sortedWith(compareBy<WorkThread> { it.due }.thenBy { it.priority }.thenBy { it.createdAt })
        val verdict = when {
            due.isEmpty() -> RunwayVerdict.NONE
            slots.size >= due.size -> RunwayVerdict.COVERED
            slots.size == due.size - 1 -> RunwayVerdict.TIGHT
            else -> RunwayVerdict.SHORT
        }
        return RunwayPeriod(date, slots, due, verdict)
    }
    return RunwayResult(period(today), period(today.plusDays(1)))
}
