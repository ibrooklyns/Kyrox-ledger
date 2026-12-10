package com.kyrox.ledger

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// =============================================================================================
// Check-in choice card: "What are you working on?" -> Same task / New task.
//
// Shown when Check in is tapped (expanded card and the Up next card). It grows out of the parent account
// card and shrinks back into it. An account with no task gets a "Name this task" box instead: Check in
// stays dimmed until a title is typed, and Cancel leaves the account as it was (no task, not checked in).
// (Original behaviour, for an account that already has a task:) A floating glass card on the same default live-blur material as the nav bar and every other
// dialog (GlassDialogShell -> BlurPanel, so the Transparency setting and Power save apply), with no
// extra colour wash on either theme.
//   * Same task  -> Check in with the task text unchanged.
//   * New task   -> a title field opens; the title is required (as everywhere else), Check in stays
//                   dimmed until one is typed, then the new title replaces the old task.
// =============================================================================================

/** What the person picked on the check-in choice card. */
sealed interface CheckInChoice {
    object SameTask : CheckInChoice
    data class NewTask(val title: String) : CheckInChoice
}

/** Short label of the account's current task for the card: its title, or the first line of the text. */
internal fun taskLabelOf(text: String): String {
    val (title, details) = splitTask(text)
    return title.ifBlank { details.trim().lineSequence().firstOrNull().orEmpty() }.trim()
}

private val CardWidth = 320.dp
private val OptionShape = RoundedCornerShape(24.dp)
private val ButtonShape = RoundedCornerShape(50)

/**
 * Screen-space centre of the card a dialog grows out of and shrinks back into. Held in a plain field
 * (not state) so a scrolling list doesn't recompose just because the card moved; the dialog reads it
 * once, when it opens and when it closes.
 */
class CardOrigin {
    var center: Offset? = null
}

/** Remember a [CardOrigin] and the modifier that keeps it pointed at the card it is put on. */
@Composable
fun rememberCardOrigin(): Pair<CardOrigin, Modifier> {
    val origin = remember { CardOrigin() }
    val mod = remember(origin) {
        Modifier.onGloballyPositioned { c ->
            if (c.isAttached) origin.center = c.positionOnScreen() + Offset(c.size.width / 2f, c.size.height / 2f)
        }
    }
    return origin to mod
}

