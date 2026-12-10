package com.kyrox.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Popup opened by tapping the linked rings: the accounts a handed-off task has travelled through, in order, with real
 * names. A blue dot = running the task now; grey = parked, cooling, not in use, or moved on to other work.
 */
@Composable
fun HandoffPathDialog(accountId: Long, accounts: List<Account>, history: List<HistoryEntry>, now: Long, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val paths = remember(history, accounts) { HandoffPaths(history, accounts) }
    val members = paths.path(accountId).mapNotNull { id -> accounts.firstOrNull { it.id == id } }
    val runningHolders = members.count { paths.holds(it.id) && it.isRunning(now) }
    GlassDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(if (runningHolders >= 2) "Collab" else "Task path", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text(
                    if (runningHolders >= 2) "$runningHolders accounts are running this task" else "Where this task has been",
                    color = p.sub, fontSize = 13.sp
                )
            }
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                if (members.isEmpty()) {
                    Text("No path recorded for this task.", color = p.sub, fontSize = 14.sp)
                }
                members.forEachIndexed { i, a ->
                    val holds = paths.holds(a.id)
                    val blue = holds && a.isRunning(now)
                    val status = when {
                        !a.active -> "Not in use"
                        a.isRunning(now) -> "Running"
                        a.isCooling(now) -> "Cooling"
                        else -> "Ready"
                    } + if (holds) "" else " \u00B7 moved on"
                    if (i > 0) Text("\u2193", color = p.faint, fontSize = 12.sp, modifier = Modifier.padding(start = 3.dp, top = 2.dp, bottom = 2.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(if (blue) p.running else p.sub.copy(alpha = 0.5f)))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            a.name, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(status, color = if (blue) p.running else p.sub, fontSize = 12.sp, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = p.text, fontWeight = FontWeight.SemiBold) } }
    )
}
