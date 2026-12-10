package com.kyrox.ledger

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One uninterrupted account run in a task's check-in history. */
internal data class LedgerFlowCard(
    val accountId: Long,
    val firstTs: Long,
    val lastEntry: HistoryEntry,
    val entries: List<HistoryEntry>
)

internal data class LedgerFlowTask(
    val key: String,
    val title: String,
    val latestTs: Long,
    val cards: List<LedgerFlowCard>,
    /** True for check-ins that never had a task name; one card per account, titled [UNTITLED_FLOW_TITLE]. */
    val untitled: Boolean = false
)

internal const val UNTITLED_FLOW_TITLE = "No task name"
/** Key of the Ledger "All" pill (never a real group name). */
internal const val LEDGER_ALL_KEY = "__ledger_all__"

internal data class LedgerFlowProject(
    val key: String,
    val label: String,
    val accounts: List<Account>
)

/** Group ordering follows the same existing section builder used by Groups. */
internal fun ledgerFlowProjects(
    accounts: List<Account>,
    groups: List<GroupInfo>,
    sort: GroupSort
): List<LedgerFlowProject> {
    val sections = sectionsOf(accounts, groups, sort)
    if (sections.none { it.name.isNotBlank() }) {
        return listOf(LedgerFlowProject("__all__", "All accounts", accounts))
    }
    return sections.map {
        LedgerFlowProject(if (it.name.isBlank()) "__none__" else it.name, it.name.ifBlank { "No group" }, it.members)
    }
}

internal fun normalizedFlowTitle(title: String): String =
    title.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

/** True only when the account's latest stored task is the task represented by this flow. */
internal fun accountMatchesLatestFlowTask(account: Account, taskTitle: String, untitled: Boolean = false): Boolean {
    val latestTitle = account.taskTitle.ifBlank { splitTask(account.lastTask).first }
    if (untitled) return normalizedFlowTitle(latestTitle).isBlank()
    val normalizedLatest = normalizedFlowTitle(latestTitle)
    return normalizedLatest.isNotBlank() && normalizedLatest == normalizedFlowTitle(taskTitle)
}

/**
 * Build project task chains only from real check-ins. Explicit thread IDs are authoritative;
 * legacy rows are matched by normalized title inside the project.
 */
internal fun buildLedgerFlowTasks(
    project: LedgerFlowProject,
    accounts: List<Account>,
    history: List<HistoryEntry>,
    threads: List<WorkThread> = emptyList(),
    now: Long
): List<LedgerFlowTask> {
    val memberIds = project.accounts.map { it.id }.toSet()
    val rows = history.filter {
        it.accountId in memberIds && it.isCheckIn
    }.sortedWith(compareBy<HistoryEntry> { it.ts }.thenBy { it.id })

    // Thread-linked and legacy rows share the same project-local normalized-title key.
    // Prefer the linked thread's title when one is available, but retain the row title
    // as a fallback for older or partially migrated history.
    val buckets = linkedMapOf<String, MutableList<HistoryEntry>>()
    val untitledKeys = mutableSetOf<String>()
    val displayTitles = linkedMapOf<String, String>()
    rows.forEach { entry ->
        val linkedTitle = entry.threadId?.let { id -> threads.firstOrNull { it.id == id }?.title }
            ?.takeIf { it.isNotBlank() }
        val rowTitle = splitTask(entry.task).first.ifBlank { entry.task.trim() }
        val taskTitle = rowTitle.ifBlank { linkedTitle.orEmpty() }
        val normalized = normalizedFlowTitle(taskTitle)
        if (normalized.isNotBlank()) {
            val key = "title:$normalized"
            buckets.getOrPut(key) { mutableListOf() }.add(entry)
            if (linkedTitle != null) displayTitles[key] = linkedTitle
            else if (key !in displayTitles) displayTitles[key] = rowTitle
        } else {
            // A check-in that never had a task name still happened: one card per account.
            val key = "untitled:${entry.accountId}"
            buckets.getOrPut(key) { mutableListOf() }.add(entry)
            untitledKeys += key
            displayTitles[key] = UNTITLED_FLOW_TITLE
        }
    }

    return buckets.mapNotNull { (key, entries) ->
        val chronological = entries.sortedWith(compareBy<HistoryEntry> { it.ts }.thenBy { it.id })
        val runs = mutableListOf<LedgerFlowCard>()
        chronological.forEach { e ->
            val previous = runs.lastOrNull()
            if (previous?.accountId == e.accountId) {
                runs[runs.lastIndex] = previous.copy(lastEntry = e, entries = previous.entries + e)
            } else {
                runs += LedgerFlowCard(e.accountId, e.ts, e, listOf(e))
            }
        }
        val title = displayTitles[key].orEmpty()
            .ifBlank { chronological.firstOrNull()?.let { splitTask(it.task).first.ifBlank { it.task.trim() } }.orEmpty() }
        if (runs.isEmpty() || title.isBlank()) null
        else LedgerFlowTask(key, title, chronological.maxOf { it.ts }, runs, untitled = key in untitledKeys)
    }.sortedWith(
        compareByDescending<LedgerFlowTask> { it.latestTs }
            .thenBy { it.title.lowercase(Locale.ROOT) }
    )
}

