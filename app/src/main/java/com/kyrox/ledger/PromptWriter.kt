package com.kyrox.ledger

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Advanced prompt writer: a floating button on the Prompt Board opens a glass card with a big text
// box, so a prompt can be drafted inside the app and copied to the AI app. Minimizing (the bar
// button, a tap outside, or Back) collapses it to the button and keeps the draft; the button shows
// a dot while a draft exists. The draft is autosaved in the same real/demo database as the prompts.
// ---------------------------------------------------------------------------------------------

/** The draft text with the caret/selection. Pure, so the insert helpers can be unit tested. */
data class WriterText(val text: String, val start: Int, val end: Int)

/** What is autosaved: the prompt text and the optional title and tags typed with it. */
data class PromptDraft(val text: String = "", val title: String = "", val tags: String = "") {
    val hasContent: Boolean get() = text.isNotBlank()
    val isEmpty: Boolean get() = text.isEmpty() && title.isEmpty() && tags.isEmpty()
}

fun promptDraftToJson(d: PromptDraft): String =
    if (d.isEmpty) "" else JSONObject().put("text", d.text).put("title", d.title).put("tags", d.tags).toString()

fun promptDraftFromJson(raw: String): PromptDraft {
    if (raw.isBlank()) return PromptDraft()
    return runCatching {
        val o = JSONObject(raw)
        PromptDraft(
            text = o.optString("text").take(PROMPT_BODY_MAX),
            title = o.optString("title").take(PROMPT_TITLE_MAX),
            tags = o.optString("tags").take(80)
        )
    }.getOrDefault(PromptDraft())
}

object PromptWriter {
    /** Quick-insert headings above the keyboard. */
    val SECTIONS = listOf("Role", "Task", "Context", "Format", "Constraints", "Examples")
    const val VARIABLE_PLACEHOLDER = "variable"

    fun wordCount(text: String): Int = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }

    /** True from 90% of the limit, so the counter can warn before the text stops growing. */
    fun isNearLimit(length: Int): Boolean = length >= PROMPT_BODY_MAX / 10 * 9

    private fun clamp(cur: WriterText): Pair<Int, Int> {
        val a = cur.start.coerceIn(0, cur.text.length)
        val b = cur.end.coerceIn(0, cur.text.length)
        return min(a, b) to maxOf(a, b)
    }

    /**
     * Inserts "Label:" on its own line at the caret, with a blank line before it (unless it is at the very
     * start or already after one) and the caret on the next line. Existing text, including a selection, stays.
     * Returns [cur] unchanged when it would not fit in [max].
     */
    fun insertSection(cur: WriterText, label: String, max: Int = PROMPT_BODY_MAX): WriterText {
        val (s, _) = clamp(cur)
        val before = cur.text.substring(0, s)
        val after = cur.text.substring(s)
        val lead = when {
            before.isEmpty() || before.endsWith("\n\n") -> ""
            before.endsWith("\n") -> "\n"
            else -> "\n\n"
        }
        val inserted = "$lead$label:\n"
        if (cur.text.length + inserted.length > max) return cur
        val caret = before.length + inserted.length
        return WriterText(before + inserted + after, caret, caret)
    }

    /**
     * Inserts a {{variable}}. A selected word or phrase is wrapped (spaces become underscores); with no selection
     * "{{variable}}" goes in with the word "variable" selected, so typing replaces it. Unchanged if it does not fit.
     */
    fun insertVariable(cur: WriterText, max: Int = PROMPT_BODY_MAX): WriterText {
        val (s, e) = clamp(cur)
        val selected = cur.text.substring(s, e).trim().replace(Regex("\\s+"), "_").replace(Regex("[^\\w]"), "")
        val name = selected.ifEmpty { VARIABLE_PLACEHOLDER }
        val token = "{{$name}}"
        val text = cur.text.substring(0, s) + token + cur.text.substring(e)
        if (text.length > max) return cur
        return if (selected.isEmpty()) WriterText(text, s + 2, s + 2 + name.length)
        else WriterText(text, s + token.length, s + token.length)
    }
}

/** Undo / redo over whole-text snapshots. The caller decides when a new snapshot is worth recording. */
class DraftHistory(private val limit: Int = 100) {
    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** Remember [before] (the text as it was) so [undo] can bring it back. A new edit drops the redo list. */
    fun record(before: String) {
        if (undoStack.lastOrNull() == before) return
        undoStack.addLast(before)
        if (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
    }

    fun undo(current: String): String? {
        val prev = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        return prev
    }

    fun redo(current: String): String? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        return next
    }

    fun clear() { undoStack.clear(); redoStack.clear() }
}

