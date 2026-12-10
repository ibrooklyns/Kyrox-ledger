package com.kyrox.ledger

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// =============================================================================================
// Ledger tab: pure logic (no Compose, no Android). Everything here is unit tested in LedgerTest.
// =============================================================================================

/** Entries shown at first in the Log, and added by each "Show more". */
internal const val LEDGER_PAGE = 30

/** Date range chips of the Log. [days] = 0 means no limit. Same meaning as the Stats ranges. */
enum class LedgerRange(val label: String, val days: Int) {
    WEEK("7 days", 7),
    MONTH("30 days", 30),
    ALL("All", 0)
}

/**
 * What the Log is narrowed to. [group] follows the Accounts pills: null = every group, a blank string =
 * accounts without a group, otherwise a group name (compared ignoring case).
 */
internal data class LedgerFilter(
    val provider: Provider? = null,
    val group: String? = null,
    val range: LedgerRange = LedgerRange.ALL,
    val query: String = "",
    /** Only this account's entries (opened from its page); null = every account. */
    val accountId: Long? = null
) {
    /** True when anything narrows the list; drives "Clear filters". */
    val isActive: Boolean
        get() = provider != null || group != null || range != LedgerRange.ALL || query.isNotBlank() || accountId != null
}

/** Start of the oldest day a range includes (today counts as day 1, like Stats). 0 = no limit. */
internal fun ledgerSince(range: LedgerRange, now: Long): Long =
    if (range.days == 0) 0L else startOfDay(now) - (range.days - 1) * DAY_MS

/** The name a row shows for an account. */
internal fun ledgerName(a: Account): String = a.name.ifBlank { a.email }

private fun matchesGroup(a: Account, group: String): Boolean =
    if (group.isBlank()) a.group.isBlank() else a.group.trim().equals(group.trim(), ignoreCase = true)

/**
 * Splits a search box entry into lower-case words. Blank input gives no words (= no search).
 */
internal fun searchTokens(query: String): List<String> =
    query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }

/**
 * Log rows after every filter, oldest first (ties: lower id first, so the order is stable).
 *
 * - Range keeps entries from the start of the oldest included day.
 * - Service and group keep entries of matching accounts; entries of deleted accounts never match them.
 * - Search: every word must appear in the task text or the account name (case-insensitive, any order).
 *   Entries of deleted accounts can still be found through their task text.
 */
internal fun filterLedger(
    entries: List<HistoryEntry>,
    accounts: List<Account>,
    filter: LedgerFilter,
    now: Long
): List<HistoryEntry> {
    val byId = accounts.associateBy { it.id }
    val since = ledgerSince(filter.range, now)
    val words = searchTokens(filter.query)
    return entries
        .filter { e ->
            if (e.ts < since) return@filter false
            if (filter.accountId != null && e.accountId != filter.accountId) return@filter false
            val a = byId[e.accountId]
            if (filter.provider != null && a?.provider != filter.provider) return@filter false
            if (filter.group != null && (a == null || !matchesGroup(a, filter.group))) return@filter false
            if (words.isNotEmpty()) {
                val hay = ((a?.let { ledgerName(it) } ?: "") + " " + e.task).lowercase()
                if (!words.all { hay.contains(it) }) return@filter false
            }
            true
        }
        .sortedWith(compareBy<HistoryEntry> { it.ts }.thenBy { it.id })
}

/** The first [shown] entries of the filtered list (never more than there are). */
internal fun ledgerPage(list: List<HistoryEntry>, shown: Int): List<HistoryEntry> =
    list.take(shown.coerceAtLeast(0))

/** How many entries the next "Show more" adds: a full page, or whatever is left. */
internal fun ledgerMoreCount(total: Int, shown: Int): Int =
    (total - shown.coerceAtLeast(0)).coerceIn(0, LEDGER_PAGE)

/** The page size after one "Show more". */
internal fun ledgerNextShown(total: Int, shown: Int): Int =
    shown.coerceAtLeast(0) + ledgerMoreCount(total, shown)

/** Which empty message the Log shows, if any. */
internal enum class LedgerEmpty { NONE, NO_HISTORY, NO_MATCH }

internal fun ledgerEmptyKind(allCount: Int, filteredCount: Int): LedgerEmpty = when {
    filteredCount > 0 -> LedgerEmpty.NONE
    allCount == 0 -> LedgerEmpty.NO_HISTORY
    else -> LedgerEmpty.NO_MATCH
}

/** Services that have at least one account, in the order of the [Provider] list. */
internal fun ledgerProviders(accounts: List<Account>): List<Provider> {
    val used = accounts.map { it.provider }.toSet()
    return Provider.entries.filter { it in used }
}

