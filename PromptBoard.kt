package com.kyrox.ledger

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

// ---------------------------------------------------------------------------------------------
// Prompt Board: prompts copied from an AI app are kept here (middle tab) so they can be copied
// again while switching accounts. Stored as one JSON value in the same real/demo database as the
// accounts (app_state key "prompts_json"), exactly like Projects, so no schema change is needed.
// ---------------------------------------------------------------------------------------------

/**
 * One saved prompt. [createdAt] keeps the order the prompts were added in. The list order itself is the
 * "Custom" order. Older saved prompts have no tags/uses/archive fields and load with the defaults.
 */
data class PromptCard(
    val id: Long,
    val title: String,
    val body: String,
    val pinned: Boolean = false,
    val createdAt: Long = 0L,
    val tags: List<String> = emptyList(),
    val archived: Boolean = false,
    val uses: Int = 0,
    val lastUsed: Long = 0L,
    /** First few words of the prompt. Shown in the title spot (same style as a typed title) when the prompt has no title. */
    val name: String = "",
    /** Id of the prompt pack this card was installed from, or "" for the person's own prompts. */
    val pack: String = ""
) {
    /** What the app calls this prompt in labels and sorting: the typed title, else the auto [name]. */
    fun label(): String = title.ifBlank { name }
}

const val PROMPT_BODY_MAX = 20_000
const val PROMPT_TITLE_MAX = 60

/** Index of the newline that ends the title line, or -1 when the text has no usable title line (no newline, or a first line over the limit). */
fun promptTitleLineEnd(raw: String): Int {
    val i = raw.indexOf('\n')
    return if (i < 0 || i > PROMPT_TITLE_MAX) -1 else i
}

/** The first line of the box is the title (the Notes-app way); everything after it is the prompt. No title line -> all body. */
fun splitPromptTitle(raw: String): Pair<String, String> {
    val i = promptTitleLineEnd(raw)
    return if (i < 0) "" to raw else raw.substring(0, i).trim() to raw.substring(i + 1)
}

fun joinPromptTitle(title: String, body: String): String = if (title.isBlank()) "\n$body" else "${title.trim()}\n$body"

/**
 * Where the original text's [offset] sits in the text the prompt box shows. A typed title gets one invisible
 * character at its end (see [PromptTitleTransformation]), so every offset after the title shifts by one.
 */
fun promptShownOffset(raw: String, offset: Int): Int =
    if (promptTitleLineEnd(raw) in 1 until offset) offset + 1 else offset

/**
 * Shows the title line large and bold, with extra room under it for the hairline of the notepad-style box.
 *
 * A typed title gets one invisible character (zero width) at its end, inside the title's paragraph. The title and
 * the newline after it are separate paragraphs, and the cursor at the end of the title is the start of the
 * newline's paragraph: without that character it was drawn as a bar at the left edge, under the divider, while the
 * person typed the title. With it, the cursor stays on the title line, after the last letter. The offset mapping
 * hides the extra character from the cursor, selection and keyboard.
 */
object PromptTitleTransformation : androidx.compose.ui.text.input.VisualTransformation {
    private fun para(h: androidx.compose.ui.unit.TextUnit) = androidx.compose.ui.text.ParagraphStyle(
        lineHeight = h,
        lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
            androidx.compose.ui.text.style.LineHeightStyle.Alignment.Top,
            androidx.compose.ui.text.style.LineHeightStyle.Trim.None
        )
    )
    /** The title text itself (without its newline). */
    private val titleParagraph = para(PromptTitleLineHeight)
    /** The newline after a typed title: it must not add a title-height blank line before the first body line. */
    private val breakParagraph = para(1.sp)
    /** Empty title: the newline and the blank line a paragraph break adds together make one title line. */
    private val emptyTitleBreak = para(PromptTitleLineHeight / 2)

    override fun filter(text: androidx.compose.ui.text.AnnotatedString): androidx.compose.ui.text.input.TransformedText {
        val i = promptTitleLineEnd(text.text)
        // Typed title: one invisible character at its end (see above). Everything after it moves by one.
        val shift = if (i > 0) 1 else 0
        // Nothing typed after the title's newline yet: add an invisible character so the cursor line is a normal
        // body line under the divider (not a half-height line sitting on it). Cursor offsets are mapped back below.
        val pad = i >= 0 && i == text.length - 1
        val origLen = text.length
        val out = if (i < 0) text else androidx.compose.ui.text.buildAnnotatedString {
            if (i > 0) {
                append(text.subSequence(0, i))
                append("\u200B")
                append(text.subSequence(i, origLen))
            } else append(text)
            if (pad) append("\u200B")
            if (i > 0) {
                addStyle(
                    androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, fontSize = PromptTitleFontSize),
                    0, i + 1
                )
                addStyle(titleParagraph, 0, i + 1)
                addStyle(breakParagraph, i + 1, i + 2)
            } else addStyle(emptyTitleBreak, 0, 1)
        }
        val mapping = if (shift == 0 && !pad) androidx.compose.ui.text.input.OffsetMapping.Identity else object : androidx.compose.ui.text.input.OffsetMapping {
            // The cursor at the end of the title (offset i) stays before the invisible character, on the title line.
            override fun originalToTransformed(offset: Int) = if (offset <= i) offset else offset + shift
            override fun transformedToOriginal(offset: Int): Int {
                val o = when {
                    shift == 0 -> offset
                    offset <= i -> offset
                    offset == i + 1 -> i
                    else -> offset - 1
                }
                return o.coerceAtMost(origLen)
            }
        }
        return androidx.compose.ui.text.input.TransformedText(out, mapping)
    }
}
const val PROMPT_TAG_MAX = 24
const val PROMPT_TAGS_PER_CARD = 8
private const val PROMPT_NAME_WORDS = 5
private const val PROMPT_NAME_MAX = 40

/** Filter values for the tag chip row. A real tag never starts with "@", so these cannot collide. */
const val PROMPT_FILTER_ALL = ""
const val PROMPT_FILTER_PINNED = "@pinned"

/** Pack pills filter by "@pack:" plus the pack id. */
const val PROMPT_FILTER_PACK = "@pack:"

/** Menu order. [NEWEST] is the default. [CUSTOM] is the order of the saved list itself. */
enum class PromptSort(val label: String) {
    NEWEST("Newest"), RECENT("Recently used"), MOST("Most used"), AZ("A\u2013Z"), CUSTOM("Custom")
}

val DEFAULT_PROMPT_SORT = PromptSort.NEWEST

/**
 * The sort saved in settings, read by name (never by position, so reordering the menu cannot change anyone's
 * choice). Missing or unknown values give the default; "MANUAL" is what [CUSTOM] was called before.
 */
fun promptSortFromName(raw: String?): PromptSort = when (raw) {
    null -> DEFAULT_PROMPT_SORT
    "MANUAL" -> PromptSort.CUSTOM
    else -> runCatching { PromptSort.valueOf(raw) }.getOrDefault(DEFAULT_PROMPT_SORT)
}

