package com.kyrox.ledger

fun buildHandoffNote(title: String, details: String, fromName: String): String =
    listOf(title.trim(), details.trim(), fromName.trim()).filter { it.isNotEmpty() }.joinToString("\n")

/**
 * Accounts whose current task was handed to them: the newest check-in row of the account was written by a
 * handoff ([HistoryVia.PASSED]). Check-in rows have a null or CHECK_IN kind; other rows are ignored.
 */
fun passedInAccountIds(history: List<HistoryEntry>): Set<Long> = passedInSources(history).keys

/**
 * Same accounts as [passedInAccountIds], each mapped to the account that passed the task
 * (null for handoffs saved before the passer was recorded).
 */
fun passedInSources(history: List<HistoryEntry>): Map<Long, Long?> =
    history
        .filter { it.kind == null || it.kind == "CHECK_IN" }
        .groupBy { it.accountId }
        .mapNotNull { (accountId, rows) -> rows.maxByOrNull { it.ts }?.takeIf { it.via == HistoryVia.PASSED }?.let { accountId to it.fromAccountId } }
        .toMap()

/** A receiver whose unnamed handed-off task can take the name its passer has just been given. */
data class BlankHandoffFill(val receiverId: Long, val historyId: Long)

/**
 * Receivers to name after [passerId] gives its unnamed task a name: accounts that are still unnamed and whose
 * newest check-in is a handoff from [passerId] that carried no task text. An account that kept or got its own
 * title, or has since moved on to another check-in, is never touched.
 */
fun blankHandoffReceivers(history: List<HistoryEntry>, accounts: List<Account>, passerId: Long): List<BlankHandoffFill> {
    val newest = history
        .filter { it.kind == null || it.kind == "CHECK_IN" }
        .groupBy { it.accountId }
        .mapValues { (_, rows) -> rows.maxWithOrNull(compareBy<HistoryEntry> { it.ts }.thenBy { it.id })!! }
    return accounts.mapNotNull { a ->
        val row = newest[a.id] ?: return@mapNotNull null
        if (a.id == passerId || a.displayTitle.isNotBlank()) return@mapNotNull null
        if (row.via == HistoryVia.PASSED && row.fromAccountId == passerId && row.task.isBlank()) BlankHandoffFill(a.id, row.id) else null
    }
}

/** A history row's handoff tag, kept so a disconnect can be undone. */
data class HandoffLink(val rowId: Long, val via: String?, val fromAccountId: Long?)

/** One handoff in a task's path: [from] passed it to [to] at [ts]. */
data class HandoffEdge(val from: Long, val to: Long, val ts: Long)

/** What a card's linked-rings icon shows: blue while this account is running the task, grey otherwise; [collab] = two or more holders run it at once. */
data class HandoffBadge(val running: Boolean, val collab: Boolean, val tappable: Boolean)

/**
 * Tracks where a handed-off task has been, from the check-in history and each account's current task.
 * An account keeps the linked rings (grey, blue or Collab) until it is given a different task: a new check-in with
 * another title, an edit of its title, or cleared history. Checking in again on the same task changes nothing.
 */
class HandoffPaths(history: List<HistoryEntry>, accounts: List<Account>) {
    private val checkIns = history.filter { it.kind == null || it.kind == "CHECK_IN" }
    private val rowsByAccount: Map<Long, List<HistoryEntry>> =
        checkIns.groupBy { it.accountId }.mapValues { (_, rows) -> rows.sortedByDescending { it.ts } }
    private val titleOf: Map<Long, String> = accounts.associate { it.id to it.displayTitle.trim() }
    private val origins: Map<Long, HistoryEntry?> = titleOf.keys.associateWith { originOf(it) }
    val edges: List<HandoffEdge>
    /** The history rows behind [edges]. */
    private val edgeRows: List<HistoryEntry>

