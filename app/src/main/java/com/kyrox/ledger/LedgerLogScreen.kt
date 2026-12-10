package com.kyrox.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val logFilters = listOf(
    LedgerHistoryFilter.ALL to "All",
    LedgerHistoryFilter.CHECK_INS to "Check-ins",
    LedgerHistoryFilter.HIT_LIMIT to "Hit limit",
    LedgerHistoryFilter.CHANGES to "Changes"
)

private data class LogDay(val title: String, val rows: List<HistoryEntry>)

private fun logDayTitle(ts: Long, now: Long): String {
    val a = Calendar.getInstance().apply { timeInMillis = ts }
    val b = Calendar.getInstance().apply { timeInMillis = now }
    val c = Calendar.getInstance().apply { timeInMillis = now - DAY_MS }
    fun sameDay(x: Calendar, y: Calendar) = x.get(Calendar.YEAR) == y.get(Calendar.YEAR) &&
        x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR)
    return when {
        sameDay(a, b) -> "Today"
        sameDay(a, c) -> "Yesterday"
        else -> SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(Date(ts))
    }
}

private val changeKinds = setOf(
    "RESET_CHANGED", "WINDOW_CHANGED", "TASK_EDITED", "PLAN_CHANGED",
    "ACCOUNT_ADDED", "ACCOUNT_DELETED", "STATUS_CHANGED", "UNDO"
)

private fun HistoryEntry.logActionLabel(): String = when (kind) {
    null, "CHECK_IN" -> "Check-in"
    "LIMIT_HIT" -> "Hit limit"
    "RESET_CHANGED" -> "Reset changed"
    "WINDOW_CHANGED" -> "Window changed"
    "TASK_EDITED" -> "Task edited"
    "PLAN_CHANGED" -> "Plan changed"
    "ACCOUNT_ADDED" -> "Account added"
    "ACCOUNT_DELETED" -> "Account deleted"
    "STATUS_CHANGED" -> "Status changed"
    "UNDO" -> "Undo"
    "THREAD_RELAY" -> "Thread relayed"
    else -> kind.removePrefix("THREAD_").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
}

@Composable
fun LedgerLogScreen(
    accounts: List<Account>,
    history: List<HistoryEntry>,
    now: Long,
    accountFocus: Long? = null,
    onOpenAccount: (Long) -> Unit,
    onClearAccountFocus: () -> Unit = {},
    /** Top-right button (same spot as the + on the other tabs): back to the tasks. */
    headerAction: @Composable () -> Unit = {}
) {
    val p = LocalPalette.current
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var filter by rememberSaveable { mutableStateOf(LedgerHistoryFilter.ALL) }
    val accountById = remember(accounts) { accounts.associateBy { it.id } }
    val days by produceState<List<LogDay>>(emptyList(), history, accounts, filter, accountFocus, now / DAY_MS) {
        value = withContext(Dispatchers.Default) {
            val filtered = history.asSequence()
                .filter { accountFocus == null || it.accountId == accountFocus }
                .filter { it.matchesLedgerHistoryFilter(filter) }
                .sortedWith(compareByDescending<HistoryEntry> { it.ts }.thenByDescending { it.id })
                .toList()
            filtered.groupBy { logDayTitle(it.ts, now) }.map { (day, rows) -> LogDay(day, rows) }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 14.dp, end = 14.dp,
            top = topInset + 6.dp,
            bottom = bottomInset + 100.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "log-header", contentType = "header") {
            Column(Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                Text(
                    "Ledger", color = p.text, fontSize = 28.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val focusAccount = accountFocus?.let { accountById[it] }
                    Text(
                        when {
                            accountFocus == null -> "Your activity across all accounts"
                            focusAccount != null -> "Account activity \u00b7 ${focusAccount.name} \u00b7 ${focusAccount.provider.label}"
                            else -> "Account activity"
                        },
                        color = p.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (accountFocus != null) {
                        Text(
                            "All accounts", color = p.accent, fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.pressable { onClearAccountFocus() }.padding(4.dp)
                        )
                    }
                }
                }
                headerAction()
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    logFilters.forEach { (option, label) ->
                        PillChip(label, filter == option) { filter = option }
                    }
                }
            }
        }

        if (days.isEmpty()) {
            item(key = "empty-log") {
                Text("No activity yet", color = p.sub, modifier = Modifier.padding(18.dp))
            }
        }
        days.forEachIndexed { index, day ->
            item(key = "day-$index-${day.title}") {
                Text(
                    day.title, color = p.sub, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp, top = if (index == 0) 4.dp else 14.dp, bottom = 2.dp)
                )
            }
            items(day.rows, key = { "history-${it.id}" }) { entry ->
                val account = accountById[entry.accountId]
                val deletedName = if (entry.kind == "ACCOUNT_DELETED") {
                    entry.task.substringAfter("·", "").substringBefore("(").trim()
                } else ""
                val title = account?.name ?: deletedName.ifBlank { "Account" }
                val provider = account?.provider?.label
                    ?: entry.task.substringAfter("(", "").substringBefore(")").takeIf { it.isNotBlank() }.orEmpty()
                val time = remember(entry.ts) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(entry.ts)) }
                val action = entry.logActionLabel()
                val actionColor = when {
                    entry.isCheckIn -> p.accent
                    entry.kind == "LIMIT_HIT" -> p.red
                    else -> p.orange
                }
                // Several providers have a near-black brand colour (Grok, GitHub Copilot, Cursor, Kimi, Suno ...).
                // As chip text on the dark card it vanished, so a too-dark colour falls back to the normal text colour.
                val brand = account?.provider?.brand
                val providerColor = when {
                    brand == null -> p.sub
                    p.dark && brand.luminance() < 0.12f -> p.text
                    else -> brand
                }
                val detail = when {
                    entry.kind != null && (entry.kind in changeKinds || entry.kind == "LIMIT_HIT") -> entry.task
                    entry.isCheckIn -> entry.task
                    else -> ""
                }.trim()
                // One compact row: time | title + provider chip / email / detail (all on the same left edge) | action.
                Row(
                    Modifier.fillMaxWidth().cardSurface(AppCardShape)
                        .then(if (account != null) Modifier.pressable(Role.Button) { onOpenAccount(account.id) } else Modifier)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(time, color = p.sub, fontSize = 12.sp, modifier = Modifier.width(44.dp).padding(top = 1.dp))
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                title, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (provider.isNotBlank()) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    provider, color = providerColor, fontSize = 10.sp, fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    modifier = Modifier.clip(AppPillShape)
                                        .background(providerColor.copy(alpha = 0.14f))
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                        val email = account?.email.orEmpty()
                        if (email.isNotBlank() && email != title) {
                            Text(email, color = p.sub, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (detail.isNotBlank()) {
                            Text(detail, color = p.sub, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    PillTag(action, actionColor)
                }
            }
        }
    }
}
