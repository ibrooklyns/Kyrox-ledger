package com.kyrox.ledger

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

sealed interface Sheet {
    data class Detail(val id: Long) : Sheet
    data class Editor(val id: Long?) : Sheet
    data class CheckIn(val id: Long) : Sheet
    data class Time(val id: Long) : Sheet
    data class Handoff(val id: Long, val preferredTargetId: Long? = null) : Sheet
    /** The path a handed-off task has travelled, opened by tapping the linked rings on a task pill. */
    data class HandoffPath(val id: Long) : Sheet
    /** One account's run on a Ledger task, opened by tapping its row. [firstTs] picks the run within the account's history. */
    data class Activity(val accountId: Long, val firstTs: Long) : Sheet
    data object Paste : Sheet
    /** Prompt Board editor: [id] null = a new prompt, starting from [prefill] (the clipboard text). */
    data class PromptEditor(val id: Long?, val prefill: String = "") : Sheet
    data class SaveCheckpoint(val text: String) : Sheet
    data object Filter : Sheet
    data object Sort : Sheet
    /** [name] null = create a new group, otherwise edit that group. */
    data class Group(val name: String?) : Sheet
    data object SortGroups : Sheet
    /** The window rating question flow for an account's latest check-in. */
    data class Rate(val id: Long) : Sheet
    /** An account's power and its recent rated windows. */
    data class RatingHistory(val id: Long) : Sheet
    /** Upgrade / license sheet. */
    data object Pro : Sheet
}

// ---------------------------------------------------------------------------------------------
// Small shared pieces
// ---------------------------------------------------------------------------------------------

@Composable
fun Hairline(inset: androidx.compose.ui.unit.Dp = 14.dp) {
    val p = LocalPalette.current
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = inset)
            .height(HairlineWidth)
            .background(p.hairline)
    )
}

@Composable
fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    inset: androidx.compose.ui.unit.Dp = 14.dp
) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            // One control for screen readers: the title and hint label the switch, and the whole
            // row is the touch target (the switch itself is not a second, unlabelled control).
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onValueChange = onChange
            )
            .padding(horizontal = inset, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                color = if (enabled) p.text else p.faint
            )
            if (subtitle != null) {
                Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp, color = p.faint)
            }
        }
        Spacer(Modifier.width(12.dp))
        IosSwitch(checked, null, enabled)
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = { Text(message, color = p.sub, fontSize = 14.sp) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = p.red, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.sub) }
        }
    )
}

/**
 * Asked before a check-in replaces a timer that is already running (a manual timer, or an earlier
 * window). Shows the old end time and the new one so the person sees exactly what changes.
 */
@Composable
fun RestartWindowDialog(
    a: Account,
    now: Long,
    cycleMinutes: Int,
    startMs: Long = System.currentTimeMillis(),
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    // cycleMinutes <= 0: this service has no timed window, so checking in clears the timer instead.
    val newEnd = if (cycleMinutes > 0) windowEnd(startMs, cycleMinutes) else null
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restart window?", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = {
            Text(
                "${a.name} is already ${if (a.limited) "cooling" else "running"}. It resets at ${fmtTime(a.resetAt)} " +
                    "(${fmtRemaining(a.resetAt - now)} left).\n\n" +
                    if (newEnd != null) "Restarting replaces that with a new window ending at ${fmtTime(newEnd)}."
                    else "${a.provider.label} has no timed window, so checking in clears this timer.",
                color = p.sub, fontSize = 14.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Restart", color = p.orange, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.sub) }
        }
    )
}

/** Account name, plus the task title when there is one: how a timer is named in the timer dialog. */
internal fun timerLabel(a: Account): String =
    if (a.displayTitle.isBlank()) a.name else "${a.name} · ${a.displayTitle}"

/**
 * Shown when a running timer is tapped: says exactly which timer it is (account, task, end time and
 * time left) so a misread card can't clear the wrong one, then offers Edit, Clear or Cancel. Same slim
 * stacked card as the Hide prompt packs dialog: Edit filled on top, Clear in red below, a plain Cancel.
 * Cancel (or tapping outside) closes it and changes nothing.
 */