/**
 * Group chips: created groups first (in their order), then any group name found only on accounts, each once
 * (case-insensitive). A blank entry ("No group") is added last, but only when named groups exist and some
 * account has none. With no named group at all the list is empty, so the row stays hidden.
 */
internal fun ledgerGroupOptions(accounts: List<Account>, groups: List<GroupInfo>): List<String> {
    val out = ArrayList<String>()
    fun add(name: String) {
        val n = name.trim()
        if (n.isNotEmpty() && out.none { it.equals(n, ignoreCase = true) }) out.add(n)
    }
    groups.forEach { add(it.name) }
    accounts.forEach { add(it.group) }
    if (out.isNotEmpty() && accounts.any { it.group.isBlank() }) out.add("")
    return out
}

// ---- Now ----------------------------------------------------------------------------------

internal enum class NowStatus { READY, COOLING }

/** One card of the Now pane. */
internal data class NowItem(val account: Account, val title: String, val status: NowStatus)

/** An account has a thread when it has a task headline or task details. */
internal fun hasCurrentTask(a: Account): Boolean = a.taskTitle.isNotBlank() || a.lastTask.isNotBlank()

/**
 * One item per account that is in use and has a current task. Ready ones first (most recently checked in
 * first, then the user's own order), then cooling ones, soonest reset first.
 */
internal fun nowItems(accounts: List<Account>, now: Long): List<NowItem> =
    accounts
        .filter { it.active && hasCurrentTask(it) }
        .map { a ->
            NowItem(
                account = a,
                title = a.displayTitle.ifBlank { a.lastTask.trim() },
                status = if (a.isReady(now)) NowStatus.READY else NowStatus.COOLING
            )
        }
        .sortedWith(
            compareBy<NowItem> { it.status.ordinal }
                .thenBy { if (it.status == NowStatus.COOLING) it.account.resetAt else 0L }
                .thenByDescending { it.account.lastCheckIn }
                .thenBy { it.account.position }
                .thenBy { it.account.id }
        )

/** "Ready", or "Cooling · 14:30 · in 36m" (the same clock time and countdown the Resets tab shows). */
internal fun nowStatusText(a: Account, now: Long): String =
    if (a.isReady(now)) "Ready"
    else if (a.openRun) "Running · ${fmtElapsed(now - a.lastCheckIn)}"
    else "Cooling · ${fmtTime(a.resetAt)} · in ${fmtRemaining(a.resetAt - now)}"

/** "Checked in 2h ago", or "Not checked in yet". */
internal fun nowCheckInText(a: Account, now: Long): String =
    if (a.lastCheckIn <= 0L) "Not checked in yet" else "Checked in ${fmtAgo(a.lastCheckIn, now)}"

// ---- tab safety ---------------------------------------------------------------------------

/**
 * Turns a stored tab name into a tab without ever throwing. The old "GROUPS" name now means the Ledger tab;
 * anything unknown (or null) opens Accounts. Nothing stores the tab today; this keeps it safe if that changes.
 */
internal fun parseMainTab(name: String?): MainTab = when (name) {
    null -> MainTab.ACCOUNTS
    "GROUPS" -> MainTab.LEDGER
    "STATS" -> MainTab.PROJECTS
    "RESET" -> MainTab.PROMPTS
    else -> MainTab.entries.firstOrNull { it.name == name } ?: MainTab.ACCOUNTS
}


/** Case-insensitive, whitespace-trimmed title matching; blank titles never match. */
internal fun matchThreadTitle(title: String, threads: List<WorkThread>): WorkThread? {
    val normalized = title.trim().replace(Regex("\\s+"), " ")
    if (normalized.isBlank()) return null
    return threads.firstOrNull { it.title.trim().replace(Regex("\\s+"), " ").equals(normalized, true) }
}

/** Priority score: higher priority and sooner due dates rank first; active work outranks plans. */
internal fun threadRank(thread: WorkThread, now: Long): Long {
    val statusScore = when (thread.status) {
        ThreadStatus.ACTIVE -> 4L
        ThreadStatus.WAITING -> 3L
        ThreadStatus.PLANNED -> 2L
        ThreadStatus.DONE -> 0L
    }
    val dueScore = thread.due?.let { (30L - ((it - now) / 86_400_000L).coerceIn(-30L, 30L)) } ?: 0L
    return statusScore * 1000L + thread.priority.coerceIn(1, 3) * 100L + dueScore
}