private val FabSize = 54.dp
private val FabMargin = 12.dp
/** Keeps the floating button clear of the bottom nav bar. */
private val NavReserve = 92.dp

/**
 * Hand-off between the floating pencil button and the writer card. The button is drawn by [OverlayLayer]
 * (the live blur copies the page layer, so a blurred button inside the page would copy itself and could not
 * blur); the card stays in the Prompt Board page. Tapping the button sets [openRequested]; the card host
 * picks it up and opens.
 */
internal object PromptWriterHost {
    var openRequested by mutableStateOf(false)
}

/** The writer card. Lives inside the Prompt Board tab, so it is gone on other tabs. The button is [PromptWriterFab]. */
@Composable
fun PromptWriterLayer(vm: MainViewModel) {
    val demo by vm.demoMode.collectAsState()
    var open by rememberSaveable { mutableStateOf(false) }
    // The draft belongs to one database: close the card when Demo Mode is switched on or off.
    LaunchedEffect(demo) { open = false }
    val history = remember(demo) { DraftHistory() }
    LaunchedEffect(PromptWriterHost.openRequested) {
        if (PromptWriterHost.openRequested) {
            PromptWriterHost.openRequested = false
            open = true
        }
    }
    if (open) PromptWriterCard(vm, history, onMinimize = { open = false })
}

/**
 * Floating pencil button. Call it from [OverlayLayer], only while the Prompt Board tab is showing, so its
 * live blur sees the page behind it (same material as the nav bar's centre Prompt board button).
 */
@Composable
fun PromptWriterFab(vm: MainViewModel) {
    val context = LocalContext.current
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val prefs = remember { Prefs(context) }
    val draft by vm.promptDraft.collectAsState()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val density = LocalDensity.current
        val sizePx = with(density) { FabSize.toPx() }
        val marginPx = with(density) { FabMargin.toPx() }
        val topPx = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() }
        val bottomPx = with(density) { WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx() }
        val reservePx = with(density) { NavReserve.toPx() }
        val minY = topPx + marginPx
        val maxY = (hPx - bottomPx - reservePx - sizePx).coerceAtLeast(minY)
        var offX by remember(wPx) { mutableFloatStateOf(if (prefs.writerFabRight) wPx - sizePx - marginPx else marginPx) }
        var offY by remember(hPx, minY, maxY) { mutableFloatStateOf(minY + prefs.writerFabY * (maxY - minY)) }

        // Same material as the nav bar's centre Prompt board button: frosted tinted glass, a soft wash of the
        // accent-contrast colour, a hairline ring and the app's own line icon (no Material icon, no solid fill).
        val base = p.contentAccent ?: p.onSel
        Box(
            Modifier
                .offset { IntOffset(offX.roundToInt(), offY.roundToInt()) }
                .size(FabSize)
                .clip(CircleShape)
                .semantics { role = Role.Button; contentDescription = "Open prompt writer" }
                .pointerInput(Unit) { detectTapGestures { haptic(Haptic.SELECT); PromptWriterHost.openRequested = true } }
                .pointerInput(wPx, hPx, minY, maxY) {
                    detectDragGestures(
                        onDragEnd = {
                            // Snap to the nearest side and remember where it was left.
                            val right = offX + sizePx / 2f > wPx / 2f
                            offX = if (right) wPx - sizePx - marginPx else marginPx
                            prefs.writerFabRight = right
                            prefs.writerFabY = if (maxY > minY) ((offY - minY) / (maxY - minY)).coerceIn(0f, 1f) else 0f
                            haptic(Haptic.TICK)
                        }
                    ) { change, drag ->
                        change.consume()
                        offX = (offX + drag.x).coerceIn(0f, wPx - sizePx)
                        offY = (offY + drag.y).coerceIn(minY, maxY)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            BlurPanel(Modifier.matchParentSize(), pill = true, tinted = true)
            Box(
                Modifier
                    .matchParentSize()
                    .background(base.copy(alpha = 0.14f))
                    .hairlineBorder(CircleShape, base.copy(alpha = 0.35f))
            )
            SettingsIcon(SettingsIconKind.ActionEdit, base.copy(alpha = 0.95f), 26.dp)
            if (draft.hasContent) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(9.dp).size(10.dp)
                        .background(p.orange, CircleShape)
                        .border(BorderStroke(1.5.dp, p.sectionSurface), CircleShape)
                )
            }
        }
    }
}

/** What "Save to board" last saved (text, title, tags). Outlives the card, which closes after saving. */
private var lastSavedDraft: Triple<String, String, String>? = null