/** A task is live only when its final account still carries this task and has a live state. */
internal fun ledgerFlowTaskIsLive(task: LedgerFlowTask, accounts: List<Account>, now: Long): Boolean {
    val lastCard = task.cards.lastOrNull() ?: return false
    val account = accounts.firstOrNull { it.id == lastCard.accountId } ?: return false
    return accountMatchesLatestFlowTask(account, task.title, task.untitled) &&
        (account.isRunning(now) || account.isCooling(now) || account.isReady(now))
}

internal fun ledgerFlowDurationLabel(start: Long, nextStart: Long): String {
    val minutes = ((nextStart - start).coerceAtLeast(0L) / MINUTE_MS).toInt()
    val hours = minutes / 60
    val mins = minutes % 60
    return when {
        hours > 0 && mins > 0 -> "${hours}h ${mins}m"
        hours > 0 -> "${hours}h"
        else -> "${mins}m"
    }
}

internal fun ledgerFlowTime(ts: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))

/** Calendar-day label in the device's current locale and time zone. */
internal fun ledgerFlowDayLabel(ts: Long, now: Long): String {
    val locale = Locale.getDefault()
    val zone = java.util.TimeZone.getDefault()
    val today = Calendar.getInstance(zone, locale).apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val target = Calendar.getInstance(zone, locale).apply { timeInMillis = ts }
    fun sameDay(a: Calendar, b: Calendar): Boolean =
        a.get(Calendar.ERA) == b.get(Calendar.ERA) &&
            a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

    if (sameDay(target, today)) return "Today"
    val previousDay = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (sameDay(target, previousDay)) return "Yesterday"
    for (daysAgo in 2..6) {
        val recentDay = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
        if (sameDay(target, recentDay)) return SimpleDateFormat("EEE", locale).format(Date(ts))
    }
    return SimpleDateFormat("MMM d", locale).format(Date(ts))
}

internal fun ledgerFlowWaitLabel(minutes: Int): String {
    val value = minutes.coerceAtLeast(0)
    val hours = value / 60
    val mins = value % 60
    return when {
        hours > 0 && mins > 0 -> "${hours}h ${mins}m"
        hours > 0 -> "${hours}h"
        else -> "${mins}m"
    }
}


/** What one Ledger card is doing, as the card's status pill shows it. */
internal enum class FlowCardKind { HIT_LIMIT, COOLING, READY, WORKING, DONE }

internal data class FlowCardState(val kind: FlowCardKind, val coolingMinutes: Int = 0)

/** Same rules as the Ledger task card: only the last card of a task can be live, and only while it still carries that task. */
internal fun ledgerFlowCardState(task: LedgerFlowTask, index: Int, account: Account?, now: Long): FlowCardState {
    if (index != task.cards.lastIndex) return FlowCardState(FlowCardKind.HIT_LIMIT)
    val latest = account != null && accountMatchesLatestFlowTask(account, task.title, task.untitled)
    return when {
        account != null && latest && account.isCooling(now) ->
            FlowCardState(FlowCardKind.COOLING, ((account.resetAt - now).coerceAtLeast(0L) / MINUTE_MS).toInt())
        account != null && latest && account.isReady(now) -> FlowCardState(FlowCardKind.READY)
        account != null && latest && account.isRunning(now) -> FlowCardState(FlowCardKind.WORKING)
        else -> FlowCardState(FlowCardKind.DONE)
    }
}

/** One tapped card together with the task chain it belongs to. */
internal data class LedgerActivity(val task: LedgerFlowTask, val index: Int) {
    val card: LedgerFlowCard get() = task.cards[index]
    val previous: LedgerFlowCard? get() = task.cards.getOrNull(index - 1)
    val next: LedgerFlowCard? get() = task.cards.getOrNull(index + 1)
}

/** Finds the card for [accountId] that started at [firstTs], inside the project (group) that holds the account. */
internal fun findLedgerActivity(
    accounts: List<Account>,
    groups: List<GroupInfo>,
    groupSort: GroupSort,
    history: List<HistoryEntry>,
    threads: List<WorkThread>,
    accountId: Long,
    firstTs: Long,
    now: Long
): LedgerActivity? {
    val project = ledgerFlowProjects(accounts, groups, groupSort)
        .firstOrNull { project -> project.accounts.any { it.id == accountId } } ?: return null
    buildLedgerFlowTasks(project, accounts, history, threads, now).forEach { task ->
        val i = task.cards.indexOfFirst { it.accountId == accountId && it.firstTs == firstTs }
        if (i >= 0) return LedgerActivity(task, i)
    }
    return null
}