internal fun deriveThreadStatus(accounts: List<Account>, linkedAccountIds: Set<Long>, now: Long, planned: Boolean = false): ThreadStatus {
    if (planned) return ThreadStatus.PLANNED
    if (linkedAccountIds.isEmpty()) return ThreadStatus.ACTIVE
    val linked = accounts.filter { it.id in linkedAccountIds }
    return if (linked.isNotEmpty() && linked.all { !it.isReady(now) }) ThreadStatus.WAITING
    else ThreadStatus.ACTIVE
}

// ---- Smart thread ranking -----------------------------------------------------------------

internal data class RankedThread(
    val thread: WorkThread,
    val importance: Int,
    val idleDays: Int,
    val score: Int,
    val lastAccount: Account?,
    val readyAccount: Account?,
    val handoffAccount: Account?,
    val nextAccount: Account?,
    val nextReadyAt: Long?,
    val feasibleNow: Boolean
)

/** Due-date component from the Ledger ranking specification. */
internal fun dueBoost(due: Long?, now: Long): Int = when {
    due == null -> 0
    due - now < DAY_MS -> 40       // overdue or due within 24 hours
    due - now < 3 * DAY_MS -> 20
    else -> 10                      // three days or more away
}

internal fun threadIdleDays(thread: WorkThread, history: List<HistoryEntry>, now: Long): Int {
    val last = history.asSequence().filter { it.threadId == thread.id }.maxOfOrNull { it.ts } ?: thread.updatedAt
    return (idleDays(last, now) ?: 0).coerceAtMost(7)
}

/**
 * Deterministic Ledger ranking. Account feasibility is not part of score: preferred-provider ready
 * accounts are selected by last-account affinity, then the smart picker (SmartPick.kt).
 * Creation order (oldest first), then id, resolves equal scores.
 */
internal fun rankThreads(
    threads: List<WorkThread>, accounts: List<Account>, history: List<HistoryEntry>, now: Long,
    events: List<PickEvent> = emptyList(),
    windowMinutesFor: (Account) -> Int = { DEFAULT_WINDOW_MINUTES }
): List<RankedThread> {
    val ranked = threads.filter { it.status != ThreadStatus.DONE }.map { t ->
        val idle = threadIdleDays(t, history, now)
        val score = t.priority.coerceIn(1, 3) * 10 + dueBoost(t.due, now) + idle * 3
        val threadHistory = history.filter { it.threadId == t.id }
        val lastEntry = threadHistory.maxWithOrNull(compareBy<HistoryEntry> { it.ts }.thenBy { it.id })
        val lastAccount = lastEntry?.let { e -> accounts.firstOrNull { it.id == e.accountId } }
        val eligible = accounts.filter { it.active && (t.preferredProvider == null || it.provider == t.preferredProvider) }
        val ready = eligible.filter { it.isReady(now) }
        val favored = lastAccount?.takeIf {
            it in ready && (t.needs == null || it.bestFor.isEmpty() || t.needs in it.bestFor)
        }
        val picked = favored ?: pickNext(eligible, now, events, windowMinutesFor, t.needs)?.account
        val otherReady = accounts.filter { it.active && it.isReady(now) && it.id != lastAccount?.id }
        val handoffAccount = pickNext(otherReady, now, events, windowMinutesFor, t.needs)?.account
        val nextAccount = if (picked != null) picked else eligible.filter { it.resetAt > now }.minWithOrNull(compareBy<Account> { it.resetAt }.thenBy { it.lastCheckIn }.thenBy { it.position }.thenBy { it.id })
        val nextAt = if (picked != null) now else nextAccount?.resetAt
        RankedThread(t, score, idle, score, lastAccount, picked, handoffAccount, nextAccount, nextAt, picked != null)
    }.sortedWith(compareByDescending<RankedThread> { it.score }.thenBy { it.thread.createdAt }.thenBy { it.thread.id })
    return ranked
}

/** Highest-ranked runnable thread; if blocked, the earliest unblock among the top three. */
internal fun pinnedThread(ranked: List<RankedThread>): RankedThread? =
    ranked.firstOrNull { it.feasibleNow } ?: ranked.take(3).filter { it.nextReadyAt != null }
        .minWithOrNull(compareBy<RankedThread> { it.nextReadyAt }.thenBy { it.thread.createdAt }.thenBy { it.thread.id })

/** A real check-in (or a legacy row without a kind). Continue / handoff choices are not check-ins and are not counted as such. */
internal val HistoryEntry.isCheckIn: Boolean get() = kind == null || kind == "CHECK_IN"

internal fun priorityLabel(priority: Int): String = when (priority) {
    1 -> "Low"
    3 -> "High"
    else -> "Normal"
}