@Composable
private fun PromptWriterCard(vm: MainViewModel, history: DraftHistory, onMinimize: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val haptic = rememberHaptic()
    val createdInDemo = remember { LedgerRepository.isDemoActive() }
    val start = remember { vm.promptDraft.value }
    var tfv by remember { mutableStateOf(TextFieldValue(start.text, TextRange(start.text.length))) }
    var title by remember { mutableStateOf(start.title) }
    var tags by remember { mutableStateOf(start.tags) }
    var details by remember { mutableStateOf(start.title.isNotEmpty() || start.tags.isNotEmpty()) }
    var historyTick by remember { mutableIntStateOf(0) }
    var lastEdit by remember { mutableStateOf(0L) }
    var copied by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<Pair<String, (() -> Unit)?>?>(null) }

    // Autosave a moment after typing stops, and once more when the card goes away (minimize, leave the tab).
    val latest by rememberUpdatedState(PromptDraft(tfv.text, title, tags))
    LaunchedEffect(tfv.text, title, tags) {
        delay(350)
        if (latest != vm.promptDraft.value) vm.updatePromptDraft(latest)
    }
    DisposableEffect(Unit) {
        onDispose { if (LedgerRepository.isDemoActive() == createdInDemo) vm.updatePromptDraft(latest) }
    }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    LaunchedEffect(notice) { if (notice != null) { delay(4000); notice = null } }

    val chars = tfv.text.length
    val words = remember(tfv.text) { PromptWriter.wordCount(tfv.text) }
    val counterColor = when {
        chars >= PROMPT_BODY_MAX -> p.red
        PromptWriter.isNearLimit(chars) -> p.orange
        else -> p.faint
    }
    val hasText = tfv.text.isNotBlank()

    // Every change that is not plain typing goes through here, so undo can step back over it.
    fun replaceText(nv: TextFieldValue) {
        if (nv.text != tfv.text) history.record(tfv.text)
        lastEdit = 0L
        historyTick++
        tfv = nv
    }
    fun onType(raw: TextFieldValue) {
        val nv = if (raw.text.length > PROMPT_BODY_MAX) {
            val cut = raw.text.take(PROMPT_BODY_MAX)
            raw.copy(text = cut, selection = TextRange(min(raw.selection.start, cut.length), min(raw.selection.end, cut.length)))
        } else raw
        if (nv.text != tfv.text) {
            val now = SystemClock.uptimeMillis()
            // Typing is grouped: one undo step per pause of about a second.
            if (now - lastEdit > 800L) { history.record(tfv.text); historyTick++ }
            lastEdit = now
        }
        tfv = nv
    }
    fun applyWriterText(w: WriterText) {
        if (w.text == tfv.text && w.start == tfv.selection.start && w.end == tfv.selection.end) {
            haptic(Haptic.ERROR); notice = "No room left for that" to null; return
        }
        replaceText(TextFieldValue(w.text, TextRange(w.start, w.end)))
        haptic(Haptic.SELECT)
    }
    fun current() = WriterText(tfv.text, tfv.selection.start, tfv.selection.end)
    fun clearAll() {
        val prev = Triple(tfv, title, tags)
        replaceText(TextFieldValue(""))
        title = ""; tags = ""
        notice = "Draft cleared" to {
            replaceText(prev.first); title = prev.second; tags = prev.third
        }
    }
    fun save(clear: Boolean) {
        if (!hasText) { haptic(Haptic.ERROR); notice = "Write something first" to null; return }
        // The draft stays after "Save to board", so a second tap on the same text would add the same prompt again.
        val key = Triple(tfv.text, title, tags)
        if (!clear && lastSavedDraft == key) { notice = "Already saved to the board" to null; return }
        vm.savePrompt(null, title, tfv.text, parseTags(tags))
        if (!clear) {
            // The draft is kept; the card closes so the save is visibly done.
            lastSavedDraft = key
            onMinimize()
            return
        }
        lastSavedDraft = null
        val prev = Triple(tfv, title, tags)
        replaceText(TextFieldValue(""))
        title = ""; tags = ""
        notice = "Saved to the board and cleared" to {
            replaceText(prev.first); title = prev.second; tags = prev.third
        }
    }

    val screenW = LocalConfiguration.current.screenWidthDp
    GlassFloatingCard(onDismiss = onMinimize, width = (screenW - 48).coerceIn(280, 420).dp) { _ ->
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Prompt writer", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                    Text(
                        "$chars / $PROMPT_BODY_MAX characters  \u00B7  $words words",
                        fontSize = 12.sp, color = counterColor
                    )
                }
                RoundIconButton(onMinimize, description = "Minimize prompt writer", hit = 44.dp) {
                    Box(Modifier.size(width = 14.dp, height = 2.dp).clip(RoundedCornerShape(1.dp)).background(packAccent(p)))
                }
            }
            if (PromptWriter.isNearLimit(chars)) {
                Text(
                    if (chars >= PROMPT_BODY_MAX) "Limit reached. Nothing more can be added." else "Close to the limit.",
                    fontSize = 12.sp, color = counterColor, modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(Modifier.height(10.dp))

            val fieldShape = RoundedCornerShape(24.dp)
            Box(
                Modifier.fillMaxWidth().heightIn(min = 190.dp, max = 280.dp)
                    .clip(fieldShape).background(p.insetSurface).hairlineBorder(fieldShape)
                    .verticalScroll(rememberScrollState()).padding(12.dp)
            ) {
                if (tfv.text.isEmpty()) {
                    Text("Write your prompt here, then copy it to your AI app.", fontSize = 15.sp, lineHeight = 21.sp, color = p.faint)
                }
                BasicTextField(
                    value = tfv, onValueChange = ::onType,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(color = p.text, fontSize = 15.sp, lineHeight = 21.sp),
                    cursorBrush = SolidColor(p.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                )
            }
            Spacer(Modifier.height(10.dp))

            // Quick-insert row.
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PromptWriter.SECTIONS.forEach { label ->
                    WriterChip(label) { applyWriterText(PromptWriter.insertSection(current(), label)) }
                }
                WriterChip("{{variable}}") { applyWriterText(PromptWriter.insertVariable(current())) }
            }
            Spacer(Modifier.height(8.dp))
            // Edit tools. historyTick is read so the enabled state refreshes after every change.
            val tick = historyTick
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WriterChip("Undo", icon = Icons.AutoMirrored.Outlined.Undo, iconOnly = true, enabled = tick >= 0 && history.canUndo) {
                    history.undo(tfv.text)?.let { tfv = TextFieldValue(it, TextRange(it.length)); lastEdit = 0L; historyTick++ }
                }
                WriterChip("Redo", icon = Icons.AutoMirrored.Outlined.Redo, iconOnly = true, enabled = tick >= 0 && history.canRedo) {
                    history.redo(tfv.text)?.let { tfv = TextFieldValue(it, TextRange(it.length)); lastEdit = 0L; historyTick++ }
                }
                WriterChip("Title & tags", icon = Icons.Outlined.Sell, active = details) { details = !details }
                WriterChip("Clear", icon = Icons.Outlined.DeleteOutline, danger = true, enabled = hasText || title.isNotEmpty() || tags.isNotEmpty()) { clearAll() }
            }
            if (details) {
                Spacer(Modifier.height(10.dp))
                IosField(
                    title, { title = it.take(PROMPT_TITLE_MAX) }, "Title (optional)",
                    Modifier.fillMaxWidth(), showDone = false
                )
                Spacer(Modifier.height(8.dp))
                IosField(
                    tags, { tags = it.take(80) }, "Tags, separated by commas (optional)",
                    Modifier.fillMaxWidth(), capitalization = KeyboardCapitalization.None, showDone = false
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledButton(
                    if (copied) "Copied" else "Copy",
                    {
                        if (copyPrompt(context, tfv.text)) copied = true
                        else notice = "Couldn't copy that prompt" to null
                    },
                    Modifier.weight(1f), enabled = hasText
                )
                GreenSolidButton("Save to board", { save(false) }, Modifier.weight(1f), enabled = hasText)
            }
            Text(
                "Save and clear draft", fontSize = 13.sp, fontWeight = FontWeight.Medium,
                color = if (hasText) p.accent else p.faint,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)
                    .pressable(Role.Button) { save(true) }.padding(horizontal = 12.dp, vertical = 10.dp)
            )
            notice?.let { (msg, undo) ->
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(msg, fontSize = 12.sp, color = p.sub, modifier = Modifier.weight(1f))
                    if (undo != null) {
                        Text(
                            "Undo", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.accent,
                            modifier = Modifier.pressable(Role.Button) { undo(); notice = null }.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WriterChip(
    label: String, icon: ImageVector? = null, iconOnly: Boolean = false, danger: Boolean = false,
    enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    val tint = when {
        !enabled -> p.faint.copy(alpha = 0.5f)
        danger -> p.red
        active -> p.accent
        else -> p.text
    }
    Row(
        modifier = Modifier
            .clip(shape).background(p.insetSurface).hairlineBorder(shape, active = active)
            .pressable(Role.Button) { if (enabled) onClick() }
            .semantics { contentDescription = label }
            .padding(horizontal = if (iconOnly) 10.dp else 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(if (iconOnly) 18.dp else 16.dp))
        if (!iconOnly) Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = tint)
    }
}
