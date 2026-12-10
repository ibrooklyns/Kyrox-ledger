package com.kyrox.ledger

import java.text.SimpleDateFormat
import java.util.Locale

data class ImportRow(
    val name: String,
    val email: String,
    val group: String,
    val note: String,
    val active: Boolean,
    val provider: Provider = Provider.CLAUDE,
    val lastTask: String = "",
    val resetAt: Long = 0L,
    /** A timer in the file is a limit (COOLING), unless the status column says "running". */
    val limited: Boolean = true,
    val quietAlerts: Boolean = false,
    val plan: Plan = Plan.FREE,
    val budget: Double? = null,
    val billingDay: Int? = null
)

/** Only a status of "running" means the timer is an open window; anything else (or none) keeps it a limit. */
internal fun importLimited(status: String): Boolean = status.trim().lowercase() != "running"

private fun parseStamp(v: String): Long = runCatching {
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(v.trim())?.time ?: 0L
}.getOrDefault(0L)

/** Splits CSV / semicolon / tab separated text (also what you get when pasting cells from Excel). */
fun parseTable(text: String): List<List<String>> {
    val clean = text.removePrefix("\uFEFF")
    val firstLine = clean.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()
    val best = listOf(',', ';', '\t').maxByOrNull { d -> firstLine.count { it == d } } ?: ','
    val delim = if (firstLine.count { it == best } == 0) ',' else best

    val rows = ArrayList<List<String>>()
    var row = ArrayList<String>()
    val cell = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < clean.length) {
        val ch = clean[i]
        if (inQuotes) {
            if (ch == '"') {
                if (i + 1 < clean.length && clean[i + 1] == '"') {
                    cell.append('"')
                    i++
                } else {
                    inQuotes = false
                }
            } else {
                cell.append(ch)
            }
        } else if (ch == '"') {
            inQuotes = true
        } else if (ch == delim) {
            row.add(cell.toString().trim())
            cell.setLength(0)
        } else if (ch == '\n' || ch == '\r') {
            if (ch == '\r' && i + 1 < clean.length && clean[i + 1] == '\n') i++
            row.add(cell.toString().trim())
            cell.setLength(0)
            if (row.any { it.isNotEmpty() }) rows.add(row)
            row = ArrayList()
        } else {
            cell.append(ch)
        }
        i++
    }
    row.add(cell.toString().trim())
    if (row.any { it.isNotEmpty() }) rows.add(row)
    return rows
}

private fun headerIndex(head: List<String>, vararg names: String): Int =
    head.indexOfFirst { h -> names.any { it == h } }

private fun cellAt(row: List<String>, i: Int): String = if (i in row.indices) row[i] else ""

private fun parseActive(v: String): Boolean {
    val s = v.trim().lowercase()
    return s !in listOf("0", "false", "no", "n", "off", "inactive", "not in use", "unused")
}

private fun parseQuietAlerts(v: String): Boolean =
    v.trim().lowercase() in listOf("1", "true", "yes", "y", "on", "quiet", "silent")

private fun nameFromEmail(email: String): String {
    val local = email.substringBefore('@')
    return local.replace('.', ' ').replace('_', ' ').replaceFirstChar { it.uppercase() }
}

