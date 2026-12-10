package com.kyrox.ledger

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal class TaskLaunchPadRequest(val project: ProjectData, val task: ProjectTask, val onSave: () -> Unit)
internal object TaskLaunchPadHost { var request by mutableStateOf<TaskLaunchPadRequest?>(null) }

@Composable
internal fun TaskLaunchPadSheet(request: TaskLaunchPadRequest, accounts: List<Account>, groups: List<GroupInfo>, vm: MainViewModel, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val prompts by vm.prompts.collectAsState()
    var showPromptPicker by remember { mutableStateOf(false) }
    var showAccountPicker by remember { mutableStateOf(false) }
    var fillCard by remember { mutableStateOf<PromptCard?>(null) }
    var copied by remember { mutableStateOf(false) }
    var promptId by remember(request.task.id) { mutableStateOf(request.task.promptId) }
    var status by remember(request.task.id) { mutableIntStateOf(request.task.status) }
    LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(1600); copied = false } }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); tick = System.currentTimeMillis() } }
    val task = request.task
    val linked = prompts.firstOrNull { it.id == promptId }
    val account = accounts.firstOrNull { it.id == task.accountId }
    val eligibleAccounts = remember(request.project, accounts, groups) {
        val ids = request.project.accountIds.toMutableSet()
        request.project.groupNames.forEach { name -> accounts.filter { it.group == name }.forEach { ids.add(it.id) } }
        accounts.filter { it.id in ids }
    }
    fun save() { request.onSave() }
    fun copy(card: PromptCard, text: String) {
        if (copyPrompt(ctx, text)) { vm.recordPromptCopy(card.id); copied = true } else copied = false
    }
    GlassFloatingCard(onDismiss = onDismiss) { close ->
        Column(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Close", color = p.sub, modifier = Modifier.clickable { close() }.padding(vertical = 12.dp))
                Spacer(Modifier.weight(1f))
                Text("TASK", color = p.faint, fontSize = 11.sp, letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(" ", modifier = Modifier.width(36.dp))
            }
            Text(task.title.ifBlank { "Untitled task" }, color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("To do", "In progress", "Done").forEachIndexed { index, label ->
                    val selected = status == index
                    Box(Modifier.clip(AppPillShape).background(if (selected) p.accent.copy(alpha = .16f) else p.insetSurface).hairlineBorder(AppPillShape).clickable { status = index; task.status = index; save() }.padding(horizontal = 11.dp, vertical = 7.dp)) {
                        Text(label, color = if (selected) p.accent else p.sub, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
                TaskSectionLabel("PROMPT")
                Column(Modifier.fillMaxWidth().cardSurface(FormCardShape).padding(14.dp)) {
                    when {
                        promptId == null -> Text("No prompt linked", color = p.sub, fontSize = 13.sp)
                        linked == null -> Text("Prompt removed", color = p.sub, fontSize = 13.sp)
                        else -> {
                            Text(linked.label().ifBlank { "Untitled prompt" }, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(linked.body, color = p.sub, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TaskSmallAction("Copy", Icons.Outlined.ContentCopy) { if (promptVariables(linked.body).isEmpty()) copy(linked, linked.body) else fillCard = linked }
                                TaskSmallAction("Change", Icons.Outlined.Link) { showPromptPicker = true }
                                TaskSmallAction("Unlink") { promptId = null; task.promptId = null; save() }
                            }
                        }
                    }
                    if (promptId == null || linked == null) {
                        Text(if (promptId == null) "Link a prompt" else "Link another", color = p.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp).clickable { showPromptPicker = true })
                    }
                    if (copied) Text("Copied", color = p.green, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
                TaskSectionLabel("ACCOUNT")
                Column(Modifier.fillMaxWidth().cardSurface(FormCardShape).padding(14.dp)) {
                    if (account == null) {
                        Text("No account selected", color = p.sub, fontSize = 13.sp)
                        Text(if (eligibleAccounts.isEmpty()) "Add an account to this project" else "Choose account", color = if (eligibleAccounts.isEmpty()) p.faint else p.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp).then(if (eligibleAccounts.isNotEmpty()) Modifier.clickable { showAccountPicker = true } else Modifier))
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(account.photo, 38.dp, account.email.ifBlank { account.name })
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(account.name, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Row(verticalAlignment = Alignment.CenterVertically) { ProviderBadge(account.provider, 16.dp); Text("  ${account.provider.label}", color = p.sub, fontSize = 11.sp) }
                            }
                            Text("Change", color = p.accent, fontSize = 12.sp, modifier = Modifier.clickable { showAccountPicker = true })
                        }
                        val running = account.isRunning(tick)
                        val timer = when { !account.active -> "Idle"; account.openRun -> "Running · no timer"; account.resetAt > tick && !account.limited -> "Running · ends at ${fmtTime(account.resetAt)}"; else -> "Idle" }
                        Text(timer, color = if (running) p.green else p.sub, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                        if (running) Text("This account is already running. Check in will restart its window.", color = p.sub, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            val blocked = task.title.isBlank() || account == null || !account.active
            PinnedAction("Check in", onClick = {
                val a = account ?: return@PinnedAction
                vm.checkIn(a.id, task.title)
                status = 1
                task.status = 1
                save()
                ProviderLink.open(ctx, a.provider, a.email)
                close()
            }, enabled = !blocked, hint = when { task.title.isBlank() -> "Add a task title before checking in"; account == null && eligibleAccounts.isEmpty() -> "Add an account to this project"; account == null -> "Choose an account first"; !account.active -> "This account is not in use"; else -> null }, hintIsError = task.title.isBlank())
        }
    }
    if (showPromptPicker) TaskPromptPicker(prompts.filter { !it.archived }, promptId, onDismiss = { showPromptPicker = false }) { promptId = it; task.promptId = it; save(); showPromptPicker = false }
    if (showAccountPicker) TaskAccountPicker(eligibleAccounts, task.accountId, onDismiss = { showAccountPicker = false }) { task.accountId = it; save(); showAccountPicker = false }
    fillCard?.let { card -> PromptFillSheet(card, onDismiss = { fillCard = null }) { text -> copy(card, text); fillCard = null } }
}

@Composable private fun TaskSectionLabel(text: String) { Text(text, color = LocalPalette.current.faint, fontSize = 11.sp, letterSpacing = .6.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 7.dp)) }
@Composable private fun TaskSmallAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.clip(AppPillShape).background(p.insetSurface).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = p.sub, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(5.dp)) }
        Text(label, color = p.sub, fontSize = 12.sp)
    }
}

@Composable private fun TaskPromptPicker(prompts: List<PromptCard>, current: Long?, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val p = LocalPalette.current
    var query by remember { mutableStateOf("") }
    GlassDialogShell(onDismissRequest = onDismiss, width = 360.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Choose prompt", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            IosField(query, { query = it }, "Search prompts", Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp))
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(prompts.filter { it.label().contains(query, true) || it.body.contains(query, true) || it.tags.any { tag -> tag.contains(query, true) } }) { card ->
                    Column(Modifier.fillMaxWidth().clickable { onPick(card.id) }.padding(vertical = 9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) { Text(card.label().ifBlank { "Untitled prompt" }, color = p.text, fontSize = 14.sp, modifier = Modifier.weight(1f)); if (card.id == current) Icon(Icons.Outlined.Check, null, tint = p.accent, modifier = Modifier.size(17.dp)) }
                        Text(card.body, color = p.sub, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (card.tags.isNotEmpty()) Text(card.tags.joinToString(" · "), color = p.faint, fontSize = 10.sp)
                    }
                    CardDivider()
                }
            }
        }
    }
}

@Composable private fun TaskAccountPicker(accounts: List<Account>, current: Long?, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val p = LocalPalette.current
    var query by remember { mutableStateOf("") }
    GlassDialogShell(onDismissRequest = onDismiss, width = 360.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Choose account", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            IosField(query, { query = it }, "Search accounts", Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp))
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(accounts.filter { it.name.contains(query, true) || it.email.contains(query, true) }) { a ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(a.id) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(a.photo, 30.dp, a.email.ifBlank { a.name }); Column(Modifier.weight(1f).padding(start = 9.dp)) { Text(a.name, color = p.text, fontSize = 14.sp); Text(a.provider.label, color = p.sub, fontSize = 11.sp) }
                        if (a.id == current) Icon(Icons.Outlined.Check, null, tint = p.accent)
                    }
                    CardDivider()
                }
            }
        }
    }
}
