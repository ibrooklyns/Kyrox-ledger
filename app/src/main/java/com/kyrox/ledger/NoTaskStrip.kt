package com.kyrox.ledger

/** Checked in, window still running (Running or Cooling), and no task title yet. */
fun needsTask(a: Account, now: Long): Boolean =
    a.isCheckedIn(now) && a.displayTitle.isBlank()

enum class NoTaskState { RUNNING, COOLING }

/**
 * The tab dots for checked-in accounts with no task title: at most two, one per state, never one per account.
 * The state of the earliest check-in comes first (drawn at the bottom); the other state, if any account is in
 * it, comes second (drawn on top, in full). Empty when no account is waiting for a task.
 */
fun noTaskDotStates(accounts: List<Account>, now: Long): List<NoTaskState> =
    accounts.filter { needsTask(it, now) }
        .sortedBy { it.lastCheckIn }
        .mapNotNull { if (it.isRunning(now)) NoTaskState.RUNNING else if (it.isCooling(now)) NoTaskState.COOLING else null }
        .distinct()

/** [needsTask] while Running: its strip and tab dot use the Running blue. */
fun runningNeedsTask(a: Account, now: Long): Boolean = needsTask(a, now) && a.isRunning(now)

/** [needsTask] while Cooling: its strip and tab dot use the Cooling orange. */
fun coolingNeedsTask(a: Account, now: Long): Boolean = needsTask(a, now) && a.isCooling(now)

fun countNeedingTask(accounts: List<Account>, now: Long): Int =
    accounts.count { needsTask(it, now) }