/** Text of a log row: the task, or a plain description for rows that record a Ledger choice. */
internal fun ledgerEntryText(e: HistoryEntry): String = when (e.kind) {
    "THREAD_CONTINUE" -> if (e.task.isBlank()) "Continued" else "Continued: ${e.task}"
    "THREAD_HANDOFF" -> if (e.task.isBlank()) "Handoff chosen" else "Handoff chosen: ${e.task}"
    "THREAD_RELAY" -> "Relay prompt copied"
    else -> if (e.task.isBlank()) "Checked in" else e.task
}

/** How a check-in came about, stored on the history row so the Log can show a small tag for it. */
object HistoryVia {
    const val UP_NEXT = "UPNEXT"
    const val CARD = "CARD"
    const val SHEET = "SHEET"
    const val PASSED = "PASSED"
    const val NOTIFICATION = "NOTIFICATION"
    const val AUTOMATION = "AUTOMATION"
    private const val SWIPED_PREFIX = "SWIPED:"

    /** Up next accepted after [swipes] suggestions were swiped away first. */
    fun swiped(swipes: Int): String = SWIPED_PREFIX + swipes.coerceAtLeast(1)

    internal fun swipesOf(via: String?): Int? =
        via?.takeIf { it.startsWith(SWIPED_PREFIX) }?.removePrefix(SWIPED_PREFIX)?.toIntOrNull()
}

internal enum class ViaTone { NEXT, NEUTRAL, PASSED }

internal data class ViaTag(val label: String, val tone: ViaTone)

/** The Log tag for a row, or null when the way it was checked in is unknown (older rows) or does not apply. */
internal fun HistoryEntry.viaTag(): ViaTag? {
    if (kind == "THREAD_RELAY") return ViaTag("Relayed", ViaTone.NEXT)
    if (!isCheckIn) return null
    HistoryVia.swipesOf(via)?.let { n ->
        return ViaTag("Up next \u00B7 after $n ${if (n == 1) "swipe" else "swipes"}", ViaTone.NEXT)
    }
    return when (via) {
        HistoryVia.UP_NEXT -> ViaTag("Up next", ViaTone.NEXT)
        HistoryVia.CARD -> ViaTag("Expanded card", ViaTone.NEUTRAL)
        HistoryVia.SHEET -> ViaTag("Check-in sheet", ViaTone.NEUTRAL)
        HistoryVia.PASSED -> ViaTag("Passed on", ViaTone.PASSED)
        HistoryVia.NOTIFICATION -> ViaTag("Reminder", ViaTone.NEUTRAL)
        HistoryVia.AUTOMATION -> ViaTag("Automation", ViaTone.NEUTRAL)
        else -> null
    }
}

/** Small tag on a plan card; blank for plans from before the origin was tracked. */
internal fun threadSourceLabel(source: String): String = when (source) {
    ThreadSource.CHECK_IN -> "from check-in"
    ThreadSource.MANUAL -> "made by you"
    else -> ""
}

// ---- Day grouping of the Log (moved here from the removed Stats screen) ----

/** One calendar day of the activity log; [entries] are oldest first. */
internal data class ActivityDay(val dayStart: Long, val entries: List<HistoryEntry>)

/** Splits a log into calendar days, oldest day first and oldest entry first within each day. */
internal fun groupActivityByDay(entries: List<HistoryEntry>): List<ActivityDay> =
    entries.sortedWith(compareBy<HistoryEntry> { it.ts }.thenBy { it.id })
        .groupBy { startOfDay(it.ts) }
        .map { (day, list) -> ActivityDay(day, list) }

/** "Today", "Yesterday", otherwise e.g. "Mon 30 Nov". */
internal fun fmtDayHeader(dayStart: Long, today0: Long): String = when {
    dayStart == today0 -> "Today"
    dayStart == startOfDay(today0 - 1L) -> "Yesterday"
    else -> SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(dayStart))
}

/** The activity-log filter categories. New event kinds stay additive and never count as check-ins. */
internal enum class LedgerHistoryFilter { ALL, CHECK_INS, HIT_LIMIT, CHANGES }

internal fun HistoryEntry.matchesLedgerHistoryFilter(filter: LedgerHistoryFilter): Boolean = when (filter) {
    LedgerHistoryFilter.ALL -> true
    LedgerHistoryFilter.CHECK_INS -> isCheckIn
    LedgerHistoryFilter.HIT_LIMIT -> kind == "LIMIT_HIT"
    LedgerHistoryFilter.CHANGES -> !isCheckIn && kind != "LIMIT_HIT"
}