    /** The oldest titled check-in of the unbroken run of rows that are still [id]'s current task (blank rows bridge it). */
    private fun originOf(id: Long): HistoryEntry? {
        val title = titleOf[id].orEmpty()
        if (title.isEmpty()) return null
        var origin: HistoryEntry? = null
        var oldestBlank: HistoryEntry? = null
        var broken = false
        for (r in rowsByAccount[id].orEmpty()) {
            val t = splitTask(r.task).first.trim()
            if (t.isEmpty()) { oldestBlank = r; continue }
            if (t.equals(title, ignoreCase = true)) origin = r else { broken = true; break }
        }
        // A task that was handed off before it had a name and named afterwards: every row is blank, so the
        // oldest blank row is where it started. Only when no row carries another title.
        return origin ?: oldestBlank.takeIf { !broken }
    }

    init {
        edgeRows = checkIns
            .filter { it.via == HistoryVia.PASSED && it.fromAccountId != null }
            .filter { h ->
                // The passer's tag lasts while it is still on the task it passed.
                val from = h.fromAccountId!!
                val origin = origins[from]
                val passed = splitTask(h.task).first.trim()
                origin != null && origin.ts <= h.ts && (passed.isEmpty() || passed.equals(titleOf[from], ignoreCase = true))
            }
        edges = edgeRows.map { HandoffEdge(it.fromAccountId!!, it.accountId, it.ts) }
    }

    /**
     * The history rows that tie [id] to a shared task: the check-in it received its task by, and the check-ins by
     * which it passed the task on. Clearing their handoff tag disconnects [id] from the task.
     */
    fun linkRowIds(id: Long): List<Long> {
        val out = LinkedHashSet<Long>()
        origins[id]?.takeIf { it.via == HistoryVia.PASSED }?.let { out += it.id }
        edgeRows.filter { it.fromAccountId == id || it.accountId == id }.forEach { out += it.id }
        return out.toList()
    }

    /** Received its current task by a handoff. */
    private fun isReceiver(id: Long): Boolean {
        val o = origins[id] ?: return false
        if (o.via != HistoryVia.PASSED) return false
        if (splitTask(o.task).first.isNotBlank()) return true
        // Passed with no name: it counts only once the passer's name and this account's name are the same task.
        val from = o.fromAccountId ?: return false
        val fromTitle = titleOf[from].orEmpty()
        return fromTitle.isNotEmpty() && fromTitle.equals(titleOf[id], ignoreCase = true) && origins[from] != null
    }

    /** Whether this account's card shows the linked rings: it received the task, or passed it and has not moved on. */
    fun holds(id: Long): Boolean = isReceiver(id) || edges.any { it.from == id }

    /** Every account connected to [id] by handoffs, in the order the task travelled. Empty when [id] has no recorded link. */
    fun path(id: Long): List<Long> {
        if (edges.none { it.from == id || it.to == id }) return emptyList()
        val comp = linkedSetOf(id)
        val queue = ArrayDeque(listOf(id))
        while (queue.isNotEmpty()) {
            val x = queue.removeFirst()
            for (e in edges) {
                val other = if (e.from == x) e.to else if (e.to == x) e.from else null
                if (other != null && comp.add(other)) queue.addLast(other)
            }
        }
        val inside = edges.filter { it.from in comp && it.to in comp }
        val ordered = linkedSetOf<Long>()
        fun visit(n: Long) {
            if (ordered.add(n)) inside.filter { it.from == n }.sortedBy { it.ts }.forEach { visit(it.to) }
        }
        comp.filter { c -> inside.none { it.to == c } }.forEach { visit(it) }
        comp.forEach { visit(it) }
        return ordered.toList()
    }

    /** The icon for [a]'s task pill, or null when the card shows none. Blue only while [a] is running the task. */
    fun badge(a: Account, accounts: List<Account>, now: Long): HandoffBadge? {
        if (!holds(a.id)) return null
        val path = path(a.id)
        val running = a.isRunning(now)
        val runningHolders = path.count { pid -> holds(pid) && accounts.firstOrNull { it.id == pid }?.isRunning(now) == true }
        return HandoffBadge(running = running, collab = running && runningHolders >= 2, tappable = path.size >= 2)
    }
}

fun defaultLimitedUntil(account: Account, now: Long, windowMinutes: Int): Long =
    account.resetAt.takeIf { it > now } ?: windowEnd(now, windowMinutes)
