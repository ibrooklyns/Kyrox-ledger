package com.kyrox.ledger

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Pure backup policy shared by manual and scheduled backup creation. */
internal fun projectsPayloadForBackup(raw: String?, includeProjects: Boolean, demoMode: Boolean): String? =
    if (!includeProjects || demoMode) null else raw ?: "[]"

/** An old backup has no Projects payload and must not replace the current local value. */
internal fun projectsAfterRestore(current: String?, incoming: String?): String? = incoming ?: current

/** Returns only account ids that still exist; the task itself is retained if its assignment is stale. */
internal fun retainedProjectAccountIds(ids: List<Long>, validIds: Set<Long>): List<Long> = ids.filter { it in validIds }

private fun csvCell(value: String): String = "\"${value.replace("\"", "\"\"")}\""
private fun csvLine(values: List<String>): String = values.joinToString(",", transform = ::csvCell)

fun projectsJsonToCsv(raw: String, accountNames: Map<Long, String>): String = runCatching {
    val out = StringBuilder("Project,Parent task,Task,Status,Assigned account,Due date\n")
    val projects = JSONArray(raw)
    val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    fun walk(projectName: String, due: String, tasks: JSONArray, parent: String) {
        for (i in 0 until tasks.length()) {
            val task = tasks.getJSONObject(i)
            val title = task.optString("title")
            val status = when (task.optInt("status")) { 2 -> "Done"; 1 -> "In progress"; else -> "To do" }
            val account = if (task.isNull("account")) "" else accountNames[task.optLong("account")].orEmpty()
            out.append(csvLine(listOf(projectName, parent, title, status, account, due))).append('\n')
            walk(projectName, due, task.optJSONArray("children") ?: JSONArray(), if (parent.isBlank()) title else "$parent > $title")
        }
    }
    for (i in 0 until projects.length()) {
        val project = projects.getJSONObject(i)
        val due = if (project.isNull("due")) "" else dateFormat.format(Date(project.optLong("due")))
        walk(project.optString("title"), due, project.optJSONArray("tasks") ?: JSONArray(), "")
    }
    out.toString()
}.getOrDefault("Project,Parent task,Task,Status,Assigned account,Due date\n")

private fun parseCsv(text: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cell = StringBuilder()
    var quoted = false
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c == '"' && quoted && i + 1 < text.length && text[i + 1] == '"' -> { cell.append('"'); i++ }
            c == '"' -> quoted = !quoted
            c == ',' && !quoted -> { row.add(cell.toString()); cell.setLength(0) }
            (c == '\n' || c == '\r') && !quoted -> {
                if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                row.add(cell.toString()); cell.setLength(0)
                if (row.any { it.isNotBlank() }) rows.add(row)
                row = mutableListOf()
            }
            else -> cell.append(c)
        }
        i++
    }
    if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); if (row.any { it.isNotBlank() }) rows.add(row) }
    return rows
}

fun isProjectsCsv(text: String): Boolean = parseCsv(text).firstOrNull()?.map { it.trim().lowercase(Locale.ROOT) } ==
    listOf("project", "parent task", "task", "status", "assigned account", "due date")

/** Rebuilds a project task tree from the exported parent-path CSV. */
fun projectsCsvToJson(text: String, accountIdsByName: Map<String, Long> = emptyMap()): String? = runCatching {
    val rows = parseCsv(text)
    if (rows.size < 2 || !isProjectsCsv(text)) throw IllegalArgumentException("Not a Projects CSV")
    data class Node(val title: String, var status: Int, var account: Long?, val children: MutableList<Node> = mutableListOf())
    val projects = linkedMapOf<String, Pair<String, MutableList<Node>>>()
    rows.drop(1).forEach { row ->
        if (row.size < 6) return@forEach
        val projectName = row[0].trim(); val parentPath = row[1].trim(); val title = row[2].trim()
        if (projectName.isBlank() || title.isBlank()) return@forEach
        val status = when (row[3].trim().lowercase(Locale.ROOT)) { "done" -> 2; "in progress" -> 1; else -> 0 }
        val account = accountIdsByName[row[4].trim()]
        val entry = projects.getOrPut(projectName) { row[5].trim() to mutableListOf() }
        val path = if (parentPath.isBlank()) emptyList() else parentPath.split(" > ")
        var siblings = entry.second
        path.forEach { part ->
            val found = siblings.firstOrNull { it.title == part } ?: Node(part, 0, null).also { siblings.add(it) }
            siblings = found.children
        }
        val existing = siblings.firstOrNull { it.title == title }
        if (existing == null) siblings.add(Node(title, status, account)) else { existing.status = status; existing.account = account }
    }
    JSONArray().apply {
        projects.forEach { (name, data) ->
            fun nodeJson(node: Node): JSONObject = JSONObject().put("id", UUID.randomUUID().toString()).put("title", node.title)
                .put("status", node.status).put("account", node.account ?: JSONObject.NULL)
                .put("children", JSONArray().apply { node.children.forEach { put(nodeJson(it)) } })
            val due = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(data.first)?.time }.getOrNull()
            put(JSONObject().put("id", UUID.randomUUID().toString()).put("title", name).put("goal", "")
                .put("due", due ?: JSONObject.NULL).put("accounts", JSONArray()).put("groups", JSONArray())
                .put("tasks", JSONArray().apply { data.second.forEach { put(nodeJson(it)) } })
                .put("scope", "").put("risk", false).put("links", JSONArray()))
        }
    }.toString()
}.getOrNull()

internal fun retainedTaskAccountId(accountId: Long?, validIds: Set<Long>): Long? = accountId?.takeIf { it in validIds }

internal data class ProjectTaskAssignment<T>(val task: T, val accountId: Long?)
internal fun <T> sanitizeTaskAssignment(value: ProjectTaskAssignment<T>, validIds: Set<Long>): ProjectTaskAssignment<T> =
    value.copy(accountId = retainedTaskAccountId(value.accountId, validIds))
