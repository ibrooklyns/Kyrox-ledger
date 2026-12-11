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

internal fun retainedTaskAccountId(accountId: Long?, validIds: Set<Long>): Long? = accountId?.takeIf { it in validIds }

internal data class ProjectTaskAssignment<T>(val task: T, val accountId: Long?)
internal fun <T> sanitizeTaskAssignment(value: ProjectTaskAssignment<T>, validIds: Set<Long>): ProjectTaskAssignment<T> =
    value.copy(accountId = retainedTaskAccountId(value.accountId, validIds))
