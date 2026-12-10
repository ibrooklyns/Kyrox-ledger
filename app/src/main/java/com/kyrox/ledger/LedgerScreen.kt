package com.kyrox.ledger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The Ledger tab: a quiet, organised record of ongoing work across every account.
 *
 *  - Project Flow: check-in history grouped into task chains across accounts.
 *
 * Read-only: nothing here writes data, schedules an alarm or posts a notification.
 */
@Composable
fun LedgerScreen(
    accounts: List<Account>,
    groups: List<GroupInfo>,
    history: List<HistoryEntry>,
    threads: List<WorkThread>,
    now: Long,
    groupSort: GroupSort = GroupSort.MANUAL,
    onOpenAccount: (Long) -> Unit,
    onOpenActivity: (accountId: Long, firstTs: Long) -> Unit = { id, _ -> onOpenAccount(id) },
    accountFocus: Long? = null,
    openAllVersion: Int = 0,
    onClearAccountFocus: () -> Unit = {},
    topInsetOverride: Dp? = null,
    /** Top-right button (same spot as the + on the other tabs): opens the activity log. */
    headerAction: @Composable () -> Unit = {},
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val topInset = topInsetOverride ?: WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // Search: a bar under the title. Focused, it replaces the pane with the pills, recents and results.
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val prefs = remember(context) { Prefs(context) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var recents by remember { mutableStateOf(prefs.recentSearches) }
    var selectedProjectKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedFlowTaskKey by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(openAllVersion) {
        if (openAllVersion > 0) {
            selectedProjectKey = LEDGER_ALL_KEY
            selectedFlowTaskKey = null
            onClearAccountFocus()
        }
    }
    val hits = remember(searchQuery, accounts, groups, groupSort, history, threads, now / MINUTE_MS) {
        searchTasks(searchQuery, accounts, groups, groupSort, history, threads, now)
    }
    fun saveRecent(q: String) {
        prefs.addRecentSearch(q)
        recents = prefs.recentSearches
    }

    // Project flow state lives here (not inside a child composable) so every task card can be its own lazy item.
    val projects = remember(accounts, groups, groupSort) { ledgerFlowProjects(accounts, groups, groupSort) }
    // "All" is the first pill and the default; it also stands in when the chosen group no longer exists.
    // With no named group there is one section only; the All pill alone is enough.
    val singleSection = projects.size == 1 && projects.first().key == "__all__"
    // Account-detail activity links now open the matching project in Project Flow, not the retired Log pane.
    val accountProjectKey = accountFocus?.let { id -> projects.firstOrNull { project -> project.accounts.any { it.id == id } }?.key }
    val effectiveProjectKey = accountProjectKey ?: selectedProjectKey
    val showAll = singleSection || effectiveProjectKey == null || effectiveProjectKey == LEDGER_ALL_KEY ||
        projects.none { it.key == effectiveProjectKey }
    val selected = if (showAll) null else projects.firstOrNull { it.key == effectiveProjectKey }
    // All = one flat flow across every group (no group headings); a group pill narrows to that group.
    val shown = if (selected != null) listOf(selected) else listOf(LedgerFlowProject("__all__", "All accounts", accounts))
    // Pill-lag fix: building the task chains walks the whole history. Doing it inside composition blocked the
    // main thread on every entry to this tab, which froze the nav pill mid-slide. It now runs off the main thread;
    // null means "first result not ready yet" (one or two frames), and later updates keep the previous list
    // on screen until the new one is ready, so nothing flashes.
    val sections by produceState<List<Pair<LedgerFlowProject, List<LedgerFlowTask>>>?>(null, shown, accounts, history, threads, now) {
        value = withContext(Dispatchers.Default) {
            shown.map { it to buildLedgerFlowTasks(it, accounts, history, threads, now) }
        }
    }
    val clearFocusTap = Modifier.pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
    val listState = rememberLazyListState()
    // Lazy list: only the cards on screen are composed, so opening the tab no longer composes every
    // task card of every group in one frame (the other half of the pill lag).
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            // Tapping outside the bar and the panel closes the search (rows and pills consume their own taps).
            .then(clearFocusTap),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = topInset + 6.dp, bottom = bottomInset + 100.dp)
    ) {
        item(key = "header", contentType = "header") {
            Column(Modifier.fillMaxWidth()) {
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Ledger", color = p.text, fontSize = 28.sp,
                            fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp
                        )
                        Text("Ongoing work across your accounts", color = p.sub, fontSize = 12.sp)
                    }
                    headerAction()
                }
                Spacer(Modifier.height(12.dp))

                LedgerSearchBar(
                    query = searchQuery,
                    onQuery = { searchQuery = it },
                    focused = searchFocused,
                    onFocus = { searchFocused = it },
                    onSubmit = { saveRecent(searchQuery); focusManager.clearFocus() }
                )
                Spacer(Modifier.height(10.dp))
            }
        }

        if (searchFocused) {
            item(key = "search", contentType = "search") {
                Column(Modifier.fillMaxWidth()) {
                    LedgerSearchPanel(
                        query = searchQuery,
                        hits = hits,
                        recents = recents,
                        onRecent = { searchQuery = it },
                        onClearRecents = { haptic(Haptic.TICK); prefs.recentSearches = emptyList(); recents = emptyList() },
                        onOpen = { hit ->
                            haptic(Haptic.SELECT)
                            saveRecent(searchQuery)
                            searchQuery = ""
                            focusManager.clearFocus()
                            selectedProjectKey = hit.projectKey
                            selectedFlowTaskKey = hit.key
                            onClearAccountFocus()
                            focusManager.clearFocus()
                        }
                    )
                }
            }
        } else {
            item(key = "pills", contentType = "pills") {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PillChip("All", showAll) { onClearAccountFocus(); selectedProjectKey = LEDGER_ALL_KEY }
                        if (!singleSection) {
                            projects.forEach { project ->
                                PillChip(project.label, project.key == selected?.key) { onClearAccountFocus(); selectedProjectKey = project.key }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            ledgerProjectFlowItems(
                sections = sections,
                selected = selected,
                singleSection = singleSection || selected == null,
                selectedTaskKey = selectedFlowTaskKey,
                accounts = accounts,
                now = now,
                onOpenActivity = onOpenActivity
            )
        }
    }
}


// ---------------------------------------------------------------------------------------------
// Project flow
// ---------------------------------------------------------------------------------------------

@Composable
private fun LedgerTaskCard(
    task: LedgerFlowTask,
    accounts: List<Account>,
    now: Long,
    onOpenActivity: (accountId: Long, firstTs: Long) -> Unit
) {
    val p = LocalPalette.current
    val lastTaskAccount = task.cards.lastOrNull()?.let { last -> accounts.firstOrNull { it.id == last.accountId } }
    val taskIsDone = lastTaskAccount == null || !accountMatchesLatestFlowTask(lastTaskAccount, task.title, task.untitled) ||
        (!lastTaskAccount.isCooling(now) && !lastTaskAccount.isReady(now) && !lastTaskAccount.isRunning(now))
    Column(Modifier.fillMaxWidth().cardSurface(AppCardShape).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(task.title, color = if (taskIsDone) p.sub else p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text("${task.cards.size} ${if (task.cards.size == 1) "account" else "accounts"}",
                color = p.sub, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(10.dp))
        task.cards.forEachIndexed { index, card ->
            val account = accounts.firstOrNull { it.id == card.accountId }
            val next = task.cards.getOrNull(index + 1)
            val isLast = next == null
            val isLatestTask = isLast && account != null && accountMatchesLatestFlowTask(account, task.title, task.untitled)
            val cooling = isLatestTask && account?.isCooling(now) == true
            val ready = isLatestTask && account?.isReady(now) == true
            val working = isLatestTask && account?.isRunning(now) == true
            val status = when {
                !isLast -> "Hit limit"
                cooling -> "Cooling · ready in ${ledgerFlowWaitLabel(((account!!.resetAt - now).coerceAtLeast(0L) / MINUTE_MS).toInt())}"
                ready -> "Ready"
                working -> "Working"
                else -> "Done"
            }
            val statusColor = when {
                !isLast -> p.red
                working -> p.running
                ready -> p.green
                cooling -> p.orange
                else -> p.sub
            }
            // Timeline: a status dot on a dashed rail, the account beside it, and "<time> later" between accounts.
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
                Column(Modifier.width(16.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.padding(top = 5.dp).size(10.dp).clip(CircleShape).background(statusColor))
                    if (!isLast) {
                        Canvas(Modifier.width(2.dp).weight(1f).padding(vertical = 4.dp)) {
                            drawLine(
                                p.hairline, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height),
                                strokeWidth = 1.5.dp.toPx(),
                                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(
                    Modifier.weight(1f)
                        .then(if (account != null) Modifier.pressable(Role.Button) { onOpenActivity(account.id, card.firstTs) } else Modifier)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Text(account?.let { ledgerName(it) } ?: "Deleted account", color = if (taskIsDone) p.sub else p.text,
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false))
                            if (account != null) {
                                Spacer(Modifier.width(4.dp))
                                Text("· ${account.provider.label}", color = p.faint, fontSize = 11.sp,
                                    fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 92.dp))
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusPill(status.substringBefore(" \u00B7 ").uppercase(), statusColor, blink = cooling)
                    }
                    if (account != null && account.email.isNotBlank()) {
                        Text(account.email, color = p.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("Started ${ledgerFlowDayLabel(card.firstTs, now)} \u00B7 ${ledgerFlowTime(card.firstTs)}" +
                        (if (" \u00B7 " in status) " \u00B7 " + status.substringAfter(" \u00B7 ") else ""),
                        color = if (taskIsDone) p.faint else p.sub, fontSize = 12.sp, maxLines = 1)
                    card.entries.firstOrNull()?.viaTag()?.let { tag ->
                        Text(tag.label, color = p.faint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (next != null) {
                        Text("${ledgerFlowDurationLabel(card.firstTs, next.firstTs)} later", color = p.faint, fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 12.dp))
                    }
                }
            }
        }
    }
}

/**
 * Project flow as lazy items: a group name row (All only) and one item per task card, 12dp apart as before,
 * then the badge legend. Nothing is emitted until [sections] has its first off-thread result.
 */
private fun LazyListScope.ledgerProjectFlowItems(
    sections: List<Pair<LedgerFlowProject, List<LedgerFlowTask>>>?,
    selected: LedgerFlowProject?,
    singleSection: Boolean,
    selectedTaskKey: String?,
    accounts: List<Account>,
    now: Long,
    onOpenActivity: (accountId: Long, firstTs: Long) -> Unit
) {
    if (sections == null) return
    if (sections.all { it.second.isEmpty() }) {
        item(key = "empty", contentType = "empty") {
            val p = LocalPalette.current
            Column(Modifier.fillMaxWidth().cardSurface(AppCardShape).padding(16.dp)) {
                Text(
                    if (selected != null) "No work logged in this project yet. Check in on an account to start."
                    else "No work logged yet. Check in on an account to start.",
                    color = p.sub, fontSize = 13.sp, lineHeight = 18.sp
                )
            }
        }
        return
    }
    var first = true
    fun gap(): Dp = if (first) { first = false; 0.dp } else 12.dp
    sections.forEach { (project, tasks) ->
        if (tasks.isEmpty()) return@forEach
        val ordered = tasks
        // In All, groups sit one under another: a faint small name and a thin line to the right edge.
        if (selected == null && !singleSection) {
            val top = gap()
            item(key = "group:${project.key}", contentType = "group") {
                val p = LocalPalette.current
                Row(Modifier.fillMaxWidth().padding(top = top + 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(project.label, color = p.faint, fontSize = 12.sp, fontWeight = FontWeight.Normal, maxLines = 1)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f).height(1.dp).background(p.hairline))
                }
            }
        }
        ordered.forEach { task ->
            val top = gap()
            item(key = "task:${project.key}:${task.key}", contentType = "task") {
                Box(Modifier.padding(top = top)) { LedgerTaskCard(task, accounts, now, onOpenActivity) }
            }
        }
    }
    item(key = "legend", contentType = "legend") { LedgerLegend() }
}

/** Overall opacity of the badge legend at the bottom of the Ledger tab (same as the Accounts and Projects legends). */
private const val LedgerLegendDim = 0.7f

/**
 * Bottom of the Ledger list: what the status badges on the task cards mean. Same look as the legend at the bottom of
 * the Accounts tab: faint hairline, small title, 11sp rows with a 40dp icon slot, a note line, and the whole block
 * dimmed to 70%.
 */
@Composable
private fun LedgerLegend() {
    val p = LocalPalette.current
    val base = if (p.dark) Color.White else Color.Black
    val titleColor = base.copy(alpha = 0.45f)
    val bodyColor = base.copy(alpha = 0.5f)
    val noteColor = base.copy(alpha = 0.4f)
    @Composable
    fun Row3(icon: @Composable () -> Unit, text: String, slotHeight: Dp = 24.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.width(40.dp).height(slotHeight).wrapContentHeight(Alignment.Top, unbounded = true),
                horizontalAlignment = Alignment.CenterHorizontally
            ) { icon() }
            Spacer(Modifier.width(10.dp))
            Text(text, color = bodyColor, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.weight(1f))
        }
    }
    // A small copy of the status badge on the cards: a tinted pill with its dot and a short line for the label.
    @Composable
    fun Badge(color: Color) {
        Row(
            Modifier.padding(top = 6.dp).width(28.dp).height(12.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)).padding(start = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(5.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(3.dp))
            Box(Modifier.width(10.dp).height(2.dp).clip(CircleShape).background(color.copy(alpha = 0.7f)))
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 20.dp)
            // Slightly dimmed as a whole (icons and text): the legend is a notice, not primary information.
            .alpha(LedgerLegendDim)
            .semantics(mergeDescendants = true) { }
    ) {
        // Faint hairline between the last card and the legend.
        Box(Modifier.fillMaxWidth().height(1.dp).background(base.copy(alpha = 0.1f)))
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Status badges", color = titleColor, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Row3({ Badge(p.running) }, "Working. This account is working on the task now.")
            Row3({ Badge(p.red) }, "Hit limit. This account ran out of room, so the task moved on to the next account.")
            Row3({ Badge(p.orange) }, "Cooling. This account is waiting for its limit to reset. The time left shows on the card.")
            Row3({ Badge(p.green) }, "Ready. The reset has passed and this account can take work again.")
            Row3({ Badge(p.sub) }, "Done. The task ended on this account and it has moved on.")
            Text("Tap an account in a task to see its activity.", color = noteColor, fontSize = 11.sp)
        }
    }
}

/** Nav-bar icon for the Ledger tab: an open list, a dot and a line for each entry. */
@Composable
fun LedgerGlyph(color: Color, size: Dp = 24.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val h = s * 0.14f
        val r = CornerRadius(h / 2f, h / 2f)
        listOf(0.16f, 0.43f, 0.70f).forEach { y ->
            drawRoundRect(color, Offset(s * 0.10f, s * y), Size(h, h), r)
            drawRoundRect(color, Offset(s * 0.34f, s * y), Size(s * 0.56f, h), r)
        }
    }
}