/** The title exactly as the user typed it (trimmed). Left empty when they typed nothing: empty means "untitled". */
fun promptTitleFrom(title: String): String = title.trim().take(PROMPT_TITLE_MAX)

/** The first few whole words of the prompt, for our own identification. Never cuts a word in half. */
fun promptNameFrom(body: String): String {
    val words = body.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(PROMPT_NAME_WORDS)
    if (words.isEmpty()) return ""
    var out = ""
    for (w in words) {
        val next = if (out.isEmpty()) w else "$out $w"
        if (next.length > PROMPT_NAME_MAX) break
        out = next
    }
    // A single very long word (a URL, say) still gets a name, cut at the cap.
    return if (out.isEmpty()) words.first().take(PROMPT_NAME_MAX) else out
}

/** Pinned prompts first, then in the order they were added (so "Prompt 2" stays above "Prompt 3"). */
fun sortedPrompts(list: List<PromptCard>): List<PromptCard> =
    list.sortedWith(compareByDescending<PromptCard> { it.pinned }.thenBy { it.createdAt }.thenBy { it.id })

fun nextPromptId(list: List<PromptCard>): Long = (list.maxOfOrNull { it.id } ?: 0L) + 1L

// ---- Tags ----------------------------------------------------------------------------------

/** "  #Work Stuff " -> "work-stuff". Leading # or @ is dropped, spaces become dashes, capped at 24. */
fun normalizeTag(raw: String): String =
    raw.trim().trimStart('#', '@').trim().lowercase().replace(Regex("\\s+"), "-").take(PROMPT_TAG_MAX)

/** Comma (or line) separated tags from the editor field: cleaned, no empties, no repeats, at most 8. */
fun parseTags(raw: String): List<String> =
    raw.split(',', '\n').map { normalizeTag(it) }.filter { it.isNotEmpty() }.distinct().take(PROMPT_TAGS_PER_CARD)

/** Every tag in use by a prompt that is not archived, A to Z. Feeds the filter chips and the suggestions. */
fun allPromptTags(list: List<PromptCard>): List<String> =
    list.filter { !it.archived }.flatMap { it.tags }.distinct().sorted()

// ---- Search, filter, sort ------------------------------------------------------------------

/**
 * The cards the board shows: [archived] picks the board or the archive, [filter] is a tag (or the Pinned /
 * All chips), [query] matches title, body and tags. Pinned cards always stay on top; [sort] orders the rest.
 * CUSTOM is the order of [list] itself, which is what the Up / Down buttons change.
 */
fun organizePrompts(
    list: List<PromptCard>,
    query: String = "",
    filter: String = PROMPT_FILTER_ALL,
    sort: PromptSort = PromptSort.CUSTOM,
    archived: Boolean = false
): List<PromptCard> {
    val q = query.trim().lowercase()
    // "All" is the person's own prompts; installed pack prompts stay under their own pill (a search looks in both).
    fun inFilter(c: PromptCard): Boolean = when {
        filter == PROMPT_FILTER_ALL -> c.pack.isEmpty() || q.isNotEmpty()
        filter == PROMPT_FILTER_PINNED -> c.pinned
        filter.startsWith(PROMPT_FILTER_PACK) -> c.pack == filter.removePrefix(PROMPT_FILTER_PACK)
        else -> c.tags.contains(filter)
    }
    val base = list.withIndex().filter { (_, c) ->
        c.archived == archived &&
            inFilter(c) &&
            (q.isEmpty() || c.label().lowercase().contains(q) || c.body.lowercase().contains(q) || c.tags.any { it.contains(q) })
    }
    val byKey: Comparator<IndexedValue<PromptCard>> = when (sort) {
        PromptSort.CUSTOM -> compareBy<IndexedValue<PromptCard>> { it.index }
        PromptSort.RECENT -> compareByDescending<IndexedValue<PromptCard>> { it.value.lastUsed }.thenBy { it.index }
        PromptSort.MOST -> compareByDescending<IndexedValue<PromptCard>> { it.value.uses }.thenBy { it.index }
        PromptSort.AZ -> compareBy<IndexedValue<PromptCard>> { it.value.label().lowercase() }.thenBy { it.index }
        PromptSort.NEWEST -> compareByDescending<IndexedValue<PromptCard>> { it.value.createdAt }.thenByDescending { it.index }
    }
    return base.sortedWith(compareByDescending<IndexedValue<PromptCard>> { it.value.pinned }.then(byKey)).map { it.value }
}

/** Swaps the card with its neighbour ([delta] -1 = up, +1 = down) among cards with the same pinned state. */
fun movePromptInList(list: List<PromptCard>, id: Long, delta: Int): List<PromptCard> {
    val from = list.indexOfFirst { it.id == id }
    if (from < 0 || delta == 0) return list
    val card = list[from]
    val group = list.withIndex().filter { it.value.archived == card.archived && it.value.pinned == card.pinned }.map { it.index }
    val target = group.indexOf(from) + delta
    if (target < 0 || target >= group.size) return list
    val to = group[target]
    val out = list.toMutableList()
    out[from] = list[to]
    out[to] = list[from]
    return out
}

// ---- Usage, variables, duplicates ----------------------------------------------------------

private val PROMPT_VAR = Regex("\\{\\{\\s*(\\w+)\\s*\\}\\}")

/** Names inside {{double braces}}, in order of first appearance. */
fun promptVariables(body: String): List<String> =
    PROMPT_VAR.findAll(body).map { it.groupValues[1] }.distinct().toList()

/** Replaces each {{name}} with its value. A variable left blank stays as {{name}}. */
fun fillPrompt(body: String, values: Map<String, String>): String =
    PROMPT_VAR.replace(body) { m -> values[m.groupValues[1]]?.takeIf { it.isNotBlank() } ?: m.value }

/** Rough size for the card line: about 4 characters per token. */
fun estimatePromptTokens(body: String): Int = (body.length + 3) / 4

/** A saved prompt with the same text (ignoring spacing and capitals), or null. [excludeId] skips the one being edited. */
fun findDuplicatePrompt(list: List<PromptCard>, body: String, excludeId: Long? = null): PromptCard? {
    fun norm(s: String) = s.trim().replace(Regex("\\s+"), " ").lowercase()
    val wanted = norm(body)
    if (wanted.isEmpty()) return null
    return list.firstOrNull { it.id != excludeId && norm(it.body) == wanted }
}

/** "Never copied", "Copied just now", "Copied 5m ago", "3h ago", "2d ago". */
fun promptLastUsedLabel(lastUsed: Long, now: Long): String {
    if (lastUsed <= 0L) return "Never copied"
    val mins = ((now - lastUsed) / 60_000L).coerceAtLeast(0L)
    return when {
        mins < 1 -> "Copied just now"
        mins < 60 -> "Copied ${mins}m ago"
        mins < 60 * 24 -> "Copied ${mins / 60}h ago"
        else -> "Copied ${mins / (60 * 24)}d ago"
    }
}

