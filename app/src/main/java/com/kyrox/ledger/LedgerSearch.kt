package com.kyrox.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One search result: a task card of the activity Ledger (same grouping, title and status as the card). */
internal data class SearchHit(
    /** Key of the [LedgerFlowTask]; the Ledger scrolls that card to the top. */
    val key: String,
    val title: String,
    /** Context only (accounts and last activity); it is never searched. */
    val subtitle: String,
    /** Group the card sits in, so the Ledger can open that group. */
    val projectKey: String,
    /** Status of the task's last card: Working, Cooling, Ready or Done. */
    val status: FlowCardKind
)

/**
 * Searches the tasks the activity Ledger shows, and only those: every typed word must appear in the task
 * title or in the text of one of its check-ins (any order, case-insensitive). Account names and emails are
 * never searched, and check-ins without a task name have no text to find. Live tasks come first, then the
 * most recent.
 */
internal fun searchTasks(
    query: String,
    accounts: List<Account>,
    groups: List<GroupInfo>,
    groupSort: GroupSort,
    history: List<HistoryEntry>,
    threads: List<WorkThread>,
    now: Long
): List<SearchHit> {
    val words = searchTokens(query)
    if (words.isEmpty()) return emptyList()
    val byId = accounts.associateBy { it.id }
    val found = ArrayList<Pair<LedgerFlowTask, String>>()
    ledgerFlowProjects(accounts, groups, groupSort).forEach { project ->
        buildLedgerFlowTasks(project, accounts, history, threads, now)
            .filter { !it.untitled }
            .filter { task ->
                val hay = (task.title + " " + task.cards.flatMap { c -> c.entries.map { it.task } }.joinToString(" ")).lowercase()
                words.all { hay.contains(it) }
            }
            .forEach { found += it to project.key }
    }
    return found
        .sortedWith(
            compareByDescending<Pair<LedgerFlowTask, String>> { ledgerFlowTaskIsLive(it.first, accounts, now) }
                .thenByDescending { it.first.latestTs }
        )
        .map { (task, projectKey) ->
            val last = task.cards.last()
            val count = task.cards.size
            val sub = "$count ${if (count == 1) "account" else "accounts"} \u00B7 " +
                "${ledgerFlowDayLabel(task.latestTs, now)} ${ledgerFlowTime(task.latestTs)}"
            val state = ledgerFlowCardState(task, task.cards.lastIndex, byId[last.accountId], now)
            SearchHit(task.key, task.title, sub, projectKey, state.kind)
        }
}

/** The search bar: always under the title. No Cancel button; an ✕ appears once there is text. */
@Composable
internal fun LedgerSearchBar(
    query: String,
    onQuery: (String) -> Unit,
    focused: Boolean,
    onFocus: (Boolean) -> Unit,
    onSubmit: () -> Unit
) {
    val p = LocalPalette.current
    val accent = p.contentAccent ?: p.accent
    val shape = AppCardShape
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(p.insetSurface, shape)
            .border(if (focused) 1.5.dp else 0.5.dp, if (focused) accent else p.hairline, shape)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Search, contentDescription = null, tint = if (focused) accent else p.sub, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text("Search tasks", color = p.faint, fontSize = 15.sp)
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = TextStyle(color = p.text, fontSize = 15.sp),
                cursorBrush = SolidColor(accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { onFocus(it.isFocused) }
            )
        }
        if (query.isNotEmpty()) {
            Box(
                Modifier.size(40.dp).pressable(Role.Button) { onQuery("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Close, contentDescription = "Clear search", tint = p.sub, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * Shown while the bar is focused: recent searches (empty bar) or the matching Ledger tasks.
 */
@Composable
internal fun LedgerSearchPanel(
    query: String,
    hits: List<SearchHit>,
    recents: List<String>,
    onRecent: (String) -> Unit,
    onClearRecents: () -> Unit,
    onOpen: (SearchHit) -> Unit
) {
    val p = LocalPalette.current
    val accent = p.contentAccent ?: p.accent
    val typing = query.isNotBlank()
    Spacer(Modifier.size(4.dp))
    if (!typing) {
        if (recents.isEmpty()) {
            Text(
                "Search the tasks in your Ledger.", color = p.sub, fontSize = 13.sp,
                modifier = Modifier.padding(top = 14.dp, start = 4.dp)
            )
            return
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionLabel("Recent searches") }
            Text(
                "Clear", color = accent, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.pressable(Role.Button) { onClearRecents() }.padding(horizontal = 8.dp, vertical = 12.dp)
            )
        }
        Column(Modifier.fillMaxWidth().cardSurface(AppCardShape)) {
            recents.forEachIndexed { i, r ->
                if (i > 0) Hairline()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).pressable(Role.Button) { onRecent(r) }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, tint = p.faint, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(r, color = p.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        return
    }
    val shown = hits
    Spacer(Modifier.size(8.dp))
    if (shown.isEmpty()) {
        Column(Modifier.fillMaxWidth().cardSurface(AppCardShape).padding(16.dp)) {
            Text("No tasks match", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("Try fewer or different words.", color = p.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        }
        return
    }
    val words = searchTokens(query)
    Column(Modifier.fillMaxWidth().cardSurface(AppCardShape)) {
        shown.take(SEARCH_RESULT_CAP).forEachIndexed { i, hit ->
            if (i > 0) Hairline()
            Row(
                Modifier.fillMaxWidth().pressable(Role.Button) { onOpen(hit) }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        highlighted(hit.title, words, accent), color = p.text, fontSize = 15.sp,
                        fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    Text(hit.subtitle, color = p.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.width(10.dp))
                when (hit.status) {
                    FlowCardKind.WORKING -> StatusPill("WORKING", p.running)
                    FlowCardKind.COOLING -> StatusPill("COOLING", p.orange)
                    FlowCardKind.READY -> StatusPill("READY", p.green)
                    else -> StatusPill("DONE", p.sub)
                }
            }
        }
    }
    if (shown.size > SEARCH_RESULT_CAP) {
        Text(
            "Showing the first $SEARCH_RESULT_CAP of ${shown.size}. Add a word to narrow it.",
            color = p.faint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp)
        )
    }
}

private const val SEARCH_RESULT_CAP = 30

/** [text] with every occurrence of each search word in the accent color. */
private fun highlighted(text: String, words: List<String>, accent: androidx.compose.ui.graphics.Color) = buildAnnotatedString {
    val lower = text.lowercase()
    val marked = BooleanArray(text.length)
    for (w in words) {
        var from = 0
        while (true) {
            val at = lower.indexOf(w, from)
            if (at < 0) break
            for (k in at until minOf(text.length, at + w.length)) marked[k] = true
            from = at + w.length.coerceAtLeast(1)
        }
    }
    var i = 0
    while (i < text.length) {
        var j = i
        while (j < text.length && marked[j] == marked[i]) j++
        if (marked[i]) withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)) { append(text.substring(i, j)) }
        else append(text.substring(i, j))
        i = j
    }
}