@Composable
fun TimerDialog(
    label: String,
    resetAt: Long,
    now: Long,
    onEdit: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val buzz = rememberHaptic()
    val shape = RoundedCornerShape(24.dp)
    val fill = p.text
    val ink = if (p.dark) Color(0xFF191919) else Color.White

    GlassDialogShell(onDismissRequest = onDismiss, width = 300.dp) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 12.dp)) {
            Text(
                "Are you sure?", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "You're about to change the timer for", color = p.sub, fontSize = 13.sp, lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Text(
                label, color = p.text, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "It's set to end at ${fmtTime(resetAt)}, in ${fmtRemaining(resetAt - now)}.",
                color = p.sub, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(12.dp))
            val editSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .pressShrink(editSource)
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(shape)
                    .background(fill)
                    .clickable(interactionSource = editSource, indication = null, role = Role.Button) {
                        buzz(Haptic.SELECT)
                        onEdit()
                    }
                    .semantics { contentDescription = "Edit" },
                contentAlignment = Alignment.Center
            ) {
                Text("Edit", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(6.dp))
            val clearSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .pressShrink(clearSource)
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(shape)
                    .clickable(interactionSource = clearSource, indication = null, role = Role.Button) {
                        buzz(Haptic.CONFIRM)
                        onClear()
                    }
                    .semantics { contentDescription = "Clear" },
                contentAlignment = Alignment.Center
            ) {
                Text("Clear", color = p.red, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(
                "Cancel", color = p.sub, fontSize = 14.sp, textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .fillMaxWidth()
                    .height(36.dp)
                    .pressable(Role.Button, onDismiss)
                    .wrapContentHeight(Alignment.CenterVertically)
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Account detail
// ---------------------------------------------------------------------------------------------


/** Blank or invalid/negative input = no budget. Accepts "20", "20.5" and "20,5". */
private fun parseBudget(raw: String): Double? =
    raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0.0 && it.isFinite() }

/**
 * One collapsible card of the account page: a tappable header (title, one-line summary, chevron) and, when open,
 * the content under a hairline. [padContent] = false lets rows such as switches use their own padding.
 */
@Composable
private fun DetailSection(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    padContent: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val context = LocalContext.current
    val noMotion = remember { systemMotionReduced(context) } || PowerSave.on
    val rotation by animateFloatAsState(
        if (expanded) 180f else 0f, if (noMotion) pTween(0) else pTween(180), label = "chevron"
    )
    Column(
        Modifier
            .fillMaxWidth()
            .cardSurface(RoundedCornerShape(24.dp))
            .then(if (noMotion) Modifier else Modifier.animateContentSize())
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .pressable(Role.Button) { haptic(Haptic.SELECT); onToggle() }
                .semantics { contentDescription = "$title, $summary, " + if (expanded) "expanded" else "collapsed" }
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(12.dp))
            Text(
                summary, color = p.sub, fontSize = 13.sp, textAlign = TextAlign.End,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Canvas(Modifier.size(16.dp).graphicsLayer { rotationZ = rotation }) {
                val s = size.minDimension
                val path = Path().apply {
                    moveTo(s * 0.22f, s * 0.38f)
                    lineTo(s * 0.5f, s * 0.64f)
                    lineTo(s * 0.78f, s * 0.38f)
                }
                drawPath(path, p.sub, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        if (expanded) {
            Hairline()
            if (padContent) Column(Modifier.padding(14.dp), content = content) else Column(content = content)
        }
    }
}

/**
 * The account's own page: a compact header, one status-and-actions card, then collapsible sections
 * (working on, plan and billing, settings, activity) so the page stays short.
 */
@Composable
fun DetailSheet(
    id: Long,
    accounts: List<Account>,
    history: List<HistoryEntry>,
    now: Long,
    vm: MainViewModel,
    push: (Sheet) -> Unit,
    onDismiss: () -> Unit
) {
    GlassFloatingCard(onDismiss = onDismiss) { close ->
        val a = accounts.firstOrNull { it.id == id }
        if (a == null) {
            LaunchedEffect(Unit) { close() }
            return@GlassFloatingCard
        }
        val p = LocalPalette.current
        val haptic = rememberHaptic()
        val clipboard = LocalClipboardManager.current
        val entries = remember(history, id) { history.filter { it.accountId == id && it.isCheckIn } }
        var confirmDelete by remember { mutableStateOf(false) }
        var confirmClear by remember { mutableStateOf(false) }
        val ready = a.isReady(now)
        val week = entries.count { it.ts >= now - 7 * DAY_MS }
        val pickPhoto = rememberLauncherForActivityResult(
            ActivityResultContracts.GetContent()
        ) { uri: Uri? -> if (uri != null) vm.setPhoto(a.id, uri) }
        var showAvatarPicker by remember { mutableStateOf(false) }
        if (showAvatarPicker) {
            AvatarPickerDialog(
                onAnimal = { showAvatarPicker = false; vm.setAnimal(a.id, ANIMAL_PREFIX + it) },
                onOrb = { showAvatarPicker = false; vm.setAnimal(a.id, ORB_PREFIX + it) },
                onGallery = { showAvatarPicker = false; pickPhoto.launch("image/*") },
                onDismiss = { showAvatarPicker = false }
            )
        }
        val shape = RoundedCornerShape(24.dp)

        var showSettings by remember { mutableStateOf(false) }
        var planOpen by remember { mutableStateOf(false) }
        var editWork by rememberSaveable(id) { mutableStateOf(false) }
        val perDay = remember(entries, now) {
            List(7) { i ->
                val end = now - (6 - i) * DAY_MS
                entries.count { it.ts > end - DAY_MS && it.ts <= end }
            }
        }
        val recent = remember(entries) { entries.sortedByDescending { it.ts }.take(5) }

        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            // Compact header: picture, name, e-mail, edit
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .pressable(Role.Button) { showAvatarPicker = true }
                        .semantics { contentDescription = "Change picture" }
                ) {
                    Avatar(a.photo, 60.dp, a.email.ifBlank { a.name })
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(p.insetSurface)
                            .hairlineBorder(CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, tint = p.sub, modifier = Modifier.size(12.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        a.name, color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        a.email, color = p.sub, fontSize = 13.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .pressable(Role.Button) {
                                clipboard.setText(AnnotatedString(a.email))
                                vm.showToast("Email copied")
                            }
                            .semantics { contentDescription = "Copy e-mail ${a.email}" }
                    )
                }
                // History, account settings and Edit share one overflow button so the name keeps the width.
                var moreOpen by remember { mutableStateOf(false) }
                Box {
                    RoundIconButton({ moreOpen = true }, description = "More") {
                        MoreGlyph(packAccent(p), 16.dp)
                    }
                    if (moreOpen) {
                        PopupMenuCard(onDismiss = { moreOpen = false }, offsetY = 40.dp) {
                            PopupMenuItem("History") {
                                moreOpen = false
                                vm.openLedgerLogFor(a.id)
                                close()
                            }
                            PopupMenuItem("Account settings") { moreOpen = false; showSettings = true }
                            PopupMenuItem("Edit account") { moreOpen = false; push(Sheet.Editor(a.id)) }
                        }
                    }
                }
            }

            // Service, model and group on one scrollable line
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val providerContext = LocalContext.current
                val providerAvailable = ProviderLink.available(a.provider)
                Box(
                    Modifier.then(if (providerAvailable) Modifier
                        .heightIn(min = 32.dp)
                        .pressable(Role.Button) { ProviderLink.open(providerContext, a.provider, a.email) }
                        .semantics { contentDescription = "Open ${a.provider.label} for ${ledgerName(a)}" } else Modifier),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(p.insetSurface)
                            .hairlineBorder(RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProviderBadge(a.provider, 16.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(a.provider.label, color = p.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                if (a.model.isNotBlank()) PillTag(a.model, p.sub)
                if (a.group.isNotBlank()) PillTag(a.group, p.sub)
                // Power chip: the account's rating lives here (Rate window / History open from it).
                val ratings by vm.ratings.collectAsState()
                val isPro by vm.isPro.collectAsState()
                val power = remember(ratings, a.id, isPro) { if (isPro) powerByAccount(ratings)[a.id] else null }
                var powerOpen by remember { mutableStateOf(false) }
                Box {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(p.accent.copy(alpha = 0.14f))
                            .pressable(Role.Button) { if (isPro) powerOpen = true else push(Sheet.Pro) }
                            .semantics {
                                contentDescription = when {
                                    !isPro -> "Power rating, Pro feature"
                                    power != null -> "Power ${fmtPower(power.value)} of 5. Rating options"
                                    else -> "Rating options"
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isPro) Text("\u2605", color = p.accent, fontSize = 12.sp) else LockGlyph(p.accent, 11.dp)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            when {
                                !isPro -> "Power"
                                power != null -> "Power ${fmtPower(power.value)}"
                                else -> "Rate"
                            },
                            color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1
                        )
                    }
                    if (powerOpen && isPro) {
                        PowerPopover(
                            a, power,
                            onRate = { push(Sheet.Rate(a.id)) },
                            onHistory = { push(Sheet.RatingHistory(a.id)) },
                            onDismiss = { powerOpen = false }
                        )
                    }
                }
            }

            Column(Modifier.padding(horizontal = 16.dp)) {
                // Status and the week at a glance
                Row(
                    Modifier
                        .fillMaxWidth()
                        .cardSurface(shape)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        when {
                            !a.active -> Text("Not in use", color = p.sub, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            ready -> Text("Ready", color = p.green, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            else -> Text(
                                "Resets ${fmtTime(a.resetAt)} · ${fmtRemaining(a.resetAt - now)}",
                                color = p.orange, fontSize = 17.sp, fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            buildString {
                                append(if (entries.size == 1) "1 check-in" else "${entries.size} check-ins")
                                if (a.lastCheckIn > 0) append(" · last used ${fmtAgo(a.lastCheckIn, now)}")
                            },
                            color = p.sub, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        val top = (perDay.maxOrNull() ?: 0).coerceAtLeast(1)
                        Row(
                            Modifier.height(30.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            perDay.forEach { c ->
                                Box(
                                    Modifier
                                        .width(7.dp)
                                        .height(if (c == 0) 7.dp else (10 + 20 * c / top).dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(if (c > 0 && c == top) p.green else p.faint.copy(alpha = 0.5f))
                                )
                            }
                        }
                        Text("$week this week", color = p.sub, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }

                Spacer(Modifier.height(10.dp))
                // Working on: the pencil opens the editable task and note
                Column(
                    Modifier
                        .fillMaxWidth()
                        .cardSurface(shape)
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Working on", color = p.sub, fontSize = 12.sp)
                            Text(
                                a.displayTitle.ifBlank { "Nothing set" },
                                color = if (a.displayTitle.isBlank()) p.sub else p.text,
                                fontSize = 16.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        Box(
                            Modifier
                                .size(40.dp)
                                .pressable(Role.Button) { editWork = !editWork }
                                .semantics { contentDescription = if (editWork) "Done editing" else "Edit task and note" },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (editWork) Icons.Default.Check else Icons.Default.Edit,
                                contentDescription = null, tint = p.sub, modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (editWork) {
                        Spacer(Modifier.height(10.dp))
                        TaskFields(
                            savedTitle = a.displayTitle,
                            savedDetails = a.displayDetails,
                            onSave = { vm.setLastTask(a.id, it) },
                            modifier = Modifier.fillMaxWidth(),
                            onDone = { editWork = false },
                            onFinish = { task -> vm.finishTaskEdit(a.id, task) }
                        )
                        Text(
                            "Note", color = p.sub, fontSize = 12.sp,
                            modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)
                        )
                        AutosaveField(
                            saved = a.note,
                            onSave = { vm.setNote(a.id, it) },
                            placeholder = "Limits, reminders, anything worth remembering",
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2
                        )
                    } else {
                        Text(
                            a.note.ifBlank { "Add a note" },
                            color = if (a.note.isBlank()) p.faint else p.sub,
                            fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .pressable(Role.Button) { editWork = true }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                // Recent activity
                Column(
                    Modifier
                        .fillMaxWidth()
                        .cardSurface(shape)
                ) {
                    val shown = recent.take(3)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Recent activity", color = p.sub, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        if (shown.isNotEmpty()) {
                            Text(
                                if (entries.size > shown.size) "See all ${entries.size}" else "Open in Ledger",
                                color = p.contentAccent ?: p.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.pressable(Role.Button) { vm.openLedgerLogFor(a.id) }
                            )
                        }
                    }
                    Hairline()
                    if (shown.isEmpty()) {
                        Text(
                            "Nothing yet. Check in when you start using this account and it shows up here.",
                            color = p.sub, fontSize = 13.sp, modifier = Modifier.padding(14.dp)
                        )
                    } else {
                        shown.forEachIndexed { i, e ->
                            if (i > 0) Hairline()
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (e.task.isBlank()) "Checked in" else e.task,
                                    color = p.text, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(fmtAgo(e.ts, now), color = p.sub, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }

        // Floating settings card, opened from the gear
        if (showSettings) {
            GlassDialogShell(onDismissRequest = { showSettings = false }, width = 320.dp) {
                Column(Modifier.padding(horizontal = 18.dp).padding(top = 18.dp, bottom = 8.dp)) {
                    Text("${a.name} settings", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Hairline(0.dp)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable(Role.Button) { planOpen = !planOpen }
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Plan and billing", color = p.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Text(
                            if (a.plan == Plan.FREE) "Free" else "Paid",
                            color = p.sub, fontSize = 13.sp
                        )
                        Text(if (planOpen) "  \u2303" else "  \u203A", color = p.sub, fontSize = 15.sp)
                    }
                    if (planOpen) {
                        Segmented(
                            items = Plan.entries,
                            selected = a.plan,
                            onSelect = { haptic(Haptic.SELECT); vm.setPlan(a.id, it) },
                            modifier = Modifier.fillMaxWidth()
                        ) { plan, sel ->
                            Text(
                                if (plan == Plan.FREE) "Free" else "Paid",
                                color = if (sel) p.onSel else p.sub,
                                fontSize = 13.sp,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                        if (a.plan == Plan.PAID) {
                            Spacer(Modifier.height(12.dp))
                            Text("Budget", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(8.dp))
                            AutosaveField(
                                saved = a.budget?.let { fmtBudget(it) } ?: "",
                                onSave = { vm.setBudget(a.id, parseBudget(it)) },
                                placeholder = "e.g. 20",
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 1,
                                singleLine = true,
                                keyboardType = KeyboardType.Decimal
                            )
                            Spacer(Modifier.height(12.dp))
                            Text("Billing day (1 to 31)", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(8.dp))
                            AutosaveField(
                                saved = a.billingDay?.toString() ?: "",
                                onSave = { raw ->
                                    val value = raw.trim().toIntOrNull()
                                    if (raw.isBlank()) vm.setBillingDay(a.id, null)
                                    else if (value != null && value in 1..31) vm.setBillingDay(a.id, value)
                                    else vm.showToast("Billing day must be 1 to 31")
                                },
                                placeholder = "Blank = no renewal reminder",
                                modifier = Modifier.fillMaxWidth(), minLines = 1, singleLine = true,
                                keyboardType = KeyboardType.Number
                            )
                            a.billingDay?.let { day ->
                                Text(
                                    renewalDisplay(day, java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate()),
                                    color = p.sub, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                    Hairline(0.dp)
                    SwitchRow("In use", null, a.active, { haptic(Haptic.SELECT); vm.setActive(a.id, it) }, inset = 0.dp)
                    Hairline(0.dp)
                    SwitchRow("Alerts", null, a.notifyOn, { haptic(Haptic.SELECT); vm.setNotify(a.id, it) }, enabled = a.active, inset = 0.dp)
                    Hairline(0.dp)
                    SwitchRow("Quiet alerts", null, a.quietAlerts, { haptic(Haptic.SELECT); vm.setQuietAlerts(a.id, it) }, inset = 0.dp)
                    Hairline(0.dp)
                    Text(
                        "Clear history", color = p.red, fontSize = 15.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressable(Role.Button) { showSettings = false; confirmClear = true }
                            .padding(vertical = 14.dp)
                    )
                    Hairline(0.dp)
                    Text(
                        "Delete account", color = p.red, fontSize = 15.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressable(Role.Button) { showSettings = false; confirmDelete = true }
                            .padding(vertical = 14.dp)
                    )
                }
            }
        }

        if (confirmDelete) {
            ConfirmDialog(
                title = "Delete ${a.name}?",
                message = "The account and its history will be removed from this phone.",
                confirmLabel = "Delete",
                onConfirm = {
                    confirmDelete = false
                    vm.deleteAccount(a.id)
                    close()
                },
                onDismiss = { confirmDelete = false }
            )
        }
        if (confirmClear) {
            ConfirmDialog(
                title = "Clear everything for ${a.name}?",
                message = "Its check-ins, saved task and Up next stats will be erased. The account stays.",
                confirmLabel = "Clear",
                onConfirm = {
                    confirmClear = false
                    vm.clearHistory(a.id)
                },
                onDismiss = { confirmClear = false }
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Add / edit
// ---------------------------------------------------------------------------------------------

// ---------------------------------------------------------------------------------------------
// Check-in
// ---------------------------------------------------------------------------------------------

@Composable
fun CheckInSheet(
    id: Long,
    accounts: List<Account>,
    history: List<HistoryEntry>,
    cycleMinutes: Int,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    GlassSheet(onDismiss = onDismiss) { close ->
        val a = accounts.firstOrNull { it.id == id }
        if (a == null) {
            LaunchedEffect(Unit) { close() }
            return@GlassSheet
        }
        val p = LocalPalette.current
        var taskTitle by remember { mutableStateOf(a.displayTitle) }
        var taskDetails by remember { mutableStateOf(a.displayDetails) }
        val suggestions = remember(history, id) {
            history.filter { it.accountId == id && it.task.isNotBlank() }
                .map { it.task }.distinct().take(4)
        }
        val now = System.currentTimeMillis()
        val accountWindowMinutes = checkInMinutes(a, cycleMinutes)
        val zone = remember { java.time.ZoneId.systemDefault() }
        var backdateChoice by remember { mutableStateOf("Now") }
        var otherHour by remember { mutableStateOf(java.time.Instant.ofEpochMilli(now).atZone(zone).hour) }
        var otherMinute by remember { mutableStateOf(java.time.Instant.ofEpochMilli(now).atZone(zone).minute) }
        val startedAt = when (backdateChoice) {
            "5 min ago" -> startFromOffset(now, 5)
            "15 min ago" -> startFromOffset(now, 15)
            "30 min ago" -> startFromOffset(now, 30)
            "1 h ago" -> startFromOffset(now, 60)
            "Other" -> startFromClock(now, otherHour, otherMinute, zone)
            else -> now
        }
        val nextReset = if (accountWindowMinutes > 0) startedAt?.let { windowEnd(it, accountWindowMinutes) } else null
        val restart = remember { a.active && a.resetAt > now }
        var confirmRestart by remember { mutableStateOf(false) }
        if (confirmRestart) {
            RestartWindowDialog(
                a = a, now = now, cycleMinutes = accountWindowMinutes, startMs = startedAt ?: now,
                onConfirm = {
                    confirmRestart = false
                    vm.checkIn(a.id, composeTask(taskTitle, taskDetails), startedAt ?: now, via = HistoryVia.SHEET)
                    close()
                },
                onDismiss = { confirmRestart = false }
            )
        }

        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(a.photo, 40.dp, a.email.ifBlank { a.name })
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(if (restart) "Restart window" else "Check in", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(a.name, color = p.sub, fontSize = 12.sp)
                }
            }
            SectionLabel("What are you working on?")
            IosField(
                taskTitle, { taskTitle = it }, "Task title (optional)",
                Modifier.fillMaxWidth(), maxLength = TASK_TITLE_MAX
            )
            Spacer(Modifier.height(8.dp))
            IosField(
                taskDetails, { taskDetails = it }, "Details (optional) · saved to this account's history",
                Modifier.fillMaxWidth(), singleLine = false, minLines = 3
            )
            if (suggestions.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    suggestions.forEach { suggestion ->
                        val (t, d) = splitTask(suggestion)
                        PillChip(t.take(26), false) { taskTitle = t; taskDetails = d }
                    }
                }
            }
            SectionLabel("When did you start?")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("Now", "5 min ago", "15 min ago").forEach { choice ->
                    PillChip(choice, backdateChoice == choice) { backdateChoice = choice }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("30 min ago", "1 h ago", "Other").forEach { choice ->
                    PillChip(choice, backdateChoice == choice) { backdateChoice = choice }
                }
            }
            if (backdateChoice == "Other") {
                Text("Started at", color = p.sub, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                SectionLabel("Hour")
                (0..23).chunked(6).forEach { rowHours ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        rowHours.forEach { h ->
                            TimeCell(String.format("%02d", h), otherHour == h, Modifier.weight(1f)) { otherHour = h }
                        }
                    }
                }
                SectionLabel("Minute")
                (0..59).chunked(6).forEach { rowMinutes ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        rowMinutes.forEach { m ->
                            TimeCell(String.format("%02d", m), otherMinute == m, Modifier.weight(1f)) { otherMinute = m }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                when {
                    startedAt == null -> "Choose a time within the last 12 hours"
                    nextReset == null -> "${a.provider.label} has no timed window, so no reset is scheduled"
                    nextReset <= now -> "Window already ended, account will show as ready"
                    else -> "Next reset ${fmtTime(nextReset)} (in ${fmtRemaining(nextReset - now)})"
                },
                color = p.faint, fontSize = 12.sp
            )
            Spacer(Modifier.height(14.dp))
            FilledButton(
                if (restart) "Restart window" else "Check in",
                {
                    val start = startedAt ?: return@FilledButton
                    if (restart) confirmRestart = true
                    else { vm.checkIn(a.id, composeTask(taskTitle, taskDetails), start, via = HistoryVia.SHEET); close() }
                },
                Modifier.fillMaxWidth(), color = if (restart) p.orange else p.green,
                enabled = startedAt != null
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Reset time picker (two looping wheels)
// ---------------------------------------------------------------------------------------------

@Composable
private fun TimeCell(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(AppPillShape)
            // Selected digit: white block in dark themes, dark block in light themes.
            .background(
                if (!selected) p.insetSurface
                else if (p.dark) Color.White
                else Color(0xFF0B0B0F)
            )
            .pressable(Role.Button, onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (!selected) p.sub
            else if (p.dark) Color(0xFF0B0B0F)
            else Color.White
        )
    }
}

@Composable
fun TimeSheet(
    id: Long,
    accounts: List<Account>,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    // Floating glass card, matching the quiet hours time picker.
    GlassDialogShell(onDismissRequest = onDismiss, width = 260.dp) {
        val a = accounts.firstOrNull { it.id == id }
        if (a == null) {
            LaunchedEffect(Unit) { onDismiss() }
            return@GlassDialogShell
        }
        val p = LocalPalette.current
        // Opens on the exact current reset time (no rounding); otherwise the next whole minute.
        val start = remember {
            val n = System.currentTimeMillis()
            if (a.resetAt > n) a.resetAt else n - Math.floorMod(n, 60_000L) + 60_000L
        }
        var hour by remember { mutableStateOf(hourOf(start)) }
        var minute by remember { mutableStateOf(minuteOf(start)) }
        // "now" moves on at every whole-minute boundary so the live line stays right while the sheet is open.
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) {
            while (true) {
                val n = System.currentTimeMillis()
                now = n
                delay(60_000L - Math.floorMod(n, 60_000L))
            }
        }
        val zone = remember { java.time.ZoneId.systemDefault() }
        val wt = wheelTarget(hour, minute, now, zone)
        val liveMain = "Resets in ${fmtInHm(wt.minutesAway)}"
        val liveSub = (if (wt.isTomorrow) "Tomorrow" else "Today") + " at " + fmt2(hour, minute)
        // Screen readers hear the line only after the wheels have been still for ~500 ms.
        var spoken by remember { mutableStateOf("$liveMain. $liveSub") }
        LaunchedEffect(liveMain, liveSub) {
            delay(500)
            spoken = "$liveMain. $liveSub"
        }

        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text("Reset time", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(a.name, color = p.sub, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            run {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clearAndSetSemantics {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = spoken
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        liveMain, color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        liveSub, color = p.sub, fontSize = 13.sp,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(10.dp))
                WheelTimePicker(hour, minute, { h, m -> hour = h; minute = m })
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TintButton("Cancel", onDismiss, Modifier.weight(1f))
                    FilledButton("Save", { vm.setResetTime(a.id, hour, minute); onDismiss() }, Modifier.weight(1f))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Paste import
// ---------------------------------------------------------------------------------------------

@Composable
fun PasteSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    GlassSheet(onDismiss = onDismiss) { close ->
        val p = LocalPalette.current
        var text by remember { mutableStateOf("") }
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Text("Paste a list", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "One account per line: nickname, email, then optionally the AI service " +
                    "(Claude, ChatGPT, Gemini…) and a group. Cells copied from Excel or Google Sheets work too.",
                color = p.faint, fontSize = 12.sp
            )
            Spacer(Modifier.height(12.dp))
            IosField(
                text, { text = it }, "Brooklyn R, name@gmail.com, Claude",
                Modifier.fillMaxWidth(), singleLine = false, minLines = 6,
                capitalization = KeyboardCapitalization.None
            )
            Spacer(Modifier.height(16.dp))
            FilledButton(
                "Import", { vm.importText(text); close() },
                Modifier.fillMaxWidth(), enabled = text.contains("@")
            )
        }
    }
}

@Composable
fun SaveCheckpointSheet(text: String, vm: MainViewModel, onDismiss: () -> Unit) {
    GlassSheet(onDismiss = onDismiss) { close ->
        val p = LocalPalette.current
        val threads by vm.threads.collectAsState()
        val active = remember(threads) { threads.filter { it.status == ThreadStatus.ACTIVE || it.status == ThreadStatus.WAITING }.sortedByDescending { it.updatedAt } }
        val safeText = remember(text) { text.takeLast(CHECKPOINT_MAX) }
        var selectedId by remember(active) { mutableStateOf(active.firstOrNull()?.id) }
        var makeNew by remember { mutableStateOf(active.isEmpty()) }
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 20.dp)
        ) {
            Text("Save checkpoint", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (text.length > CHECKPOINT_MAX) {
                Text("Text was shortened to the last $CHECKPOINT_MAX characters.", color = p.orange, fontSize = 12.sp)
            }
            Text("Choose a plan", color = p.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            active.forEach { thread ->
                val selected = !makeNew && selectedId == thread.id
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (selected) p.cardHigh else p.card)
                        .pressable(Role.Button) { selectedId = thread.id; makeNew = false }
                        .padding(12.dp)
                ) { Text(thread.title, color = p.text, fontSize = 14.sp) }
            }
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (makeNew) p.cardHigh else p.card)
                    .pressable(Role.Button) { makeNew = true }
                    .padding(12.dp)
            ) { Text("New plan from this text", color = p.text, fontSize = 14.sp) }
            Text("Preview", color = p.sub, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
            Text(safeText.take(700), color = p.text, fontSize = 12.sp, maxLines = 8, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            FilledButton("Save checkpoint", {
                vm.saveSharedCheckpoint(if (makeNew) null else selectedId, safeText)
                close()
            }, Modifier.fillMaxWidth(), enabled = makeNew || selectedId != null)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Filter (status + AI service + group combine) and Sort (one list of orders, plus Edit order)
// ---------------------------------------------------------------------------------------------

@Composable
fun FilterSheet(
    accounts: List<Account>,
    filter: ListFilter,
    sort: SortMode,
    now: Long,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    GlassFloatingCard(onDismiss = onDismiss) { close ->
        val p = LocalPalette.current
        // A provider that is filtered on always stays listed, so the filter can never be hidden.
        val providers = remember(accounts, filter.provider) {
            (accounts.map { it.provider } + listOfNotNull(filter.provider)).distinct()
        }
        val count = applyFilter(accounts, filter, sort, now).size

        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Filter", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "$count of ${accounts.size} accounts shown", color = p.faint, fontSize = 12.sp
                    )
                }
                Box(
                    Modifier
                        .heightIn(min = 44.dp)
                        .pressable(Role.Button) { vm.setFilter(ListFilter()) }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Reset", color = p.sub, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }

            // Tiles with counts. Each count is what you get by tapping that tile with the other
            // filter left as it is, so the numbers always match the "Show N accounts" button.
            val byProvider = filter.provider?.let { pr -> accounts.filter { it.provider == pr } } ?: accounts
            SectionLabel("Show")
            TileGrid(
                listOf(
                    StatusFilter.ALL to "All",
                    StatusFilter.READY to "Ready",
                    StatusFilter.RUNNING to "Running",
                    StatusFilter.COOLING to "Cooling",
                    StatusFilter.NOT_IN_USE to "Not in use"
                ).map { (st, label) -> @Composable {
                    val n = byProvider.count { it.matchesStatus(st, now) }
                    val (dot, unit) = when (st) {
                        StatusFilter.READY -> p.green to "fresh"
                        StatusFilter.RUNNING -> p.accent to "in window"
                        StatusFilter.COOLING -> p.orange to "limit hit"
                        StatusFilter.NOT_IN_USE -> p.faint to "idle"
                        StatusFilter.ALL -> null to if (n == 1) "account" else "accounts"
                    }
                    FilterTile(
                        title = label,
                        subtitle = "$n $unit",
                        selected = filter.status == st,
                        dot = dot
                    ) { vm.setFilter(filter.copy(status = st)) }
                } }
            )

            if (providers.size > 1 || filter.provider != null) {
                val byStatus = accounts.filter { it.matchesStatus(filter.status, now) }
                SectionLabel("AI service")
                TileGrid(
                    providers.map { pr -> @Composable {
                        val n = byStatus.count { it.provider == pr }
                        val picked = filter.provider == pr
                        FilterTile(
                            title = pr.label,
                            subtitle = if (n == 1) "1 account" else "$n accounts",
                            selected = picked,
                            icon = { ProviderBadge(pr, 32.dp) }
                        ) {
                            // Tapping the picked service again clears it (there is no separate "All" tile).
                            vm.setFilter(filter.copy(provider = if (picked) null else pr))
                        }
                    } }
                )
            }

            Spacer(Modifier.height(18.dp))
            FilledButton(
                when (count) {
                    0 -> "No matches"
                    1 -> "Show 1 account"
                    else -> "Show $count accounts"
                },
                close, Modifier.fillMaxWidth()
            )
        }
    }
}

/** Two-column grid for [FilterTile]s; an odd last tile leaves its right half empty. */
@Composable
private fun TileGrid(tiles: List<@Composable () -> Unit>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t -> Box(Modifier.weight(1f)) { t() } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * One filter choice as a rounded tile: title, a count line (with an optional status dot) and an
 * optional icon above the title. The picked tile gets a stronger fill and a brighter, thicker frame.
 */
@Composable
private fun FilterTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    dot: Color? = null,
    icon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    run {
        val p = LocalPalette.current
        val haptic = rememberHaptic()
        val shape = RoundedCornerShape(24.dp)
        val selectedBg = if (p.dark) Color(0x1FFFFFFF) else Color(0x0F000000)
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = if (icon != null) 112.dp else 72.dp)
                .clip(shape)
                .background(if (selected) selectedBg else p.insetSurface)
                .then(
                    if (selected) Modifier.border(1.5.dp, p.hairlineActive, shape)
                    else Modifier.hairlineBorder(shape)
                )
                .pressable(Role.RadioButton) { haptic(Haptic.SELECT); onClick() }
                .semantics {
                    this.selected = selected
                    contentDescription = "$title, $subtitle"
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                icon()
                Spacer(Modifier.height(10.dp))
            }
            Text(
                title, color = p.text, fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (dot != null) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
                    Spacer(Modifier.width(7.dp))
                }
                Text(subtitle, color = p.sub, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SortOptionRow(label: String, hint: String?, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.insetSurface)
            .hairlineBorder(shape, active = selected)
            .heightIn(min = 52.dp)
            .pressable(Role.RadioButton) { haptic(Haptic.SELECT); onClick() }
            .semantics { this.selected = selected }
            .padding(start = 14.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                label, color = p.text, fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
            if (hint != null) Text(hint, color = p.sub, fontSize = 12.sp)
        }
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = p.text, modifier = Modifier.size(18.dp))
        }
    }
}

enum class SortGlyph { DEFAULT, MANUAL, SOONEST, LATEST, NAME, EDIT }

/** Two-column sort tile: line icon on top, label and one-line hint below. Selected tiles take the accent. */
@Composable
private fun SortTile(
    glyph: SortGlyph,
    label: String,
    hint: String,
    selected: Boolean,
    role: Role,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val shape = RoundedCornerShape(24.dp)
    val iconTint = if (selected) p.accent else p.text
    Column(
        modifier
            .heightIn(min = 92.dp)
            .clip(shape)
            .background(if (selected) p.accent.copy(alpha = 0.12f) else p.insetSurface)
            .hairlineBorder(shape, active = selected)
            .pressable(role) { haptic(Haptic.SELECT); onClick() }
            .semantics { if (role == Role.RadioButton) this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Canvas(Modifier.size(24.dp)) {
            val u = size.width / 24f
            val st = Stroke(width = 1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(iconTint, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), strokeWidth = 1.8f * u, cap = StrokeCap.Round)
            when (glyph) {
                SortGlyph.DEFAULT -> { line(4f, 7f, 20f, 7f); line(4f, 12f, 20f, 12f); line(4f, 17f, 20f, 17f) }
                SortGlyph.MANUAL -> for (x in listOf(9f, 15f)) for (y in listOf(5f, 12f, 19f))
                    drawCircle(iconTint, radius = 1.7f * u, center = Offset(x * u, y * u))
                SortGlyph.SOONEST -> {
                    drawCircle(iconTint, radius = 8.5f * u, center = Offset(12f * u, 12f * u), style = st)
                    line(12f, 7.5f, 12f, 12f); line(12f, 12f, 15f, 14f)
                }
                SortGlyph.LATEST -> {
                    line(7f, 4f, 17f, 4f); line(7f, 20f, 17f, 20f)
                    val path = Path().apply {
                        moveTo(8f * u, 4f * u); cubicTo(8f * u, 9f * u, 16f * u, 9f * u, 16f * u, 12f * u)
                        cubicTo(16f * u, 15f * u, 8f * u, 15f * u, 8f * u, 20f * u)
                    }
                    drawPath(path, iconTint, style = st)
                }
                SortGlyph.NAME -> {
                    line(4f, 18f, 8f, 7f); line(8f, 7f, 12f, 18f); line(5.5f, 14f, 10.5f, 14f)
                    line(15f, 8f, 20f, 8f); line(20f, 8f, 15f, 16f); line(15f, 16f, 20f, 16f)
                }
                SortGlyph.EDIT -> {
                    val path = Path().apply {
                        moveTo(4f * u, 20f * u); lineTo(8f * u, 19f * u); lineTo(19f * u, 8f * u)
                        lineTo(16f * u, 5f * u); lineTo(5f * u, 16f * u); close()
                    }
                    drawPath(path, iconTint, style = st)
                }
            }
        }
        Column {
            Text(label, color = if (selected) p.accent else p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(hint, color = p.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Sort sheet: the single place for ordering. Accounts get one single-choice list; "Edit order" switches
 * to My order first (so the list you drag is the list you see) and starts drag-to-reorder. Group order
 * opens the existing group order sheet and is shown only when there is more than one group.
 */
@Composable
fun SortSheet(
    groups: List<GroupInfo>,
    sort: SortMode,
    groupSort: GroupSort,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    GlassFloatingCard(onDismiss = onDismiss) { close ->
        val p = LocalPalette.current
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Text("Sort accounts", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            val tiles: List<Triple<SortGlyph, String, String>> = SortMode.entries.map { mode ->
                Triple(
                    when (mode) {
                        SortMode.DEFAULT -> SortGlyph.DEFAULT
                        SortMode.MANUAL -> SortGlyph.MANUAL
                        SortMode.SOONEST -> SortGlyph.SOONEST
                        SortMode.LATEST -> SortGlyph.LATEST
                        SortMode.NAME -> SortGlyph.NAME
                    },
                    mode.label,
                    when (mode) {
                        SortMode.DEFAULT -> "Most active first"
                        SortMode.MANUAL -> "Arranged by hand"
                        SortMode.SOONEST -> "Ready now first"
                        SortMode.LATEST -> "Longest wait first"
                        SortMode.NAME -> "Alphabetical"
                    }
                )
            }
            val modes = SortMode.entries
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (i in 0 until 6 step 2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (j in i until i + 2) {
                            if (j < tiles.size) {
                                val (glyph, label, hint) = tiles[j]
                                SortTile(glyph, label, hint, sort == modes[j], Role.RadioButton, Modifier.weight(1f)) {
                                    vm.setSort(modes[j])
                                }
                            } else {
                                SortTile(SortGlyph.EDIT, "Edit order", "Rearrange", false, Role.Button, Modifier.weight(1f)) {
                                    vm.setSort(SortMode.MANUAL); vm.setReorder(true); close()
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            FilledButton("Done", close, Modifier.fillMaxWidth())
        }
    }
}

/** One group of the Move to list: accounts that can take the task, then accounts that are in a shared task. */
private class HandoffSection(
    val name: String,
    val targets: List<IndexedValue<Account>>,
    val shared: List<Account>
)

@Composable
fun HandoffSheet(
    fromId: Long,
    accounts: List<Account>,
    now: Long,
    cycleMinutes: Int,
    pickEvents: List<PickEvent>,
    vm: MainViewModel,
    onDismiss: () -> Unit,
    preferredTargetId: Long? = null,
    threads: List<WorkThread> = emptyList(),
    history: List<HistoryEntry> = emptyList(),
    groups: List<GroupInfo> = emptyList(),
    groupSort: GroupSort = GroupSort.MANUAL
) {
    GlassFloatingCard(onDismiss = onDismiss) { close ->
        val p = LocalPalette.current
        val from = accounts.firstOrNull { it.id == fromId }
        val paths = remember(history, accounts) { HandoffPaths(history, accounts) }
        // A running account keeps running when it passes its task: both then work on it (collab).
        val share = from?.isRunning(now) == true
        val relatedThread = remember(threads, from?.displayTitle) {
            threads.firstOrNull { from?.displayTitle?.equals(it.title, ignoreCase = true) == true }
        }
        // An account that is still RUNNING a shared task cannot receive another, and a Not in use account never
        // receives one. A Ready account may: its window is over, so the linked rings it still shows are only history.
        val others = accounts.filter { it.id != fromId && it.active && !(paths.holds(it.id) && it.isRunning(now)) }
        // Available = Ready or Running. Cooling accounts hit their limit, so they are left out.
        // Ready accounts come first, most idle first (the same ranking as Up next); Running accounts follow,
        // the one that frees up soonest first.
        val ranked = remember(others, now, pickEvents, cycleMinutes, ProviderWindows.current, relatedThread?.needs) {
            val readyRanked = rankNext(others, now, pickEvents, { windowFor(it, cycleMinutes) }, relatedThread?.needs)
            val runningRanked = others.filter { it.isRunning(now) }
                .sortedWith(compareBy<Account>({ if (it.openRun) Long.MAX_VALUE else it.resetAt }, { it.position }))
            readyRanked + runningRanked
        }
        // Accounts that are in a shared task are listed too, but cannot receive another task: they get View and
        // Disconnect instead. Running ones and ones that hit their limit; a Ready account is a normal target.
        val sharedAll = remember(accounts, paths, now, fromId) {
            accounts.filter { it.id != fromId && it.active && !it.isReady(now) && paths.holds(it.id) }
                .sortedWith(compareBy<Account>({ if (it.isRunning(now)) 0 else 1 }, { it.position }))
        }
        // Sections: the source's own group on top, then every other group in the order of the Accounts tab.
        val fromKey = from?.group?.trim()?.lowercase().orEmpty()
        val groupOrder = remember(accounts, groups, groupSort) {
            sectionsOf(accounts, groups, groupSort).map { it.name.trim().lowercase() }
        }
        val sections = remember(ranked, sharedAll, fromKey, groupOrder) {
            val byGroup = ranked.groupBy { it.group.trim().lowercase() }
            val sharedBy = sharedAll.groupBy { it.group.trim().lowercase() }
            val present = byGroup.keys + sharedBy.keys
            val keys = ArrayList<String>()
            if (fromKey in present) keys += fromKey
            groupOrder.forEach { k -> if (k in present && k !in keys) keys += k }
            present.forEach { k -> if (k !in keys) keys += k }
            // The # badge is the place in the list as shown.
            var n = 0
            keys.map { k ->
                val name = (byGroup[k]?.firstOrNull() ?: sharedBy.getValue(k).first()).group.trim()
                HandoffSection(name, byGroup[k].orEmpty().map { acc -> IndexedValue(n++, acc) }, sharedBy[k].orEmpty())
            }
        }
        val suggested = sections.firstOrNull { it.targets.isNotEmpty() }?.targets?.firstOrNull()?.value?.id
        var selectedId by remember(fromId, suggested, preferredTargetId) { mutableStateOf(preferredTargetId ?: suggested) }
        val limitedUntil = from?.let { defaultLimitedUntil(it, now, windowFor(it, cycleMinutes)) } ?: 0L
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text(if (share) "Share task" else "Move task", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            if (share) {
                Text("Stays running", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("Both accounts will work on this task together (Collab).", color = p.faint, fontSize = 12.sp)
            } else {
                Text("Limited until", color = p.sub, fontSize = 12.sp)
                Text(if (limitedUntil > 0L) fmtTime(limitedUntil) else "No running timer", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("The current limit is kept. Changing it here isn't available.", color = p.faint, fontSize = 12.sp)
            }
            Spacer(Modifier.height(18.dp))
            Text("Move to", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (ranked.isEmpty()) Text("No other account is available to receive it.", color = p.sub, fontSize = 14.sp, modifier = Modifier.padding(vertical = 14.dp))
            val showGroupNames = sections.size > 1 || sections.firstOrNull()?.name?.isNotBlank() == true
            sections.forEachIndexed { sectionIndex, section ->
              if (showGroupNames) {
                // Same header as the Ledger's groups: a faint small name and a thin line to the right edge.
                val groupName = section.name.ifBlank { "No group" }
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, top = if (sectionIndex == 0) 14.dp else 16.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(groupName, color = p.faint, fontSize = 12.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(10.dp))
                    // Fainter than the standard hairline: the sheet is lighter than the page, so the usual 7% white shows more here.
                    Box(Modifier.weight(1f).height(HairlineWidth).background(if (p.dark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.07f)))
                }
              }
              section.targets.forEach { (index, account) ->
                val isSelected = selectedId == account.id
                val rankText = "#${index + 1}"
                val planText = if (account.plan == Plan.PAID) "Paid" else "Free"
                val running = account.isRunning(now)
                // Time: how long a Ready account has been idle, or when a Running one frees up.
                val timeText = when {
                    running && account.openRun -> "Running  \u00B7  no timer"
                    running -> "Running  \u00B7  frees in ${fmtRemaining(account.resetAt - now)}"
                    account.lastCheckIn <= 0L -> "Ready  \u00B7  never used"
                    else -> "Ready  \u00B7  idle ${idleText(now - account.lastCheckIn)}"
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        .pressable(Role.RadioButton) { selectedId = account.id }
                        .semantics {
                            role = Role.RadioButton; selected = isSelected
                            contentDescription = "${account.name}, ${account.email}, ${account.provider.label}, $planText plan, $timeText, rank ${index + 1}"
                        }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = isSelected, onClick = { selectedId = account.id })
                    Avatar(account.photo, 36.dp, account.email.ifBlank { account.name })
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(account.name, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(account.email, color = p.sub, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProviderLogo(account.provider, 13.dp)
                            Spacer(Modifier.width(5.dp))
                            Text("${account.provider.label}  \u00B7  $planText", color = p.faint, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(timeText, color = if (running) p.running else p.green, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        rankText, color = if (index == 0) p.accent else p.sub, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background((if (index == 0) p.accent else p.sub).copy(alpha = 0.16f))
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
              }
              section.shared.forEach { account ->
                val running = account.isRunning(now)
                val stateText = if (running) "In a shared task  \u00B7  running" else "In a shared task  \u00B7  cooling"
                val planText = if (account.plan == Plan.PAID) "Paid" else "Free"
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Same indent as the selectable rows, with no radio button: it cannot receive the task.
                        Spacer(Modifier.width(48.dp))
                        Avatar(account.photo, 36.dp, account.email.ifBlank { account.name })
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(account.name, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(account.email, color = p.sub, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ProviderLogo(account.provider, 13.dp)
                                Spacer(Modifier.width(5.dp))
                                Text("${account.provider.label}  \u00B7  $planText", color = p.faint, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(stateText, color = if (running) p.running else p.orange, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    var askDisconnect by remember(account.id) { mutableStateOf(false) }
                    if (askDisconnect) {
                        DisconnectTaskDialog(
                            name = account.name,
                            onConfirm = { askDisconnect = false; vm.detachFromTask(account.id) },
                            onDismiss = { askDisconnect = false }
                        )
                    }
                    Row(Modifier.padding(start = 96.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf<Pair<String, () -> Unit>>("View task" to { vm.openLedgerFor(account.id) }, "Disconnect" to { askDisconnect = true }).forEach { (label, action) ->
                            Text(
                                label, color = p.text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                                modifier = Modifier.clip(RoundedCornerShape(50))
                                    .background(p.sub.copy(alpha = 0.16f))
                                    .pressable(Role.Button) { action() }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
              }
            }
        }
        PinnedAction(
            text = if (share) "Share" else "Move",
            onClick = { val target = selectedId; if (target != null && from != null) vm.handoff(fromId, target, limitedUntil); close() },
            enabled = from != null && ranked.isNotEmpty() && selectedId != null && ranked.any { it.id == selectedId },
            hint = if (ranked.isEmpty()) "No other account is available" else null
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Create / edit group
//
// Built from the same form kit as the account editor: Cancel / title header, a name + description
// card, an accounts card with one row per account, and "Create group" / "Save" pinned at the bottom
// (saying why while it is disabled). Group names are unique among groups only; a group may share
// its name with an account nickname.
// ---------------------------------------------------------------------------------------------

/** Search and "Select all" appear once the list is longer than this. */
private const val GROUP_LIST_SEARCH_FROM = 6

@Composable
private fun GroupAccountRow(
    a: Account,
    now: Long,
    selected: Boolean,
    movesFrom: String?,
    showProvider: Boolean,
    onToggle: () -> Unit
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .pressable(Role.Checkbox) { haptic(Haptic.SELECT); onToggle() }
            .semantics { toggleableState = if (selected) ToggleableState.On else ToggleableState.Off }
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // New group only: the AI provider's logo as a small round badge on a base ring, bottom-right of the picture.
        Box(Modifier.size(36.dp)) {
            Avatar(a.photo, 36.dp, a.email.ifBlank { a.name })
            if (showProvider) Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 4.dp, y = 4.dp)
                    .size(19.dp)
                    .clip(CircleShape)
                    .background(p.level1),
                contentAlignment = Alignment.Center
            ) {
                ProviderLogo(a.provider, 15.dp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                a.name, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                a.email, color = p.sub, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            // Only when picking this account would take it out of a different group.
            if (movesFrom != null) {
                Text(
                    "Moves from $movesFrom", color = if (p.dark) p.orange else Color(0xFF9A5700), fontSize = 11.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        // Same states as the status filter: Ready / Running / Cooling / Not in use.
        StatusPill(
            when {
                !a.active -> StatusFilter.NOT_IN_USE
                a.isCooling(now) -> StatusFilter.COOLING
                a.isRunning(now) -> StatusFilter.RUNNING
                else -> StatusFilter.READY
            }
        )
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) p.accent else Color.Transparent)
                .border(HairlineWidth, if (selected) p.accent else p.hairlineActive, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    Icons.Default.Check, contentDescription = null,
                    tint = p.onAccent, modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
fun GroupSheet(
    existing: String?,
    accounts: List<Account>,
    groups: List<GroupInfo>,
    now: Long,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    GlassFloatingCard(onDismiss = onDismiss) { close ->
        val p = LocalPalette.current
        val haptic = rememberHaptic()
        val current = existing?.let { e -> groups.firstOrNull { it.name.equals(e, true) } }
        var name by remember { mutableStateOf(current?.name ?: existing ?: "") }
        var description by remember { mutableStateOf(current?.description ?: "") }
        var query by remember { mutableStateOf("") }
        var selected by remember {
            mutableStateOf(
                if (existing == null) setOf<Long>()
                else accounts.filter { it.group.equals(existing, true) }.map { it.id }.toSet()
            )
        }
        var confirmDelete by remember { mutableStateOf(false) }

        // Case, outer spaces and repeated inner spaces are ignored, so "Work", "work " and "WORK" clash.
        // Only other GROUP names count; account nicknames are a separate list and may match.
        val taken = remember(name, groups, accounts, existing) {
            val key = nameKey(name)
            val sameAsOwn = existing != null && key == nameKey(existing)
            key.isNotEmpty() && !sameAsOwn && (groups.any { nameKey(it.name) == key } ||
                accounts.any { nameKey(it.group) == key })
        }
        // A name longer than the limit is only accepted if it is the group's existing name (older data).
        val tooLong = cleanName(name).length > GROUP_NAME_MAX &&
            (existing == null || cleanName(name) != cleanName(existing))
        val valid = name.isNotBlank() && !taken && !tooLong

        val hint: String? = when {
            name.isBlank() -> "Enter a group name to continue"
            taken -> "A group with this name already exists"
            tooLong -> "Use $GROUP_NAME_MAX characters or fewer"
            else -> null
        }
        val hintIsError = taken || tooLong

        val showSearch = accounts.size > GROUP_LIST_SEARCH_FROM
        val needle = query.trim()
        val shown = remember(accounts, needle) {
            if (needle.isEmpty()) accounts
            else accounts.filter {
                it.name.contains(needle, ignoreCase = true) || it.email.contains(needle, ignoreCase = true)
            }
        }
        val allShownPicked = shown.isNotEmpty() && shown.all { it.id in selected }

        // ---- header -------------------------------------------------------------------------
        SheetHeader(if (existing == null) "New group" else "Edit group", onCancel = close)

        // ---- form ---------------------------------------------------------------------------
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 12.dp)
        ) {
            Column(Modifier.fillMaxWidth().cardSurface(FormCardShape)) {
                RowField(
                    "Name", name, { name = it }, "e.g. Research, Coding",
                    capitalization = KeyboardCapitalization.Words,
                    maxLength = GROUP_NAME_MAX
                )
                CardDivider()
                NoteRow(description, { description = it }, "Description (optional)")
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                SectionLabel("Accounts", Modifier.weight(1f))
                if (showSearch && shown.isNotEmpty()) {
                    Text(
                        if (allShownPicked) "Clear" else "Select all",
                        color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .pressable(Role.Button) {
                                haptic(Haptic.SELECT)
                                val ids = shown.map { it.id }
                                selected = if (allShownPicked) selected - ids.toSet() else selected + ids
                            }
                            .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 5.dp)
                    )
                }
            }
            Column(Modifier.fillMaxWidth().cardSurface(FormCardShape)) {
                if (accounts.isEmpty()) {
                    Text(
                        "There are no accounts to add yet.", color = p.sub, fontSize = 14.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    if (showSearch) {
                        RowField(
                            "Search", query, { query = it }, "Name or email",
                            capitalization = KeyboardCapitalization.None,
                            last = true
                        )
                        CardDivider()
                    }
                    if (shown.isEmpty()) {
                        Text(
                            "No accounts match.", color = p.sub, fontSize = 14.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    shown.forEachIndexed { i, a ->
                        if (i > 0) CardDivider()
                        val other = a.group.isNotBlank() && !a.group.equals(existing, true)
                        GroupAccountRow(
                            a = a,
                            now = now,
                            selected = a.id in selected,
                            movesFrom = if (other) a.group else null,
                            // Same email can exist under several providers: the badge says which one is being added.
                            showProvider = existing == null
                        ) {
                            selected = if (a.id in selected) selected - a.id else selected + a.id
                        }
                    }
                }
            }
            if (accounts.isNotEmpty()) {
                Text(
                    "An account can be in one group, so adding one here moves it out of its current group.",
                    color = p.faint, fontSize = 12.sp, lineHeight = 16.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                )
            }

            if (existing != null) {
                Spacer(Modifier.height(20.dp))
                TintButton("Delete group", { confirmDelete = true }, Modifier.fillMaxWidth(), color = p.red)
            }
        }

        // ---- pinned action ------------------------------------------------------------------
        PinnedAction(
            text = when {
                existing != null -> "Save"
                selected.isEmpty() -> "Create group"
                else -> "Create group · ${selected.size} ${if (selected.size == 1) "account" else "accounts"}"
            },
            onClick = {
                if (existing == null) vm.createGroup(name, description, selected)
                else vm.updateGroup(existing, name, description, selected)
                close()
            },
            enabled = valid,
            hint = hint,
            hintIsError = hintIsError
        )

        if (confirmDelete && existing != null) {
            val count = accounts.count { it.group.equals(existing, true) }
            ConfirmDialog(
                title = "Delete group?",
                message = if (count == 0) "\"$existing\" will be removed."
                else "\"$existing\" will be removed. Its $count ${if (count == 1) "account is" else "accounts are"} " +
                    "kept and become ungrouped.",
                confirmLabel = "Delete",
                onConfirm = {
                    haptic(Haptic.CONFIRM)
                    confirmDelete = false
                    vm.deleteGroup(existing)
                    close()
                },
                onDismiss = { confirmDelete = false }
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Group order: My order / Name A–Z / Most accounts, plus the manual arrows
// ---------------------------------------------------------------------------------------------

@Composable
fun SortGroupsSheet(
    groups: List<GroupInfo>,
    accounts: List<Account>,
    sort: GroupSort,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    GlassSheet(onDismiss = onDismiss) { _ ->
        val p = LocalPalette.current
        val haptic = rememberHaptic()
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Text("Group order", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Segmented(
                items = GroupSort.entries,
                selected = sort,
                onSelect = { haptic(Haptic.SELECT); vm.setGroupSort(it) },
                modifier = Modifier.fillMaxWidth()
            ) { item, sel ->
                Text(
                    item.label, fontSize = 13.sp,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (sel) p.onSel else p.sub
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                when (sort) {
                    GroupSort.MANUAL -> "Groups follow the order below. Use the arrows to move a group."
                    GroupSort.NAME -> "Groups are listed A to Z. My order is kept for later."
                    GroupSort.SIZE -> "Groups with the most accounts come first. My order is kept for later."
                },
                color = p.faint, fontSize = 12.sp
            )

            SectionLabel("My order")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                groups.forEachIndexed { i, g ->
                    val count = accounts.count { it.group.equals(g.name, true) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(AppCardShape)
                            .background(p.insetSurface)
                            .hairlineBorder(AppCardShape)
                            .padding(start = 14.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(
                                g.name, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (count == 1) "1 account" else "$count accounts",
                                color = p.sub, fontSize = 11.sp
                            )
                        }
                        val canUp = i > 0
                        val canDown = i < groups.lastIndex
                        Box(
                            Modifier
                                .size(40.dp)
                                .then(if (canUp) Modifier.pressable { haptic(Haptic.SELECT); vm.moveGroup(g.name, -1) } else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            ChevronGlyph(if (canUp) p.text else p.faint.copy(alpha = 0.3f), 16.dp, rotation = -90f)
                        }
                        Box(
                            Modifier
                                .size(40.dp)
                                .then(if (canDown) Modifier.pressable { haptic(Haptic.SELECT); vm.moveGroup(g.name, 1) } else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            ChevronGlyph(if (canDown) p.text else p.faint.copy(alpha = 0.3f), 16.dp, rotation = 90f)
                        }
                    }
                }
                if (groups.isEmpty()) {
                    Text("No groups yet.", color = p.sub, fontSize = 13.sp)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Export: one dialog with a checklist of what to save
// ---------------------------------------------------------------------------------------------

/**
 * Settings > Export. Tick what to save (accounts, history and/or Projects), then Export. Each
 * ticked item is its own CSV file, so the system file picker appears once per file.
 */
@Composable
fun ExportDialog(
    onExport: (accounts: Boolean, history: Boolean, projects: Boolean) -> Unit,
    onDismiss: () -> Unit,
    /** When set, an extra choice appears under Accounts (only while Accounts is ticked). */
    includeExtras: Boolean = false,
    onIncludeExtras: ((Boolean) -> Unit)? = null,
    includeProjects: Boolean = true,
    onIncludeProjects: ((Boolean) -> Unit)? = null
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    var accounts by remember { mutableStateOf(true) }
    var history by remember { mutableStateOf(true) }
    var projects by remember { mutableStateOf(true) }
    GlassDialog(
        width = 320.dp,
        onDismissRequest = onDismiss,
        title = { Text("Export", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = {
            Column {
                Text("Choose what to save as CSV files.", color = p.sub, fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                val choices = buildList {
                    add(Triple("Accounts", accounts, { accounts = !accounts }))
                    add(Triple("History", history, { history = !history }))
                    add(Triple("Projects", onIncludeProjects?.let { includeProjects } ?: projects, {
                        if (onIncludeProjects != null) onIncludeProjects(!includeProjects) else projects = !projects
                    }))
                    if (accounts && onIncludeExtras != null) {
                        add(Triple("Last activity", includeExtras, { onIncludeExtras(!includeExtras) }))
                    }
                }
                // The rows are stacked with a gap, so the chips no longer touch each other vertically.
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    choices.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { (label, checked, toggle) ->
                                PartChip(label, checked, Modifier.weight(1f)) {
                                    haptic(Haptic.SELECT)
                                    toggle()
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Accounts — Your accounts as a CSV backup", color = p.faint, fontSize = 11.sp, lineHeight = 14.sp)
                    Text("History — Every check-in with date and task", color = p.faint, fontSize = 11.sp, lineHeight = 14.sp)
                    Text("Projects — Projects and tasks as a CSV file", color = p.faint, fontSize = 11.sp, lineHeight = 14.sp)
                    if (accounts && onIncludeExtras != null) {
                        Text("Last activity — Adds the last task, last check-in and the reset time as it is right now", color = p.faint, fontSize = 11.sp, lineHeight = 14.sp)
                    }
                }
            }
        },
        confirmButton = {
            val any = accounts || history || (onIncludeProjects?.let { includeProjects } ?: projects)
            TextButton(onClick = { onExport(accounts, history, onIncludeProjects?.let { includeProjects } ?: projects) }, enabled = any) {
                Text("Export", color = if (any) p.accent else p.faint, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.sub) }
        }
    )
}