fun promptsToJson(list: List<PromptCard>): String {
    val out = JSONArray()
    list.forEach {
        out.put(
            JSONObject()
                .put("id", it.id)
                .put("title", it.title)
                .put("body", it.body)
                .put("pinned", it.pinned)
                .put("at", it.createdAt)
                .put("tags", JSONArray(it.tags))
                .put("archived", it.archived)
                .put("uses", it.uses)
                .put("last", it.lastUsed)
                .put("name", it.name)
                .put("pack", it.pack)
        )
    }
    return out.toString()
}

fun promptsFromJson(raw: String): List<PromptCard> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        val out = ArrayList<PromptCard>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val body = o.optString("body")
            if (body.isBlank()) continue
            val tagArr = o.optJSONArray("tags")
            val tags = ArrayList<String>()
            if (tagArr != null) for (t in 0 until tagArr.length()) {
                val tag = normalizeTag(tagArr.optString(t))
                if (tag.isNotEmpty() && tag !in tags) tags.add(tag)
            }
            out.add(
                PromptCard(
                    id = o.optLong("id", (i + 1).toLong()),
                    title = o.optString("title"),
                    body = body,
                    pinned = o.optBoolean("pinned", false),
                    createdAt = o.optLong("at", 0L),
                    tags = tags.take(PROMPT_TAGS_PER_CARD),
                    archived = o.optBoolean("archived", false),
                    uses = o.optInt("uses", 0).coerceAtLeast(0),
                    lastUsed = o.optLong("last", 0L),
                    name = o.optString("name").ifBlank { promptNameFrom(body) },
                    pack = o.optString("pack")
                )
            )
        }
        out.toList()
    }.getOrDefault(emptyList())
}

/** Plain text on the clipboard right now, or "" when it is empty or not text. */
fun readClipboardText(context: Context): String {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return ""
    val clip = cm.primaryClip ?: return ""
    if (clip.itemCount == 0) return ""
    return runCatching { clip.getItemAt(0).coerceToText(context)?.toString().orEmpty() }.getOrDefault("")
}

/** Copies the full prompt (not the preview). Not marked sensitive, so the system shows its "Copied" preview. */
fun copyPrompt(context: Context, text: String): Boolean {
    if (text.isBlank()) return false
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return false
    return runCatching { cm.setPrimaryClip(android.content.ClipData.newPlainText("Prompt", text)) }.isSuccess
}

private val NavBarClearance = 110.dp
private const val COPIED_MS = 1600L

// ---------------------------------------------------------------------------------------------
// Screen
// ---------------------------------------------------------------------------------------------

@Composable
fun PromptBoardScreen(
    prompts: List<PromptCard>,
    vm: MainViewModel,
    onNew: (prefill: String) -> Unit,
    onEdit: (Long) -> Unit,
    onToast: (String) -> Unit
) {
    // The writer button floats above the whole board; it is its own composable so typing never recomposes the list.
    Box(Modifier.fillMaxSize()) {
        PromptBoardContent(prompts, vm, onNew, onEdit, onToast)
    }
}

