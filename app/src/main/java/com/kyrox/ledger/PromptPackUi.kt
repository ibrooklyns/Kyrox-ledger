package com.kyrox.ledger

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The info button, the variables popup, the pack banner / pills and the Prompt packs sheet.

internal fun packAccent(p: Palette): Color = if (p.dark) lerp(p.accent, Color.White, 0.45f) else p.accent

/** Round info button at the top right of the Prompt board title. Same button as the other tab headers. */
@Composable
internal fun PromptInfoButton(onClick: () -> Unit) {
    val p = LocalPalette.current
    RoundIconButton(onClick, description = "How variables work", hit = 48.dp, modifier = Modifier.offset(x = 6.dp)) {
        Icon(Icons.Outlined.Info, null, tint = packAccent(p), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun InfoExample(title: String, body: String) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(shape)
            .background(p.segment)
            .hairlineBorder(shape)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(title, color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(
            body, color = packAccent(p), fontSize = 12.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

/** What variables are, with three examples that are worth copying. */
@Composable
internal fun PromptInfoDialog(onBrowsePacks: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("One prompt, new values each time", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text(
                    "Write a name in double braces. When you tap Copy, the app asks for each value and copies the filled text. " +
                        "The saved prompt never changes.",
                    color = p.sub, fontSize = 14.sp, lineHeight = 19.sp
                )
                Spacer(Modifier.height(12.dp))
                InfoExample("Translate", "Translate into {{language}}. Keep the tone {{tone}}.")
                InfoExample("Switch accounts", "Continue my task: {{task}}. So far: {{progress}}. Next step: {{next}}.")
                InfoExample("Summarise", "Summarise in 5 bullets:\n\n{{text}}")
                Text("A value you leave empty stays as {{name}} in the copied text.", color = p.faint, fontSize = 12.sp, lineHeight = 17.sp)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got it", color = p.text, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onClick = onBrowsePacks) { Text("Prompt packs", color = packAccent(p), fontWeight = FontWeight.SemiBold) } }
    )
}

/** "Hide for now" on the banner: lasts until the app process is restarted. "Don't show again" is [Prefs.packBannerHidden]. */
internal object PackBannerSession {
    var hidden by mutableStateOf(false)
}

/** Shown on the board until the first pack is installed. The small cross in the corner asks to hide it. */
@Composable
internal fun PromptPackBanner(modifier: Modifier = Modifier, onDismiss: () -> Unit, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(24.dp)
    val total = PROMPT_PACKS.sumOf { it.prompts.size }
    Box(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(p.accent.copy(alpha = 0.10f))
                .hairlineBorder(shape, p.accent.copy(alpha = 0.35f))
                .pressable(Role.Button, onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(40.dp).clip(AppPillShape).background(p.accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) { SettingsIcon(SettingsIconKind.NavPrompts, packAccent(p), 24.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Prompt packs", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "$total ready-made prompts for images, video, coding and more",
                    color = p.sub, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text("Browse", color = packAccent(p), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        // Corner cross: it sits in the card's padding, so "Browse" keeps its place. The touch area is kept small
        // so it does not take taps meant for "Browse".
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(30.dp)
                .pressable(Role.Button, onDismiss)
                .semantics { contentDescription = "Hide prompt packs banner" },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Outlined.Close, null, tint = p.sub, modifier = Modifier.size(13.dp)) }
    }
}

/**
 * Asked after the banner's cross: hide it for this session, hide it for good, or keep it. Same slim stacked
 * card as the undo check-in dialog: the safe choice filled on top, the lasting one in a red outline below.
 * Hiding the banner loses nothing, the Packs button on the board still opens the packs.
 */
@Composable
internal fun PromptPackBannerDialog(onHideForNow: () -> Unit, onDontShowAgain: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val buzz = rememberHaptic()
    val shape = RoundedCornerShape(24.dp)
    val fill = p.text
    val ink = if (p.dark) Color(0xFF191919) else Color.White

    GlassDialogShell(onDismissRequest = onDismiss, width = 300.dp) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 12.dp)) {
            Text(
                "Hide prompt packs?", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "The banner goes away. You can still open the packs from the Packs button on the board.",
                color = p.sub, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(12.dp))
            val hideSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .pressShrink(hideSource)
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(shape)
                    .background(fill)
                    .clickable(interactionSource = hideSource, indication = null, role = Role.Button) {
                        buzz(Haptic.SELECT)
                        onHideForNow()
                    }
                    .semantics { contentDescription = "Hide for now" },
                contentAlignment = Alignment.Center
            ) {
                Text("Hide for now", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(6.dp))
            val neverSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .pressShrink(neverSource)
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(shape)
                    .clickable(interactionSource = neverSource, indication = null, role = Role.Button) {
                        buzz(Haptic.CONFIRM)
                        onDontShowAgain()
                    }
                    .semantics { contentDescription = "Don't show again" },
                contentAlignment = Alignment.Center
            ) {
                Text("Don't show again", color = p.red, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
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

/** Filter pill of an installed pack: tap to show its prompts, the cross removes the pack. */
@Composable
internal fun PackPill(label: String, selected: Boolean, onClick: () -> Unit, onRemove: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    val fg = if (selected) packAccent(p) else p.sub
    Row(
        Modifier
            .clip(shape)
            .background(if (selected) p.accent.copy(alpha = 0.22f) else p.segment)
            .hairlineBorder(shape, if (selected) p.accent.copy(alpha = 0.55f) else p.hairline)
            .padding(start = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label, color = fg, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1,
            modifier = Modifier.pressable(Role.Button, onClick).padding(vertical = 8.dp)
        )
        Box(
            Modifier
                .size(34.dp)
                .pressable(Role.Button, onRemove)
                .semantics { contentDescription = "Remove $label" },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Outlined.Close, null, tint = fg, modifier = Modifier.size(14.dp)) }
    }
}

/** All bundled packs, each with a quick install bar. Nothing is downloaded: the prompts ship inside the app. */
@Composable
internal fun PromptPacksSheet(
    prompts: List<PromptCard>,
    onInstall: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit
) {
    GlassSheet(onDismiss = onDismiss) { _ ->
        val p = LocalPalette.current
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Text("Prompt packs", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                "Ready-made prompts with {{variables}}. They install in a moment and work offline. Remove a pack any time.",
                color = p.sub, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
            )
            PROMPT_PACKS.forEach { def ->
                PackRow(
                    def = def,
                    installed = prompts.any { it.pack == def.id },
                    onInstall = { onInstall(def.id) },
                    onRemove = { onRemove(def.id) }
                )
                Spacer(Modifier.height(8.dp))
            }
            Text(
                "Edit a pack prompt and it becomes yours: it stays when you remove the pack.",
                color = p.faint, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun PackRow(def: PromptPackDef, installed: Boolean, onInstall: () -> Unit, onRemove: () -> Unit) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val shape = RoundedCornerShape(24.dp)
    var running by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    // Once the board reports the pack as installed, that is the source of truth again.
    LaunchedEffect(installed) { if (installed) done = false }
    LaunchedEffect(running) {
        if (running) {
            progress.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
            done = true
            onInstall()
            haptic(Haptic.CONFIRM)
            running = false
            progress.snapTo(0f)
        }
    }
    val isInstalled = installed || done
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.segment)
            .hairlineBorder(shape)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(def.name, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "${def.prompts.size} prompts \u00B7 ${def.blurb}",
                    color = p.sub, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            when {
                running -> Text("Installing\u2026", color = p.faint, fontSize = 13.sp)
                isInstalled -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Check, null, tint = p.green, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Installed", color = p.green, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                else -> Text(
                    "Install", color = packAccent(p), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.accent.copy(alpha = 0.22f))
                        .hairlineBorder(CircleShape, p.accent.copy(alpha = 0.55f))
                        .pressable(Role.Button) { haptic(Haptic.SELECT); running = true }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .semantics { contentDescription = "Install ${def.name} pack" }
                )
            }
        }
        if (running) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(p.sep)) {
                Box(Modifier.fillMaxWidth(progress.value).fillMaxHeight().background(p.accent))
            }
        } else if (isInstalled) {
            Text(
                "Remove pack", color = p.red, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .pressable(Role.Button, onRemove)
                    .padding(vertical = 4.dp)
            )
        }
    }
}