fun rowsToImport(table: List<List<String>>): List<ImportRow> {
    if (table.isEmpty()) return emptyList()
    val first = table[0]
    val head = first.map { it.lowercase().trim() }
    val knownHeader = listOf(
        "name", "nickname", "account", "label", "email", "e-mail", "mail", "gmail", "group", "provider", "quiet_alerts", "billing_day", "plan"
    )
    val hasHeader = first.none { it.contains('@') } && head.any { it in knownHeader }

    val out = ArrayList<ImportRow>()
    if (hasHeader) {
        val nameI = headerIndex(head, "name", "nickname", "account", "label")
        val emailI = headerIndex(head, "email", "e-mail", "mail", "gmail")
        val groupI = headerIndex(head, "group", "category", "tag", "folder")
        val noteI = headerIndex(head, "note", "notes", "details")
        val activeI = headerIndex(head, "active", "in use", "inuse", "status")
        val providerI = headerIndex(head, "provider", "ai", "model", "llm", "service", "type")
        val taskI = headerIndex(head, "last_task", "last task", "last_activity")
        val detailsI = headerIndex(head, "task_details", "task details")
        val resetI = headerIndex(head, "reset_time", "reset time")
        val quietI = headerIndex(head, "quiet_alerts", "quiet alerts", "quiet")
        val billingI = headerIndex(head, "billing_day", "billing day", "renewal day")
        val planI = headerIndex(head, "plan", "subscription")
        val budgetI = headerIndex(head, "budget", "monthly budget")
        for (row in table.drop(1)) {
            var email = cellAt(row, emailI)
            if (!email.contains('@')) email = row.firstOrNull { it.contains('@') }.orEmpty()
            if (!email.contains('@')) continue
            var name = cellAt(row, nameI)
            if (name.isBlank()) name = nameFromEmail(email)
            out.add(
                ImportRow(
                    name = name,
                    email = email,
                    group = cellAt(row, groupI),
                    note = cellAt(row, noteI),
                    active = if (activeI >= 0) parseActive(cellAt(row, activeI)) else true,
                    provider = Provider.parse(cellAt(row, providerI)),
                    // last_task holds the title in new exports (details in task_details); old files held the whole note.
                    lastTask = composeTask(cellAt(row, taskI), cellAt(row, detailsI)),
                    resetAt = parseStamp(cellAt(row, resetI)).takeIf { it > System.currentTimeMillis() } ?: 0L,
                    limited = importLimited(cellAt(row, activeI)),
                    quietAlerts = quietI >= 0 && parseQuietAlerts(cellAt(row, quietI)),
                    plan = Plan.fromDb(cellAt(row, planI).uppercase()),
                    budget = cellAt(row, budgetI).trim().replace(",", ".").toDoubleOrNull()?.takeIf { it >= 0 && it.isFinite() },
                    billingDay = cellAt(row, billingI).trim().toIntOrNull()?.takeIf { it in 1..31 }
                )
            )
        }
    } else {
        for (row in table) {
            val emailCell = row.firstOrNull { it.contains('@') } ?: continue
            var email = emailCell
            var name = row.firstOrNull { it.isNotBlank() && it != emailCell }.orEmpty()
            // "Name <mail@x.com>" style lines
            if (email.contains('<') && email.contains('>')) {
                val inside = email.substringAfter('<').substringBefore('>').trim()
                if (name.isBlank()) name = email.substringBefore('<').trim()
                email = inside
            }
            if (!email.contains('@')) continue
            if (name.isBlank()) name = nameFromEmail(email)
            var provider = Provider.CLAUDE
            var group = ""
            for (c in row) {
                if (c.isBlank() || c == emailCell || c == name) continue
                val known = Provider.entries.firstOrNull {
                    it.label.equals(c, ignoreCase = true) || it.name.equals(c, ignoreCase = true)
                }
                if (known != null) provider = known
                else if (group.isEmpty()) group = c
            }
            out.add(ImportRow(name, email, group, "", true, provider))
        }
    }
    return out
}

private fun csvEsc(v: String): String =
    if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' })
        "\"" + v.replace("\"", "\"\"") + "\""
    else v

/**
 * [includeActivity] adds the last recorded task, the last check-in and the reset time as it
 * stood at the moment of export. When it is off those columns are left out completely.
 */
fun accountsToCsv(list: List<Account>, includeActivity: Boolean, now: Long): String {
    val head = StringBuilder("name,email,provider,group,note,active,quiet_alerts,plan,budget,billing_day")
    if (includeActivity) head.append(",last_task,task_details,last_check_in,reset_time,status")
    val sb = StringBuilder(head).append('\n')
    for (a in list) {
        val cells = ArrayList<String>()
        cells.add(a.name); cells.add(a.email); cells.add(a.provider.label)
        cells.add(a.group); cells.add(a.note); cells.add(if (a.active) "yes" else "no")
        cells.add(if (a.quietAlerts) "yes" else "no")
        cells.add(a.plan.name)
        cells.add(a.budget?.let { fmtBudget(it) } ?: "")
        cells.add(a.billingDay?.takeIf { it in 1..31 }?.toString() ?: "")
        if (includeActivity) {
            cells.add(a.displayTitle)
            cells.add(if (a.lastTask == a.displayTitle) "" else a.lastTask)
            cells.add(if (a.lastCheckIn > 0) fmtDateTimeFull(a.lastCheckIn) else "")
            cells.add(if (a.resetAt > 0) fmtDateTimeFull(a.resetAt) else "")
            cells.add(
                when {
                    !a.active -> "not in use"
                    a.openRun -> "running"
                    a.resetAt <= now -> "ready"
                    a.limited -> "cooling"
                    else -> "running"
                }
            )
        }
        sb.append(cells.joinToString(",") { csvEsc(it) }).append('\n')
    }
    return sb.toString()
}

fun historyToCsv(history: List<HistoryEntry>, accounts: List<Account>): String {
    val byId = accounts.associateBy { it.id }
    val sb = StringBuilder("account,email,time,kind,task\n")
    for (h in history) {
        val a = byId[h.accountId]
        val cells = listOf(a?.name ?: "(deleted)", a?.email ?: "", fmtDateTimeFull(h.ts), h.kind ?: "CHECK_IN", h.task)
        sb.append(cells.joinToString(",") { csvEsc(it) }).append('\n')
    }
    return sb.toString()
}