@Composable
private fun PromptBoardContent(
    prompts: List<PromptCard>,
    vm: MainViewModel,
    onNew: (prefill: String) -> Unit,
    onEdit: (Long) -> Unit,
    onToast: (String) -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val haptic = rememberHaptic()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(PROMPT_FILTER_ALL) }
    var compact by rememberSaveable { mutableStateOf(false) }
    var showArchive by rememberSaveable { mutableStateOf(false) }
    var copiedId by remember { mutableStateOf<Long?>(null) }
    var actionsId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectMode by remember { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<Long>() }
    var sortMenu by remember { mutableStateOf(false) }
    var tagSheet by remember { mutableStateOf(false) }
    var fillFor by remember { mutableStateOf<PromptCard?>(null) }
    var showTokenInfo by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showPacks by remember { mutableStateOf(false) }
    var removePackId by remember { mutableStateOf<String?>(null) }
    var removeAllPacks by remember { mutableStateOf(false) }
    var deleteCard by remember { mutableStateOf<PromptCard?>(null) }
    var showBannerDialog by remember { mutableStateOf(false) }
    val bannerPrefs = remember { Prefs(context) }
    var bannerHidden by remember { mutableStateOf(bannerPrefs.packBannerHidden) }

    val sorts = PromptSort.values()
    val sort by vm.promptSort.collectAsState()
    val newPromptId by vm.newPromptId.collectAsState()
    var highlightedPromptId by remember { mutableStateOf<Long?>(null) }
    val promptListState = rememberLazyListState()
    val tags = remember(prompts) { allPromptTags(prompts) }
    val visible = remember(prompts, query, filter, sort, showArchive) { organizePrompts(prompts, query, filter, sort, showArchive) }
    val boardCount = prompts.count { !it.archived && it.pack.isEmpty() }
    val installedPacks = remember(prompts) { PROMPT_PACKS.map { it.id }.filter { id -> prompts.any { it.pack == id } } }
    val archivedCount = prompts.count { it.archived }
    // Bumped each time the person archives something from the board: the Archive pill plays one short pulse.
    var archivePulse by remember { mutableStateOf(0) }
    fun archivePrompts(ids: Set<Long>, archived: Boolean) {
        vm.setPromptsArchived(ids, archived)
        if (archived) archivePulse++
    }
    val nowMs = remember(prompts) { System.currentTimeMillis() }

    // A successful new save inserts at the top of the data set. Bring that exact card into view,
    // then let its own row play the short accent-colour pulse. Edits never emit this event.
    LaunchedEffect(newPromptId, visible) {
        val id = newPromptId ?: return@LaunchedEffect
        val index = visible.indexOfFirst { it.id == id }
        if (index >= 0) {
            promptListState.animateScrollToItem(index)
            highlightedPromptId = id
            delay(3_000)
            if (highlightedPromptId == id) highlightedPromptId = null
            vm.clearNewPromptEvent(id)
        }
    }

    fun exitSelect() { selectMode = false; picked.clear() }
    fun doCopy(card: PromptCard, text: String) {
        if (copyPrompt(context, text)) {
            haptic(Haptic.CONFIRM)
            copiedId = card.id
            vm.recordPromptCopy(card.id)
        } else onToast("Couldn't copy that prompt")
    }
    fun startCopy(card: PromptCard) {
        if (promptVariables(card.body).isEmpty()) doCopy(card, card.body) else fillFor = card
    }

    LaunchedEffect(copiedId) {
        if (copiedId != null) {
            delay(COPIED_MS)
            copiedId = null
        }
    }
    // A card that was deleted must not leave its action row open for the next card with that id.
    LaunchedEffect(prompts) {
        if (actionsId != null && prompts.none { it.id == actionsId }) actionsId = null
        picked.removeAll { id -> prompts.none { it.id == id } }
    }
    // A tag chip or the archive view that has nothing left in it falls back to the full board.
    LaunchedEffect(tags, installedPacks) {
        if (filter.startsWith(PROMPT_FILTER_PACK)) {
            if (filter.removePrefix(PROMPT_FILTER_PACK) !in installedPacks) filter = PROMPT_FILTER_ALL
        } else if (filter != PROMPT_FILTER_ALL && filter != PROMPT_FILTER_PINNED && filter !in tags) filter = PROMPT_FILTER_ALL
    }
    LaunchedEffect(archivedCount) { if (archivedCount == 0 && showArchive) { showArchive = false; exitSelect() } }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val focusManager = LocalFocusManager.current
    Column(
        Modifier
            .fillMaxSize()
            .background(p.bg)
            // Tapping empty space closes the search bar (cards and buttons consume their own taps).
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
            .padding(top = topInset + 6.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 4.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Prompt board", fontSize = 28.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp, color = p.text, lineHeight = 36.sp, style = androidx.compose.material3.LocalTextStyle.current.copy(lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.None)),
                    modifier = Modifier.weight(1f)
                )
                PromptInfoButton { showInfo = true }
            }
            Text(
                "Your prompts, written once and ready to copy", fontSize = 12.sp, color = p.sub,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (prompts.isEmpty()) {
            LedgerEmptyState(
                title = "No prompts yet",
                subtitle = "Copy a prompt in your AI app, tap Paste, and it stays here",
                icon = {
                    androidx.compose.material3.Icon(
                        Icons.Outlined.Description, contentDescription = null,
                        tint = p.sub, modifier = Modifier.size(28.dp)
                    )
                },
                action = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FilledButton("Paste a prompt", { onNew(readClipboardText(context)) }, Modifier.width(190.dp), fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier.clip(CircleShape).clickable { showPacks = true }
                                .height(44.dp).padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Browse prompt packs", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.accent)
                        }
                    }
                }
            )
        } else {
            // Search
            var searchFocused by remember { mutableStateOf(false) }
            // Back closes the focused search first, instead of leaving the tab.
            BackHandler(enabled = searchFocused) { focusManager.clearFocus() }
            Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                LedgerSearchBar(
                    query = query,
                    onQuery = { query = it.take(80) },
                    focused = searchFocused,
                    onFocus = { searchFocused = it },
                    onSubmit = { focusManager.clearFocus() },
                    placeholder = "Search prompts"
                )
            }
            // Sort, density, archive, select
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    ToolChip("Sort: ${sort.label} \u25BE", sort != DEFAULT_PROMPT_SORT) { sortMenu = true }
                    if (sortMenu) {
                        PopupMenuCard(onDismiss = { sortMenu = false }, offsetY = 40.dp) {
                            sorts.forEach { s ->
                                val icon = when (s) {
                                    PromptSort.NEWEST -> MenuIcon.Newest
                                    PromptSort.RECENT -> MenuIcon.Clock
                                    PromptSort.MOST -> MenuIcon.MostUsed
                                    PromptSort.AZ -> MenuIcon.Alpha
                                    PromptSort.CUSTOM -> MenuIcon.Custom
                                }
                                PopupMenuItem(s.label, selected = s == sort, icon = icon) { vm.setPromptSort(s); sortMenu = false }
                            }
                        }
                    }
                }
                ToolChip(if (compact) "Compact: on" else "Compact", compact) { compact = !compact }
                if (archivedCount > 0) {
                    ToolChip(if (showArchive) "Back to board" else "Archive \u00B7 $archivedCount", showArchive, Icons.Outlined.Archive, pulseKey = archivePulse) {
                        showArchive = !showArchive; exitSelect(); actionsId = null
                    }
                }
                ToolChip(if (selectMode) "Done" else "Select", selectMode) {
                    if (selectMode) exitSelect() else { selectMode = true; actionsId = null }
                }
                ToolChip("Packs") { showPacks = true }
            }
            // Until the first pack is installed, a banner points to the ready-made prompts
            if (installedPacks.isEmpty() && !bannerHidden && !PackBannerSession.hidden && !selectMode && !showArchive && query.isBlank()) {
                PromptPackBanner(
                    Modifier.padding(horizontal = 14.dp).padding(bottom = 10.dp),
                    onDismiss = { haptic(Haptic.SELECT); showBannerDialog = true }
                ) { haptic(Haptic.SELECT); showPacks = true }
            }
            // Tag filter chips
            if (!showArchive && (tags.isNotEmpty() || installedPacks.isNotEmpty() || prompts.any { it.pinned })) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    items(listOf(PROMPT_FILTER_ALL, PROMPT_FILTER_PINNED) + tags + installedPacks.map { PROMPT_FILTER_PACK + it }, key = { "f$it" }) { f ->
                        if (f.startsWith(PROMPT_FILTER_PACK)) {
                            val id = f.removePrefix(PROMPT_FILTER_PACK)
                            val n = prompts.count { it.pack == id && !it.archived }
                            PackPill("${promptPackById(id)?.name ?: id} \u00B7 $n", filter == f, { filter = f }, { removePackId = id })
                        } else {
                            val all = if (installedPacks.isEmpty()) "All" else "My prompts"
                            val label = when (f) { PROMPT_FILTER_ALL -> all; PROMPT_FILTER_PINNED -> "Pinned"; else -> "#$f" }
                            TagPill(label, filter == f) { filter = f }
                        }
                    }
                }
            }
            // Bulk bar (select mode)
            if (selectMode) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (picked.isEmpty()) "Tap prompts to select them" else "${picked.size} selected",
                            color = p.sub, fontSize = 13.sp, modifier = Modifier.weight(1f)
                        )
                        ToolChip("Select all") { picked.clear(); picked.addAll(visible.map { it.id }) }
                    }
                    if (picked.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!showArchive) {
                                ActionChip("Pin", Icons.Outlined.PushPin, p.text, Modifier.weight(1f)) {
                                    vm.pinPrompts(picked.toSet()); exitSelect()
                                }
                                ActionChip("Tag", Icons.Outlined.LocalOffer, p.text, Modifier.weight(1f)) { tagSheet = true }
                            }
                            ActionChip(
                                if (showArchive) "Restore" else "Archive",
                                if (showArchive) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                p.text, Modifier.weight(1f)
                            ) { archivePrompts(picked.toSet(), !showArchive); exitSelect() }
                            ActionChip("Delete", Icons.Outlined.Delete, p.red, Modifier.weight(1f)) {
                                vm.deletePrompts(picked.toSet()); exitSelect()
                            }
                        }
                    }
                }
            }

            if (visible.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val ownEmpty = query.isBlank() && filter == PROMPT_FILTER_ALL && !showArchive
                    Text(if (ownEmpty) "No prompts of your own yet" else "No prompts match", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                    if (ownEmpty) {
                        Text(
                            "Open a pack pill above to use the ready-made prompts, or paste your own.",
                            fontSize = 13.sp, color = p.sub, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        PrismCheckInButton("Paste a prompt", { onNew(readClipboardText(context)) }, Modifier.width(190.dp), arrow = false)
                    } else if (query.isNotBlank() || filter != PROMPT_FILTER_ALL) {
                        Spacer(Modifier.height(12.dp))
                        PrismCheckInButton("Clear search and filters", { query = ""; filter = PROMPT_FILTER_ALL }, Modifier.width(240.dp), arrow = false)
                    }
                }
            } else {
                LazyColumn(
                    state = promptListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottomInset + NavBarClearance),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)
                ) {
                    items(visible, key = { it.id }) { card ->
                        SwipeActionRow(
                            enabled = !selectMode && actionsId != card.id,
                            archiveLabel = if (showArchive) "Restore" else "Archive",
                            archiveIcon = if (showArchive) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                            archiveColor = if (showArchive) p.green else p.orange,
                            onArchive = { actionsId = null; archivePrompts(setOf(card.id), !card.archived) },
                            onDelete = { actionsId = null; deleteCard = card }
                        ) {
                        PromptRow(
                            card = card,
                            compact = compact,
                            nowMs = nowMs,
                            selectMode = selectMode,
                            picked = card.id in picked,
                            copied = copiedId == card.id,
                            highlighted = highlightedPromptId == card.id,
                            showActions = actionsId == card.id && !selectMode,
                            inArchive = showArchive,
                            onCopy = { startCopy(card) },
                            onPick = { if (card.id in picked) picked.remove(card.id) else picked.add(card.id) },
                            onLongPress = { if (!selectMode) actionsId = if (actionsId == card.id) null else card.id },
                            onTogglePin = { vm.togglePromptPin(card.id); actionsId = null },
                            onEdit = { actionsId = null; onEdit(card.id) },
                            onDuplicate = { actionsId = null; vm.duplicatePrompt(card.id) },
                            onArchive = { actionsId = null; archivePrompts(setOf(card.id), !card.archived) },
                            onDelete = { actionsId = null; deleteCard = card }
                        )
                        }
                    }
                    item(key = "hint") {
                        Text(
                            "Tap Copy, switch to the AI app, paste. Long-press a card for more, swipe right to archive, swipe left to delete. Write {{name}} in a prompt to fill in a value each time you copy it.",
                            color = p.faint, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                        TokenInfoLink(Modifier.fillMaxWidth()) { showTokenInfo = true }
                    }
                }
            }
        }
    }

    if (showTokenInfo) TokenInfoDialog { showTokenInfo = false }
    if (showInfo) PromptInfoDialog(onBrowsePacks = { showInfo = false; showPacks = true }, onDismiss = { showInfo = false })
    if (showBannerDialog) {
        PromptPackBannerDialog(
            onHideForNow = { PackBannerSession.hidden = true; showBannerDialog = false },
            onDontShowAgain = { bannerPrefs.packBannerHidden = true; bannerHidden = true; showBannerDialog = false },
            onDismiss = { showBannerDialog = false }
        )
    }
    if (showPacks) PromptPacksSheet(
        prompts,
        onInstall = { vm.installPromptPack(it) },
        onRemove = { removePackId = it },
        onInstallAll = { vm.installAllPromptPacks() },
        onRemoveAll = { removeAllPacks = true },
        onDismiss = { showPacks = false }
    )
    deleteCard?.let { card ->
        ConfirmDialog(
            title = "Delete this prompt?",
            message = "\"${card.label().ifBlank { "This prompt" }}\" will be removed from the board. You can undo right after.",
            confirmLabel = "Delete",
            onConfirm = { vm.deletePrompt(card.id); deleteCard = null },
            onDismiss = { deleteCard = null }
        )
    }
    if (removeAllPacks) {
        ConfirmDialog(
            title = "Remove all packs?",
            message = "Deletes every pack's prompts from the board. Prompts you edited or wrote yourself stay.",
            confirmLabel = "Remove all",
            onConfirm = { vm.removeAllPromptPacks(); removeAllPacks = false },
            onDismiss = { removeAllPacks = false }
        )
    }
    removePackId?.let { id ->
        ConfirmDialog(
            title = "Remove ${promptPackById(id)?.name ?: "pack"}?",
            message = "Deletes the pack's prompts from the board. Prompts you edited or wrote yourself stay.",
            confirmLabel = "Remove",
            onConfirm = { vm.removePromptPack(id); removePackId = null },
            onDismiss = { removePackId = null }
        )
    }

    fillFor?.let { card ->
        PromptFillSheet(card, onDismiss = { fillFor = null }) { text -> doCopy(card, text) }
    }
    if (tagSheet) {
        PromptTagSheet(picked.size, tags, onDismiss = { tagSheet = false }) { tag ->
            vm.tagPrompts(picked.toSet(), tag); exitSelect()
        }
    }
}