@Composable
fun CheckInChoiceDialog(
    accountName: String,
    /** The account's current task label; blank when it has none, which asks for a name instead. */
    currentTask: String,
    onConfirm: (CheckInChoice) -> Unit,
    onDismiss: () -> Unit,
    /** The account card this dialog opens from and minimizes back into. Null = a plain scale-fade. */
    origin: CardOrigin? = null
) {
    val p = LocalPalette.current
    val buzz = rememberHaptic()
    val reduceMotion = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val hasTask = currentTask.isNotBlank()
    var newTask by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    // A new name is required whenever one is asked for: after "New task", or when the account has no task.
    val askingName = !hasTask || newTask
    val canCheckIn = !askingName || title.isNotBlank()

    // 0 = tucked into the parent card, 1 = open. Opens on first frame; closes before any callback fires.
    val open = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        open.animateTo(1f, tween(if (reduceMotion) 120 else 340, easing = FastOutSlowInEasing))
    }
    fun finish(action: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch {
            open.animateTo(0f, tween(if (reduceMotion) 100 else 260, easing = FastOutLinearInEasing))
            action()
        }
    }
    val dismiss: () -> Unit = { finish(onDismiss) }
    val submit: () -> Unit = {
        if (closing) Unit
        else if (canCheckIn) {
            buzz(Haptic.CONFIRM)
            val choice = if (askingName) CheckInChoice.NewTask(title.trim()) else CheckInChoice.SameTask
            finish { onConfirm(choice) }
        } else buzz(Haptic.ERROR)
    }

    // Grows out of / shrinks into the parent card: scale and slide from the card's centre to the dialog's.
    val cardMotion = Modifier.graphicsLayer {
        val t = open.value
        val from = origin?.center
        val w = view.width
        val h = view.height
        if (reduceMotion) {
            alpha = t
        } else {
            val minScale = if (from != null) 0.3f else 0.9f
            val s = minScale + (1f - minScale) * t
            scaleX = s
            scaleY = s
            alpha = (t * 1.8f).coerceIn(0f, 1f)
            if (from != null && w > 0 && h > 0) {
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                translationX = (from.x - (loc[0] + w / 2f)) * (1f - t)
                translationY = (from.y - (loc[1] + h / 2f)) * (1f - t)
            }
        }
    }

    // Per-theme ink. Light keeps the sample's navy; dark uses lighter blues so text stays >= 4.5:1.
    val ink = if (p.dark) Color(0xFF9DBBFF) else Color(0xFF2A4BB0)
    val selFill = if (p.dark) Color(0x1FFFFFFF) else Color(0xB3FFFFFF)
    val idleFill = if (p.dark) Color(0x0DFFFFFF) else Color(0x66FFFFFF)
    val idleStroke = if (p.dark) Color(0x24FFFFFF) else Color(0x331B2A6B)
    val checkFill = if (p.dark) Color(0xFF30D158) else Color(0xFF1F8E3E)
    val checkInk = Color.White
    // The green button's own rim: a light green, not white.
    val checkRim = if (p.dark) Color(0xFF9CF2B4) else Color(0xFF7FD196)

    GlassDialogShell(onDismissRequest = dismiss, width = CardWidth, cardModifier = cardMotion) {
        Column(
            Modifier
                .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 10.dp)
        ) {
            Text(
                "CHECK IN · ${accountName.uppercase()}",
                color = ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.1.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (hasTask) "What are you working on?" else "Name this task",
                color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 27.sp
            )
            Spacer(Modifier.height(14.dp))

            if (hasTask) {
                ChoiceRow(
                    selected = !newTask, onSelect = { if (newTask) buzz(Haptic.SELECT); newTask = false },
                    title = "Same task", caption = "Continue “${currentTask}”",
                    ink = ink, fill = selFill, idleFill = idleFill, idleStroke = idleStroke
                )
                Spacer(Modifier.height(10.dp))
                ChoiceRow(
                    selected = newTask, onSelect = { if (!newTask) buzz(Haptic.SELECT); newTask = true },
                    title = "New task", caption = "Start fresh, add a title",
                    ink = ink, fill = selFill, idleFill = idleFill, idleStroke = idleStroke
                ) {
                    Spacer(Modifier.height(10.dp))
                    TaskTitleField(title, { title = it }, ink, idleStroke, submit)
                }
            } else {
                // No previous task on this account: ask for a name. It can stay empty.
                TaskTitleField(title, { title = it }, ink, idleStroke, submit)
                Text(
                    "Add a title to check in, or cancel to leave it empty", color = p.sub, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
            }

            Spacer(Modifier.height(16.dp))
            val source = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .pressShrink(source)
                    .fillMaxWidth()
                    .height(52.dp)
                    .alpha(if (canCheckIn) 1f else 0.45f)
                    .clip(ButtonShape)
                    .background(checkFill)
                    .buttonRim(ButtonShape, checkRim)
                    .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = submit)
                    .semantics { contentDescription = "Check in $accountName" },
                contentAlignment = Alignment.Center
            ) {
                Text("Check in", color = checkInk, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = dismiss),
                contentAlignment = Alignment.Center
            ) {
                Text("Cancel", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** The one-line task title field with its live counter; grabs focus when it appears. */
@Composable
private fun TaskTitleField(
    title: String,
    onTitle: (String) -> Unit,
    ink: Color,
    stroke: Color,
    onDone: () -> Unit
) {
    val p = LocalPalette.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { focus.requestFocus() } }
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (p.dark) Color(0x14FFFFFF) else Color(0x99FFFFFF))
            .border(BorderStroke(1.dp, stroke), RoundedCornerShape(24.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        BasicTextField(
            value = title,
            onValueChange = { onTitle(it.replace("\n", "").take(TASK_TITLE_MAX)) },
            singleLine = true,
            textStyle = TextStyle(color = p.text, fontSize = 15.sp),
            cursorBrush = SolidColor(ink),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "New task title" },
            decorationBox = { inner ->
                Box {
                    if (title.isEmpty()) Text("Task title", color = p.faint, fontSize = 15.sp)
                    inner()
                }
            }
        )
    }
    Text(
        "${title.length}/$TASK_TITLE_MAX", color = p.faint, fontSize = 11.sp,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, end = 2.dp), textAlign = TextAlign.End
    )
}

/** One radio option: a rounded row with a radio dot, a title and a caption; [extra] opens under it when selected. */
@Composable
private fun ChoiceRow(
    selected: Boolean,
    onSelect: () -> Unit,
    title: String,
    caption: String,
    ink: Color,
    fill: Color,
    idleFill: Color,
    idleStroke: Color,
    extra: (@Composable () -> Unit)? = null
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(OptionShape)
            .background(if (selected) fill else idleFill)
            .border(
                if (selected) BorderStroke(1.5.dp, ink) else BorderStroke(1.dp, idleStroke),
                OptionShape
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(24.dp).border(BorderStroke(if (selected) 2.dp else 1.5.dp, if (selected) ink else p.faint), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selected) Box(Modifier.size(11.dp).clip(CircleShape).background(ink))
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(caption, color = p.sub, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected && extra != null) extra()
    }
}
