package com.kyrox.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Opened by tapping an account row on a Ledger task: what that account did on the task (status, when it started,
 * its check-ins, who passed it on) and the chain the task has travelled. The account profile is one tap further.
 */
@Composable
fun ActivitySheet(
    accountId: Long,
    firstTs: Long,
    accounts: List<Account>,
    groups: List<GroupInfo>,
    groupSort: GroupSort,
    history: List<HistoryEntry>,
    threads: List<WorkThread>,
    now: Long,
    push: (Sheet) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val activity = remember(accounts, groups, groupSort, history, threads, accountId, firstTs, now / MINUTE_MS) {
        findLedgerActivity(accounts, groups, groupSort, history, threads, accountId, firstTs, now)
    }
    // The run vanished (history cleared or edited while open): nothing to show, so close.
    if (activity == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val task = activity.task
    val card = activity.card
    val account = accounts.firstOrNull { it.id == accountId }
    val state = ledgerFlowCardState(task, activity.index, account, now)
    val (statusLabel, statusColor) = when (state.kind) {
        FlowCardKind.HIT_LIMIT -> "HIT LIMIT" to p.red
        FlowCardKind.COOLING -> "COOLING" to p.orange
        FlowCardKind.READY -> "READY" to p.green
        FlowCardKind.WORKING -> "WORKING" to p.running
        FlowCardKind.DONE -> "DONE" to p.sub
    }
    val passedFrom = card.entries.firstOrNull()?.fromAccountId?.let { id -> accounts.firstOrNull { it.id == id } }
        ?: activity.previous?.let { prev -> accounts.firstOrNull { it.id == prev.accountId } }
    val passedTo = activity.next?.let { next -> accounts.firstOrNull { it.id == next.accountId } }

    GlassSheet(onDismiss = onDismiss) { close ->
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
        ) {
            Text(
                task.title, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                maxLines = 3, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(statusLabel, statusColor, blink = state.kind == FlowCardKind.COOLING)
                if (state.kind == FlowCardKind.COOLING) {
                    Spacer(Modifier.width(8.dp))
                    Text("ready in ${ledgerFlowWaitLabel(state.coolingMinutes)}", color = p.sub, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(16.dp))

            // Account
            Column(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        account?.let { ledgerName(it) } ?: "Deleted account", color = p.text, fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (account != null) {
                        Spacer(Modifier.width(6.dp))
                        Text("· ${account.provider.label}", color = p.faint, fontSize = 11.sp,
                            fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (account != null && account.email.isNotBlank() && account.email != ledgerName(account)) {
                    Text(account.email, color = p.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(12.dp))
            ActivityFact("Started", "${ledgerFlowDayLabel(card.firstTs, now)} \u00B7 ${ledgerFlowTime(card.firstTs)}")
            when {
                state.kind == FlowCardKind.WORKING ->
                    ActivityFact("Working for", ledgerFlowDurationLabel(card.firstTs, now))
                activity.next != null ->
                    ActivityFact("Ran for", ledgerFlowDurationLabel(card.firstTs, activity.next!!.firstTs))
            }
            passedFrom?.let { ActivityFact("Passed on by", ledgerName(it)) }
            passedTo?.let { ActivityFact("Passed on to", ledgerName(it)) }

            // Check-ins in this run
            Spacer(Modifier.height(14.dp))
            Text(
                if (card.entries.size == 1) "1 check-in" else "${card.entries.size} check-ins",
                color = p.sub, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Column(
                Modifier.fillMaxWidth().clip(AppCardShape).background(p.level1).padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                card.entries.forEachIndexed { i, e ->
                    val note = splitTask(e.task).second
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${ledgerFlowDayLabel(e.ts, now)} \u00B7 ${ledgerFlowTime(e.ts)}",
                                color = p.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)
                            )
                            e.viaTag()?.let { Text(it.label, color = p.faint, fontSize = 11.sp, maxLines = 1) }
                        }
                        if (note.isNotBlank()) {
                            Text(note, color = p.sub, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (i < card.entries.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(p.hairline))
                }
            }

            // The chain, only when the task moved between accounts
            if (task.cards.size > 1) {
                Spacer(Modifier.height(16.dp))
                Text("Handoff chain", color = p.sub, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                task.cards.forEachIndexed { i, c ->
                    val a = accounts.firstOrNull { it.id == c.accountId }
                    val here = i == activity.index
                    if (i > 0) {
                        Text(
                            "${ledgerFlowDurationLabel(task.cards[i - 1].firstTs, c.firstTs)} later",
                            color = p.faint, fontSize = 11.sp, modifier = Modifier.padding(start = 18.dp, top = 2.dp, bottom = 2.dp)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (here) p.accent else p.faint))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            a?.let { ledgerName(it) } ?: "Deleted account",
                            color = if (here) p.text else p.sub, fontSize = 14.sp,
                            fontWeight = if (here) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                        Text(ledgerFlowTime(c.firstTs), color = p.faint, fontSize = 12.sp)
                    }
                }
            }

            if (account != null) {
                Spacer(Modifier.height(20.dp))
                TintButton("Open account profile", { push(Sheet.Detail(account.id)) }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ActivityFact(label: String, value: String) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = p.sub, fontSize = 13.sp, modifier = Modifier.width(110.dp))
        Text(value, color = p.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