@Composable
private fun ToolChip(label: String, selected: Boolean = false, icon: ImageVector? = null, pulseKey: Int = 0, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    val accent = packAccent(p)
    // One short pulse (two beats) each time [pulseKey] goes up. Reduced motion: colour only, no growing.
    val pulse = remember { Animatable(0f) }
    val calm = rememberReducedMotion()
    LaunchedEffect(pulseKey) {
        if (pulseKey > 0) {
            repeat(2) {
                pulse.animateTo(1f, pTween(260))
                pulse.animateTo(0f, pTween(380))
            }
        }
    }
    // Selected is shown by the text colour alone: same fill as the other pills, no rim (matches Ledger / Accounts).
    val fg = lerp(if (selected) accent else p.sub, accent, pulse.value)
    Row(
        Modifier
            .graphicsLayer {
                val scale = if (calm) 1f else 1f + 0.08f * pulse.value
                scaleX = scale; scaleY = scale
            }
            .clip(shape)
            .deepSlotKey(p)
            .background(accent.copy(alpha = 0.22f * pulse.value))
            .hairlineBorder(shape, color = accent.copy(alpha = 0.7f * pulse.value))
            .pressable(Role.Button, onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(label, color = fg, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, style = engravedStyle(p))
    }
}

@Composable
private fun TagPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    val fg = if (selected) packAccent(p) else p.sub
    Text(
        label, color = fg, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1,
        style = engravedStyle(p),
        modifier = Modifier
            .clip(shape)
            .deepSlotKey(p)
            .pressable(Role.Button, onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PromptRow(
    card: PromptCard,
    compact: Boolean,
    nowMs: Long,
    selectMode: Boolean,
    picked: Boolean,
    copied: Boolean,
    highlighted: Boolean,
    showActions: Boolean,
    inArchive: Boolean,
    onCopy: () -> Unit,
    onPick: () -> Unit,
    onLongPress: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val shape = RoundedCornerShape(24.dp)
    val source = remember { MutableInteractionSource() }
    var expanded by remember { mutableStateOf(false) }
    val pinLabel = if (p.dark) lerp(p.accent, Color.White, 0.45f) else p.accent
    val tokens = rememberPromptTokens(card.body)
    // Every card has the same layout. A prompt with no title shows its first words in the title spot,
    // in exactly the title style, with the usual dim preview underneath.
    val heading = card.label().ifBlank { promptNameFrom(card.body) }
    val showBody = !compact || expanded
    val vars = remember(card.body) { promptVariables(card.body) }
    val flash = remember { Animatable(0f) }
    val calm = rememberReducedMotion()
    LaunchedEffect(highlighted) {
        if (highlighted) {
            if (calm) {
                flash.animateTo(0.18f, pTween(200))
                delay(1_800)
                flash.animateTo(0f, pTween(400))
            } else {
                repeat(4) {
                    flash.animateTo(0.22f, pTween(320))
                    flash.animateTo(0f, pTween(320))
                }
            }
        } else {
            flash.snapTo(0f)
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clip(shape)
            .background(p.level1)
            .background(if (card.pinned) p.accent.copy(alpha = 0.07f) else Color.Transparent)
            .background(p.accent.copy(alpha = flash.value))
            .then(
                if (picked) Modifier.border(2.dp, p.accent, shape)
                else if (card.pinned) Modifier.border(1.dp, p.accent.copy(alpha = 0.65f), shape)
                else Modifier.hairlineBorder(shape)
            )
            .combinedClickable(
                interactionSource = source,
                indication = null,
                onClick = { haptic(Haptic.TICK); if (selectMode) { onPick() } else { expanded = !expanded } },
                onLongClick = { haptic(Haptic.CONFIRM); onLongPress() }
            )
            .padding(horizontal = 14.dp, vertical = if (compact) 10.dp else 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selectMode) {
                Box(
                    Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (picked) p.accent else Color.Transparent)
                        .border(1.5.dp, if (picked) p.accent else p.faint, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (picked) Icon(Icons.Outlined.Check, null, tint = p.onAccent, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                if (card.pinned && !compact) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.PushPin, null, tint = pinLabel, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("PINNED", color = pinLabel, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.1.sp)
                    }
                    Spacer(Modifier.height(2.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (card.pinned && compact) {
                        Icon(Icons.Outlined.PushPin, null, tint = pinLabel, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        heading,
                        color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (showBody) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        card.body,
                        color = p.sub, fontSize = 13.sp, lineHeight = 18.sp,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!compact) {
                    if (card.tags.isNotEmpty() || vars.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            (card.tags.map { "#$it" } + if (vars.isNotEmpty()) listOf("{ } ${vars.size} variable${if (vars.size == 1) "" else "s"}") else emptyList())
                                .joinToString("   "),
                            color = pinLabel, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            // Compact cards have no footer line, so their button stays beside the title.
            if (!selectMode && compact) {
                Spacer(Modifier.width(12.dp))
                CopyButton(copied = copied, pinned = card.pinned, description = "Copy ${card.label().ifBlank { "prompt" }}", onClick = onCopy)
            }
        }
        if (!compact) {
            // Full-width text above; the stats and the Copy pill share one line underneath.
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().padding(start = if (selectMode) 36.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Used ${card.uses}\u00D7  \u00B7  ${promptLastUsedLabel(card.lastUsed, nowMs)}  \u00B7  \u2248$tokens tokens",
                    color = p.faint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!selectMode) {
                    Spacer(Modifier.width(8.dp))
                    CopyButton(copied = copied, pinned = card.pinned, description = "Copy ${card.label().ifBlank { "prompt" }}", onClick = onCopy)
                }
            }
        }
        if (showActions) {
            // One joined tray (same style as the expanded account cards): icon over a small caption per cell.
            Spacer(Modifier.height(12.dp))
            SegRow(height = 58.dp) {
                if (!inArchive) {
                    PromptTrayCell(if (card.pinned) "Unpin" else "Pin", Icons.Outlined.PushPin, p.text, Modifier.weight(1f), onTogglePin)
                    SegDivider()
                }
                PromptTrayCell("Edit", Icons.Outlined.Edit, p.text, Modifier.weight(1f), onEdit)
                SegDivider()
                PromptTrayCell("Duplicate", Icons.Outlined.FileCopy, p.text, Modifier.weight(1.25f), onDuplicate)
                SegDivider()
                PromptTrayCell(
                    if (inArchive) "Restore" else "Archive",
                    if (inArchive) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                    p.text, Modifier.weight(1.1f), onArchive
                )
                SegDivider()
                PromptTrayCell("Delete", Icons.Outlined.Delete, p.red, Modifier.weight(1f), onDelete)
            }
        }
    }
}

/** Fraction of the card width a swipe must pass before releasing performs the action. */
private const val SWIPE_ACTION_FRACTION = 0.32f

/**
 * Swipe a prompt card: right = archive (restore in the archive), left = delete. The colour and label are
 * revealed behind the card while dragging; past the threshold the label turns into "Release to ..." and the
 * colour goes solid, so the person sees what letting go will do. Letting go earlier snaps the card back.
 * Both actions already offer Undo in the toast.
 */
@Composable
private fun SwipeActionRow(
    enabled: Boolean,
    archiveLabel: String,
    archiveIcon: ImageVector,
    archiveColor: Color,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable () -> Unit
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var widthPx by remember { mutableStateOf(0) }
    val threshold = widthPx * SWIPE_ACTION_FRACTION
    val armed = widthPx > 0 && abs(offset.value) >= threshold
    LaunchedEffect(armed) { if (armed) haptic(Haptic.SELECT) }
    val strength by animateFloatAsState(if (armed) 1f else 0.55f, pTween(120), label = "swipeStrength")
    val shape = RoundedCornerShape(24.dp)

    Box(Modifier.fillMaxWidth().onSizeChanged { widthPx = it.width }) {
        val x = offset.value
        if (x != 0f) {
            val right = x > 0f
            val color = if (right) archiveColor else p.red
            Box(
                Modifier.matchParentSize().clip(shape).background(color.copy(alpha = strength)),
                contentAlignment = if (right) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Row(
                    Modifier.padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val label = if (right) archiveLabel else "Delete"
                    val icon = if (right) archiveIcon else Icons.Outlined.Delete
                    if (right) Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
                    Text(
                        if (armed) "Release to ${label.lowercase()}" else label,
                        color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    if (!right) Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val w = size.width.toFloat()
                            val v = offset.value
                            if (v < 0f && abs(v) >= w * SWIPE_ACTION_FRACTION) {
                                // Delete asks first: the card springs back while the confirmation is up.
                                onDelete()
                                scope.launch { offset.animateTo(0f, pTween(200)) }
                            } else if (abs(v) >= w * SWIPE_ACTION_FRACTION) {
                                scope.launch {
                                    offset.animateTo(if (v > 0f) w else -w, pTween(180))
                                    onArchive()
                                    // Normally the card is gone by now; if not, bring it back.
                                    delay(700)
                                    offset.animateTo(0f, pTween(200))
                                }
                            } else scope.launch { offset.animateTo(0f, pTween(200)) }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f, pTween(200)) } },
                        onHorizontalDrag = { change, dx ->
                            change.consume()
                            val w = size.width.toFloat()
                            scope.launch { offset.snapTo((offset.value + dx).coerceIn(-w, w)) }
                        }
                    )
                }
        ) { content() }
    }
}

/** One cell of a card's long-press tray: a full-height tap target with the icon above a small label. */
@Composable
private fun RowScope.PromptTrayCell(label: String, icon: ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) {
    val buzz = rememberHaptic()
    Box(
        modifier
            .fillMaxHeight()
            .pressable(Role.Button) { buzz(Haptic.SELECT); onClick() }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
            Text(
                label, color = color, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }
}

@Composable
private fun CopyButton(copied: Boolean, pinned: Boolean, description: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = AppPillShape
    val accentLabel = if (p.dark) lerp(p.accent, Color.White, 0.45f) else p.accent
    val fg = when {
        copied -> p.green
        pinned -> accentLabel
        else -> p.text
    }
    Row(
        Modifier
            .widthIn(min = 84.dp)
            .height(34.dp)
            .clip(shape)
            .deepSlotKey(p)
            .semantics { contentDescription = description }
            .pressable(Role.Button, onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(12.dp))
        Icon(if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy, null, tint = fg, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (copied) "Copied" else "Copy", color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = engravedStyle(p))
        Spacer(Modifier.width(12.dp))
    }
}

@Composable
private fun ActionChip(
    label: String, icon: ImageVector, tint: Color, modifier: Modifier, description: String? = null, onClick: () -> Unit
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .height(50.dp)
            .clip(shape)
            .background(p.segment)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .pressable(Role.Button, onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
        if (label.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(label, color = tint, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Sheets: fill in {{variables}} before copying, tag several prompts at once
// ---------------------------------------------------------------------------------------------

@Composable
internal fun PromptFillSheet(card: PromptCard, onDismiss: () -> Unit, onCopy: (String) -> Unit) {
    AppSheet(onDismiss = onDismiss) { close ->
        val p = LocalPalette.current
        val names = remember(card.id) { promptVariables(card.body) }
        val values = remember(card.id) { mutableStateMapOf<String, String>() }
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Text("Fill in values", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                "Used only for this copy. The saved prompt stays as it is. Empty ones stay as {{name}}.",
                color = p.sub, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
            )
            names.forEach { name ->
                IosField(
                    values[name].orEmpty(), { values[name] = it.take(PROMPT_BODY_MAX) }, name,
                    Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    singleLine = false, capitalization = KeyboardCapitalization.None
                )
            }
            Spacer(Modifier.height(4.dp))
            FilledButton(
                "Copy filled prompt",
                { onCopy(fillPrompt(card.body, values.toMap())); close() },
                Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun PromptTagSheet(count: Int, existing: List<String>, onDismiss: () -> Unit, onApply: (String) -> Unit) {
    AppSheet(onDismiss = onDismiss) { close ->
        val p = LocalPalette.current
        var tag by remember { mutableStateOf("") }
        val clean = normalizeTag(tag)
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text(
                "Tag $count prompt${if (count == 1) "" else "s"}",
                color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            IosField(
                tag, { tag = it.take(PROMPT_TAG_MAX) }, "Tag name",
                Modifier.fillMaxWidth(), capitalization = KeyboardCapitalization.None
            )
            if (existing.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(existing, key = { it }) { t -> TagPill("#$t", clean == t) { tag = t } }
                }
            }
            Spacer(Modifier.height(14.dp))
            FilledButton("Add tag", { onApply(clean); close() }, Modifier.fillMaxWidth(), enabled = clean.isNotEmpty())
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Editor sheet (new prompt from the clipboard, or edit an existing one)
// ---------------------------------------------------------------------------------------------

@Composable
fun PromptEditorSheet(id: Long?, prefill: String, vm: MainViewModel, onDismiss: () -> Unit) {
    // A bottom sheet, like the Prompt writer: a full-width notepad page that opens from the bottom.
    AppSheet(onDismiss = onDismiss) { close ->
        val p = LocalPalette.current
        val prompts by vm.prompts.collectAsState()
        val existing = remember(id) { id?.let { wanted -> vm.prompts.value.firstOrNull { it.id == wanted } } }
        // One box: the first line is the title, the rest is the prompt.
        var tfv by remember {
            val initial = joinPromptTitle(existing?.title.orEmpty(), existing?.body ?: prefill)
            mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(initial, androidx.compose.ui.text.TextRange(initial.length)))
        }
        val text = tfv.text
        val (title, body) = splitPromptTitle(text)
        val gone = id != null && prompts.none { it.id == id }
        // Tags are no longer typed here; an edited card keeps the tags it already has.
        val tagList = existing?.tags.orEmpty()
        val vars = promptVariables(body)
        val bodyTokens = rememberPromptTokens(body, settleMs = 250L)
        var showTokenInfo by remember { mutableStateOf(false) }
        // The Prompt writer's edit tools (undo, redo, clear, variable, paste) and Copy, on the same text box.
        val context = LocalContext.current
        val haptic = rememberHaptic()
        val history = remember { DraftHistory() }
        var historyTick by remember { mutableStateOf(0) }
        var lastEdit by remember { mutableStateOf(0L) }
        var copied by remember { mutableStateOf(false) }
        var notice by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
        LaunchedEffect(notice) { if (notice != null) { delay(2500); notice = null } }
        // Every change that is not plain typing goes through here, so undo can step back over it.
        fun replaceText(nv: androidx.compose.ui.text.input.TextFieldValue) {
            if (nv.text != tfv.text) history.record(tfv.text)
            lastEdit = 0L
            historyTick++
            tfv = nv
        }
        fun onType(raw: androidx.compose.ui.text.input.TextFieldValue) {
            val nv = if (raw.text.length > PROMPT_BODY_MAX) {
                val cut = raw.text.take(PROMPT_BODY_MAX)
                raw.copy(
                    text = cut,
                    selection = androidx.compose.ui.text.TextRange(minOf(raw.selection.start, cut.length), minOf(raw.selection.end, cut.length))
                )
            } else raw
            if (nv.text != tfv.text) {
                val now = android.os.SystemClock.uptimeMillis()
                // Typing is grouped: one undo step per pause of about a second.
                if (now - lastEdit > 800L) { history.record(tfv.text); historyTick++ }
                lastEdit = now
            }
            tfv = nv
        }
        fun insertVariable() {
            val w = PromptWriter.insertVariable(WriterText(tfv.text, tfv.selection.start, tfv.selection.end))
            if (w.text == tfv.text && w.start == tfv.selection.start && w.end == tfv.selection.end) {
                haptic(Haptic.ERROR); notice = "No room left for that"; return
            }
            replaceText(androidx.compose.ui.text.input.TextFieldValue(w.text, androidx.compose.ui.text.TextRange(w.start, w.end)))
            haptic(Haptic.SELECT)
        }
        // Paste goes in at the cursor (or over the selection), up to the length limit.
        fun pasteClipboard() {
            val clip = readClipboardText(context)
            if (clip.isBlank()) { haptic(Haptic.ERROR); notice = "Clipboard is empty"; return }
            val t = tfv.text
            val s = minOf(tfv.selection.start, tfv.selection.end)
            val e = maxOf(tfv.selection.start, tfv.selection.end)
            val room = PROMPT_BODY_MAX - (t.length - (e - s))
            if (room <= 0) { haptic(Haptic.ERROR); notice = "No room left for that"; return }
            val ins = clip.take(room)
            replaceText(androidx.compose.ui.text.input.TextFieldValue(t.substring(0, s) + ins + t.substring(e), androidx.compose.ui.text.TextRange(s + ins.length)))
            haptic(Haptic.SELECT)
        }
        val dup = findDuplicatePrompt(prompts, body, id)
        // Tapping Save once on a repeated prompt only warns; the same tap again saves it anyway.
        var dupAcknowledged by remember(body) { mutableStateOf(false) }
        val needsConfirm = dup != null && !dupAcknowledged
        // Laid out exactly like the Prompt writer: a fixed-height text box (typing never makes the card taller, the
        // text scrolls inside it), 300.dp at most, smaller only when the keyboard leaves less room.
        // The 252.dp the Prompt writer reserves is for its chips, tool row and counter. This card only has the title,
        // the hint line, the token link row (its space is always kept, see below), the tool row and one button row,
        // about 232.dp in all.
        val roomH = rememberSheetRoom()
        val bodyH = (roomH - 196.dp).coerceIn(140.dp, 380.dp)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 18.dp)) {
            Text(
                if (id == null) "New prompt" else "Edit prompt",
                fontSize = 13.sp, fontWeight = FontWeight.Medium, color = p.sub
            )
            Spacer(Modifier.height(10.dp))
            PromptTextBox(
                value = tfv, onValueChange = ::onType,
                height = bodyH,
                capitalization = KeyboardCapitalization.None,
                textStyle = TextStyle(fontFamily = AppFont, color = p.text, fontSize = 15.sp, lineHeight = 21.sp),
                placeholder = {
                    Column {
                        Text(
                            "Title", fontSize = PromptTitleFontSize, lineHeight = PromptTitleLineHeight, fontWeight = FontWeight.Bold, color = p.faint,
                            style = androidx.compose.ui.text.TextStyle(
                                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                                    androidx.compose.ui.text.style.LineHeightStyle.Alignment.Top,
                                    androidx.compose.ui.text.style.LineHeightStyle.Trim.None
                                )
                            )
                        )
                        if (text.isEmpty()) Text("Write or paste your prompt\u2026", fontSize = 15.sp, lineHeight = 21.sp, color = p.faint)
                    }
                },
                showPlaceholder = text.isEmpty() || text.startsWith("\n")
            )
            // One compact row under the box: the hint on the left, the token count (tap = how counts work) on the right.
            // The row keeps its height whether or not the count is shown, so typing never changes the card height.
            Row(
                Modifier.fillMaxWidth().heightIn(min = 34.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    when {
                        notice != null -> notice.orEmpty()
                        gone -> "This prompt was deleted."
                        body.isBlank() -> "Paste a prompt first."
                        else -> "First line is the title (optional)"
                    },
                    color = if (notice != null || gone || body.isBlank()) p.sub else p.faint, fontSize = 12.sp,
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (body.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(p.insetSurface)
                            .clickable { showTokenInfo = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("≈$bodyTokens tokens", color = p.sub, fontSize = 12.sp, maxLines = 1)
                        Spacer(Modifier.width(5.dp))
                        Icon(Icons.Outlined.Info, contentDescription = "How token counts work", tint = p.faint, modifier = Modifier.size(13.dp))
                    }
                }
            }
            // Edit tools, the same chips as the Prompt writer. historyTick is read so the enabled state refreshes.
            val tick = historyTick
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WriterChip("Undo", icon = WriterIcons.Undo, iconOnly = true, enabled = tick >= 0 && history.canUndo) {
                        history.undo(tfv.text)?.let {
                            tfv = androidx.compose.ui.text.input.TextFieldValue(it, androidx.compose.ui.text.TextRange(it.length)); lastEdit = 0L; historyTick++
                        }
                    }
                    WriterChip("Redo", icon = WriterIcons.Redo, iconOnly = true, enabled = tick >= 0 && history.canRedo) {
                        history.redo(tfv.text)?.let {
                            tfv = androidx.compose.ui.text.input.TextFieldValue(it, androidx.compose.ui.text.TextRange(it.length)); lastEdit = 0L; historyTick++
                        }
                    }
                    WriterChip("Clear", icon = WriterIcons.Clear, iconOnly = true, danger = true, enabled = tfv.text.isNotEmpty()) {
                        replaceText(androidx.compose.ui.text.input.TextFieldValue(""))
                    }
                }
                Spacer(Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    WriterChip("variable", icon = WriterIcons.Variable, tintOverride = p.accent, glass = true) { insertVariable() }
                    WriterChip("Paste", icon = WriterIcons.Paste, tintOverride = p.accent, glass = true) { pasteClipboard() }
                }
            }
            if (showTokenInfo) TokenInfoDialog { showTokenInfo = false }
            if (vars.isNotEmpty()) {
                Text(
                    "Fill-in values asked on copy: " + vars.joinToString(", "),
                    color = p.faint, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (needsConfirm && !gone) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Already saved as “${dup?.label()?.ifBlank { "Untitled prompt" }}”. Tap again to save it anyway.",
                    color = p.orange, fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Copy gives the prompt text without the title, like Copy on the Prompt writer.
                WriterCopyButton(
                    copied, body.isNotBlank(),
                    {
                        if (body.isBlank()) { haptic(Haptic.ERROR); notice = "Write something first" }
                        else if (copyPrompt(context, body)) { haptic(Haptic.CONFIRM); copied = true }
                        else { haptic(Haptic.ERROR); notice = "Couldn't copy that prompt" }
                    },
                    Modifier.weight(1f)
                )
                FilledButton(
                    if (needsConfirm) "Save anyway" else "Save",
                    {
                        if (needsConfirm) { dupAcknowledged = true } else { vm.savePrompt(id, title, body, tagList); close() }
                    },
                    Modifier.weight(1f),
                    enabled = body.isNotBlank() && !gone
                )
            }
        }
    }
}
