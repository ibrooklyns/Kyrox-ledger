package com.kyrox.ledger

import android.net.Uri
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.mutableStateListOf
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.util.lerp
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable

private val ReorderRowHeight = 52.dp
/** Top and bottom padding inside the account card. */
internal val CardPad = 9.dp

/** Gap between cards, on both the Accounts and Groups tabs. */
internal val CardGap = 12.dp
private val RowGap = CardGap
private val CardRadius = AppCardCorner

/** Outer corner radius of the account card (design B, "Meridian"). Groups and other cards keep [CardRadius]. */
private val AccountCardRadius = AppCardCorner

/** Width of the status-coloured bar on the group stack's left edge (the account card no longer has one). */
private val AccentBarWidth = 3.dp

/** Corner radius of the task title box inside the account card (design B). */
private val TaskBoxRadius = AppCardCorner

private val RailGutter = 10.dp
private val RailGap = 6.dp

/** "Running · N" heading above the pinned block. */
@Composable
private fun RunningHeader(count: Int) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(p.running))
        Spacer(Modifier.width(8.dp))
        Text("Running \u00B7 $count", color = p.running, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(8.dp))
        Text("newest start first", color = p.faint, fontSize = 11.sp)
    }
}

/**
 * One row of the Running block: a thin timeline gutter (line and dot) at the left, the full-width card at
 * the right. [position] is the row's place in the block (-1 = not in it, drawn as a plain card, no gutter);
 * [dotY] is where the dot sits, level with the card's avatar.
 */
@Composable
private fun RunningRail(position: Int, total: Int, dotY: Dp, content: @Composable () -> Unit) {
    if (position < 0) { content(); return }
    val p = LocalPalette.current
    val line = p.running.copy(alpha = 0.45f)
    Row(
        Modifier.fillMaxWidth().drawBehind {
            val x = RailGutter.toPx() / 2f
            val y = dotY.toPx()
            val top = if (position == 0) y else -CardGap.toPx()
            val bottom = if (position == total - 1) y else size.height + CardGap.toPx()
            if (total > 1) drawLine(line, Offset(x, top), Offset(x, bottom), strokeWidth = 2.dp.toPx())
            drawCircle(p.running, radius = RailGutter.toPx() / 2f, center = Offset(x, y))
        }
    ) {
        Spacer(Modifier.width(RailGutter + RailGap))
        Box(Modifier.weight(1f)) { content() }
    }
}

/** Profile picture with the service logo as a small round badge on a ring, bottom-right (as in the group sheet). */
@Composable
private fun AvatarWithProvider(a: Account, size: Dp, ring: Color, showBadge: Boolean) {
    val badge = size / 2
    Box(Modifier.size(size)) {
        Avatar(a.photo, size, a.email.ifBlank { a.name })
        if (showBadge) Box(
            Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp).size(badge).clip(CircleShape).background(ring),
            contentAlignment = Alignment.Center
        ) { ProviderLogo(a.provider, badge - 4.dp) }
    }
}

/** Window progress under the task: a thin bar (check-in to reset) with the start and reset times under it. */
@Composable
private fun RunningProgress(a: Account, now: Long) {
    val p = LocalPalette.current
    val span = (a.resetAt - a.lastCheckIn).coerceAtLeast(1L)
    val fraction = ((now - a.lastCheckIn).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp, end = 2.dp)) {
        // Hairline track with a small head dot at the current point.
        BoxWithConstraints(Modifier.fillMaxWidth().height(8.dp)) {
            val headSize = 8.dp
            Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)).background(p.running.copy(alpha = 0.22f)))
            Box(Modifier.align(Alignment.CenterStart).fillMaxWidth(fraction).height(2.dp).clip(RoundedCornerShape(1.dp)).background(p.running))
            Box(Modifier.align(Alignment.CenterStart).offset(x = (maxWidth - headSize) * fraction).size(headSize).clip(CircleShape).background(p.running))
        }
        Row(Modifier.fillMaxWidth().padding(top = 0.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(ledgerFlowTime(a.lastCheckIn), color = p.faint, fontSize = 10.sp, lineHeight = 13.sp)
            Text("resets " + ledgerFlowTime(a.resetAt), color = p.faint, fontSize = 10.sp, lineHeight = 13.sp)
        }
    }
}

/** A list entry: a group heading or an account row. */
private sealed interface Entry {
    data class Header(val group: String) : Entry
    data class Row(val account: Account) : Entry
    /** A folded stack of cards (flat sorts only): "available" or "waiting". */
    data class Stack(val kind: String, val members: List<Account>) : Entry
    /** Heading of the pinned "Running" block that sits above every other card. */
    data class RunHeader(val count: Int) : Entry
}

private fun entryKey(e: Entry): Any = when (e) {
    is Entry.Header -> "h:" + e.group
    is Entry.Row -> e.account.id
    is Entry.Stack -> "s:" + e.kind
    is Entry.RunHeader -> "run-header"
}

/**
 * Puts members of the same group next to each other, under a heading. Groups appear in the
 * order of their first account. In reorder mode the "No group" heading is always present so
 * accounts can be dropped out of a group.
 */
private fun entriesOf(list: List<Account>, alwaysUngrouped: Boolean): List<Entry> {
    if (list.none { it.group.isNotBlank() }) return list.map { Entry.Row(it) }
    val order = ArrayList<String>()
    if (alwaysUngrouped) order.add("")
    for (a in list) if (a.group !in order) order.add(a.group)
    val out = ArrayList<Entry>()
    for (g in order) {
        out.add(Entry.Header(g))
        for (a in list) if (a.group == g) out.add(Entry.Row(a))
    }
    return out
}

/** The saved layout: an account belongs to the heading above it. */
private fun layoutOf(entries: List<Entry>): List<Account> {
    var group = ""
    val out = ArrayList<Account>()
    for (e in entries) {
        when (e) {
            is Entry.Header -> group = e.group
            is Entry.Row -> out.add(e.account.copy(group = group))
            is Entry.Stack -> Unit
            is Entry.RunHeader -> Unit
        }
    }
    return out
}

/**
 * State of one lift-and-drag. The finger position is kept in list coordinates, so the lifted
 * card stays under the finger however the rows around it move, resize or scroll.
 */
private class DragState {
    var id by mutableStateOf<Long?>(null)
    /** True from the lift until the drop; the card is shown as a compact pill while true. */
    var lifted by mutableStateOf(false)
    var fingerY by mutableStateOf(0f)
    /** Where inside the full card the finger first touched it. */
    var touchInItem by mutableStateOf(0f)
    /** 0 = card held where it was touched, 1 = pill centred on the finger. Eases in on lift. */
    val grab = Animatable(0f)
    /** 1 = follows the finger, 0 = rests in its slot. Eases back to 0 on drop. */
    val follow = Animatable(0f)

    fun pillTop(pillPx: Float): Float = fingerY - lerp(touchInItem, pillPx / 2f, grab.value)
}

private val PillShape = RoundedCornerShape(50)

/** Room reserved on the right of each row for the drag handle in reorder mode. */
private val HandleWidth = 44.dp

@Composable
fun AccountsScreen(
    accounts: List<Account>,
    groups: List<GroupInfo>,
    groupSort: GroupSort,
    loaded: Boolean,
    now: Long,
    filter: ListFilter,
    sort: SortMode,
    reorder: Boolean,
    onOpenDetails: (Account) -> Unit,
    onCheckIn: (Account, String) -> Unit,
    onCancelCheckIn: (Account) -> Unit,
    onSetTime: (Account) -> Unit,
    onClearTimer: (Account) -> Unit,
    onHandoff: (Account) -> Unit = {},
    onMarkLimited: (Account) -> Unit = {},
    /** Where handed-off tasks have been; receivers and passers show the linked-rings icon on their task pill. */
    handoffPaths: HandoffPaths = HandoffPaths(emptyList(), emptyList()),
    onShowPath: (Account) -> Unit = {},
    onTask: (Account, String) -> Unit,
    onFinishTask: (Account, String) -> Unit = { _, _ -> },
    onAdd: () -> Unit,
    onFilter: () -> Unit,
    onSort: () -> Unit,
    onToggleReorder: () -> Unit,
    onCommitLayout: (List<Account>) -> Unit,
    onAddGroup: () -> Unit,
    onEditGroup: (String) -> Unit,
    onDeleteGroup: (String) -> Unit,
    toggles: CardTogglesState,
    demoMode: Boolean = false,
    onGroupToggle: (String, CardPart, Boolean) -> Unit,
    onUseGlobalToggles: (String) -> Unit,
    onGlobalToggle: (CardPart, Boolean) -> Unit = { _, _ -> },
    onToast: (String) -> Unit,
    cycleMinutes: Int = DEFAULT_WINDOW_MINUTES,
    pickEvents: List<PickEvent> = emptyList(),
    onUpNextCheckIn: (Account, String) -> Unit = { a, t -> onCheckIn(a, t) },
    onUpNextSwipe: (Account) -> Unit = {},
    showUpNext: Boolean = true,
    dormantDays: Int = 0,
    noTaskStrip: Boolean = true,
    passedTo: MainViewModel.PassedTo? = null,
    /** The check-in window to offer for rating on return (see pendingWindow); null = no banner. */
    pendingRating: Account? = null,
    onRateNow: (Account) -> Unit = {},
    onRateLater: (Account) -> Unit = {},
    onPassedToHandled: (MainViewModel.PassedTo) -> Unit = {}
) {
    val haptic = rememberHaptic()
    // Accounts that share a name get " · 1", " · 2" ... so two cards never look identical.
    val dupSuffix = remember(accounts) {
        accounts.groupBy { it.name.trim().lowercase() }
            .filter { it.key.isNotEmpty() && it.value.size > 1 }
            .flatMap { (_, same) -> same.mapIndexed { i, acc -> acc.id to " · ${i + 1}" } }
            .toMap()
    }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    // The account just checked in from the Up next card. It sits at the top of the list while its
    // window runs, and flashes green once (flashPending) when it lands there.
    var pinId by rememberSaveable { mutableStateOf<Long?>(null) }
    var flashPending by remember { mutableStateOf(false) }
    // The account that accepted a passed task. It stays pinned until another card is pinned, the
    // check-in is cancelled/undone, or its window ends. Its green pulse is separate: it waits in
    // pulsePinId until the card is on screen, plays the Up next flash once, then clears (the pin stays).
    var pulsePinId by rememberSaveable { mutableStateOf<Long?>(null) }
    var scrollRequest by remember { mutableStateOf(0) }
    var scrollDone by remember { mutableStateOf(0) }
    var copiedEmailId by remember { mutableStateOf<Long?>(null) }
    val context = LocalContext.current
    fun activeRepo() = LedgerRepository.active(context)
    val scope = rememberCoroutineScope()
    fun copyEmailWithFeedback(accountId: Long, email: String, toast: Boolean = false): Boolean {
        if (!copyEmail(context, email)) return false
        copiedEmailId = accountId
        if (toast) onToast("Email copied")
        return true
    }

    // Restore the card that was expanded last, once the accounts have loaded.
    LaunchedEffect(loaded) {
        if (loaded && expandedId == null) {
            val saved = withContext(Dispatchers.IO) { activeRepo().expandedState().accountId }
            if (saved != null && accounts.any { it.id == saved && it.active }) expandedId = saved
        }
    }

    // An expanded card means the account has been seen: its "ready" notification goes away
    // (also when the card is restored expanded on launch).
    LaunchedEffect(expandedId) {
        expandedId?.let { id -> withContext(Dispatchers.IO) { NotificationHelper.dismissForAccount(context, id) } }
    }

    fun toggleCard(id: Long) {
        val opening = expandedId != id
        expandedId = if (opening) id else null
        scope.launch(Dispatchers.IO) {
            activeRepo().setLastExpanded(if (opening) id else null)
        }
    }

    // Back folds the expanded card away (and remembers it as closed) before anything else.
    BackHandler(enabled = expandedId != null && !reorder) { expandedId?.let { toggleCard(it) } }

    // Group pills: null = All, blank = accounts without a group, otherwise a group name. The choice
    // survives rotation; a group that no longer exists falls back to All.
    val sections = remember(accounts, groups, groupSort) { sectionsOf(accounts, groups, groupSort) }
    var selectedGroup by rememberSaveable { mutableStateOf<String?>(null) }
    val activeSection = selectedGroup?.let { key -> sections.firstOrNull { it.name.equals(key, true) } }
    val namedGroupCount = sections.count { it.name.isNotBlank() }

    val base = applyFilter(accounts, filter, sort, now)
    val shown = if (activeSection == null) base else base.filter { it.group.equals(activeSection.name, true) }
    val activeList = shown.filter { it.active }
    val idleList = shown.filter { !it.active }
    // Running accounts leave their provider block and sit on top as one block, newest start first.
    val runningList = runningByStart(activeList, now)
    val runningIds = runningList.map { it.id }.toSet()
    val restList = activeList.filter { it.id !in runningIds }
    val filtered = !filter.isDefault
    // Under a group pill or under All the cards are a plain list: the pill is the group heading.
    // Exception: under All with the Default sort the cards run in provider blocks. The first provider's
    // name replaces the caption text; every later provider gets a separator line (same style, no logo).
    val providerRuns = activeSection == null && sort == SortMode.DEFAULT
    // With two or more services every block gets its own header, which also folds that block away.
    // With a single service there is nothing to fold, so its name stays in the caption as before.
    val multiProvider = providerRuns && activeList.map { it.provider }.distinct().size > 1
    val leadProvider = if (providerRuns && !multiProvider) activeList.firstOrNull()?.provider?.label else null
    val prefs = remember { Prefs(context) }
    var collapsedProviders by remember { mutableStateOf(prefs.collapsedProviders) }
    fun toggleProvider(label: String) {
        val folding = label !in collapsedProviders
        collapsedProviders = if (folding) collapsedProviders + label else collapsedProviders - label
        prefs.collapsedProviders = collapsedProviders
        // A card that is open inside the block being folded closes with it.
        if (folding) expandedId?.let { open ->
            if (accounts.firstOrNull { it.id == open }?.provider?.label == label) toggleCard(open)
        }
    }
    // Hidden feature: under All with any sort other than Default the list is flat. Its two stacks
    // (Ready first, On timer second) each fold and unfold on their own: tapping a stack's title or
    // front card opens only that stack. Only the "All accounts, flat list" caption works on both at
    // once. "Not in use" never folds.
    val flatMode = activeSection == null && sort != SortMode.DEFAULT
    var foldedKinds by remember { mutableStateOf(prefs.flatFoldedKinds) }
    val availableList = restList.filter { it.isReady(now) }
    val waitingList = restList.filter { it.isWaiting(now) }
    val flatStacks = flatMode && foldedKinds.isNotEmpty() && restList.isNotEmpty()
    fun saveKinds(kinds: Set<String>) {
        foldedKinds = kinds
        prefs.flatFoldedKinds = kinds
    }
    fun toggleKind(kind: String) {
        val members = if (kind == "available") availableList else waitingList
        val folding = kind !in foldedKinds
        saveKinds(if (folding) foldedKinds + kind else foldedKinds - kind)
        // An open card folds away with its own stack only.
        if (folding) expandedId?.let { open -> if (members.any { it.id == open }) toggleCard(open) }
    }
    fun toggleAllKinds() {
        val present = buildSet {
            if (availableList.isNotEmpty()) add("available")
            if (waitingList.isNotEmpty()) add("waiting")
        }
        val allFolded = present.isNotEmpty() && present.all { it in foldedKinds }
        if (allFolded) {
            saveKinds(emptySet())
        } else {
            saveKinds(present)
            expandedId?.let { open -> if (activeList.any { it.id == open }) toggleCard(open) }
        }
    }
    val baseEntries = if (flatStacks) {
        // Stacked view: the Running block is already on top, then "On timer", then "Ready".
        val out = ArrayList<Entry>()
        if (waitingList.isNotEmpty()) {
            if ("waiting" in foldedKinds) out.add(Entry.Stack("waiting", waitingList))
            else waitingList.forEach { out.add(Entry.Row(it)) }
        }
        if (availableList.isNotEmpty()) {
            if ("available" in foldedKinds) out.add(Entry.Stack("available", availableList))
            else availableList.forEach { out.add(Entry.Row(it)) }
        }
        out
    } else if (providerRuns) {
        val out = ArrayList<Entry>()
        var prev: Provider? = null
        for (a in restList) {
            if (multiProvider && a.provider != prev) out.add(Entry.Header(a.provider.label))
            prev = a.provider
            if (!(multiProvider && a.provider.label in collapsedProviders)) out.add(Entry.Row(a))
        }
        out
    } else restList.map { Entry.Row(it) }
    val pinned = pinId?.let { id -> activeList.firstOrNull { it.id == id && it.isWaiting(now) } }
    // A pinned account that is running already sits first in the Running block (newest start).
    val pinnedRest = pinned?.takeIf { it.id !in runningIds }
    val restEntries: List<Entry> = if (pinnedRest == null) baseEntries else buildList {
        add(Entry.Row(pinnedRest))
        baseEntries.forEach { e ->
            when {
                e is Entry.Row && e.account.id == pinnedRest.id -> Unit
                e is Entry.Stack -> {
                    val rest = e.members.filter { it.id != pinnedRest.id }
                    if (rest.isNotEmpty()) add(e.copy(members = rest))
                }
                else -> add(e)
            }
        }
    }

    val entries: List<Entry> =
        if (runningList.isEmpty()) restEntries
        else listOf<Entry>(Entry.RunHeader(runningList.size)) + runningList.map { Entry.Row(it) } + restEntries

    // The "Getting crowded?" tip: shown while no group exists, until it is closed with its X.
    var tipDismissed by remember { mutableStateOf(prefs.groupTipDismissed) }
    var tipClosing by remember { mutableStateOf(false) }
    val showTip = loaded && accounts.isNotEmpty() && namedGroupCount == 0 && !tipDismissed
    var pendingExport by remember { mutableStateOf("") }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            val ok = runCatching {
                val out = context.contentResolver.openOutputStream(uri) ?: error("no stream")
                out.use { it.write(pendingExport.toByteArray()) }
            }.isSuccess
            onToast(if (ok) "Exported" else "Export failed")
        }
    }
    // Same CSV writer as Settings > Export accounts (with last task / check-in), for one group.
    val onExportGroup: (String) -> Unit = { name ->
        if (LedgerRepository.isDemoActive()) {
            onToast("Not available in demo mode")
        } else {
            val members = sections.firstOrNull { it.name.equals(name, true) }?.members.orEmpty()
            if (members.isEmpty()) {
                onToast("No accounts to export")
            } else {
                pendingExport = "\uFEFF" + accountsToCsv(members, true, now)
                val file = name.replace(Regex("[\\/:*?\"<>|\\s]+"), "-").trim('-').ifEmpty { "export" }
                runCatching { exportLauncher.launch("group-$file.csv") }.onFailure { onToast("Export failed") }
            }
        }
    }

    val readyCount = accounts.count { it.isReady(now) }
    val runningCount = accounts.count { it.isRunning(now) }
    val coolingCount = accounts.count { it.isCooling(now) }
    val idleCount = accounts.count { !it.active }

    val density = LocalDensity.current
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val pillPx = with(density) { ReorderRowHeight.toPx() }
    val topEdge = with(density) { (topInset + 80.dp).toPx() }
    val bottomEdge = with(density) { (bottomInset + 110.dp).toPx() }

    val drag = remember { DragState() }
    val listState = rememberLazyListState()
    var working by remember(reorder) {
        mutableStateOf(if (reorder) entriesOf(accounts, true) else emptyList())
    }
    val workingNow by rememberUpdatedState(working)
    val commitNow by rememberUpdatedState(onCommitLayout)

    // The empty "No group" heading is only shown once something sits under it, so it does not
    // take up room until a card is dragged above the first group.
    val display = remember(working) {
        val first = working.firstOrNull()
        val hide = first is Entry.Header && first.group.isBlank() && working.getOrNull(1) !is Entry.Row
        if (hide) working.drop(1) else working
    }

    fun moveEntry(from: Int, to: Int) {
        val l = working.toMutableList()
        if (from !in l.indices || to !in l.indices) return
        val e = l.removeAt(from)
        l.add(to, e)
        working = l
        haptic(Haptic.TICK)
    }

    fun firstMovable(): Int = if (workingNow.firstOrNull() is Entry.Header) 1 else 0

    /**
     * Non-drag way to reorder (screen readers, switch access): moves one card a step up or down and
     * saves, exactly like a drop. Stepping over a group heading moves the card into that group.
     */
    fun moveBy(id: Long, delta: Int): Boolean {
        val w = working
        val idx = w.indexOfFirst { it is Entry.Row && it.account.id == id }
        val to = idx + delta
        if (idx < 0 || to < (if (w.firstOrNull() is Entry.Header) 1 else 0) || to > w.lastIndex) return false
        val before = (w[idx] as Entry.Row).account.group
        moveEntry(idx, to)
        val moved = layoutOf(working)
        commitNow(moved)
        val after = moved.firstOrNull { it.id == id }?.group ?: before
        onToast(
            when {
                !after.equals(before, true) -> "Moved to ${after.ifBlank { "No group" }}"
                delta < 0 -> "Moved up"
                else -> "Moved down"
            }
        )
        return true
    }

    /** Swaps the lifted card with a neighbour once its centre passes the neighbour's middle. */
    fun evaluate() {
        val id = drag.id ?: return
        if (!drag.lifted) return
        val items = listState.layoutInfo.visibleItemsInfo
        val me = items.firstOrNull { it.key == id } ?: return
        val center = drag.pillTop(pillPx) + me.size / 2f
        val w = workingNow
        val idx = w.indexOfFirst { it is Entry.Row && it.account.id == id }
        if (idx < 0) return
        val next = w.getOrNull(idx + 1)
        if (next != null) {
            val n = items.firstOrNull { it.key == entryKey(next) }
            if (n != null && center > n.offset + n.size / 2f) {
                moveEntry(idx, idx + 1)
                return
            }
        }
        if (idx - 1 >= firstMovable()) {
            val prev = items.firstOrNull { it.key == entryKey(w[idx - 1]) }
            if (prev != null && center < prev.offset + prev.size / 2f) moveEntry(idx, idx - 1)
        }
    }

    fun startDrag(id: Long, touchY: Float) {
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id } ?: return
        haptic(Haptic.START)
        drag.id = id
        drag.lifted = true
        drag.touchInItem = touchY
        drag.fingerY = info.offset + touchY
        scope.launch {
            drag.grab.snapTo(0f)
            drag.follow.snapTo(1f)
            drag.grab.animateTo(1f, pTween(240, easing = FastOutSlowInEasing))
        }
    }

    fun endDrag() {
        val id = drag.id ?: return
        if (!drag.lifted) return
        drag.lifted = false
        haptic(Haptic.CONFIRM)
        commitNow(layoutOf(workingNow))
        scope.launch {
            drag.follow.animateTo(0f, pTween(240, easing = FastOutSlowInEasing))
            if (drag.id == id && !drag.lifted) drag.id = null
        }
    }

    // While a card is lifted: check for swaps every frame and scroll near the top/bottom edge.
    LaunchedEffect(drag.id, drag.lifted) {
        if (drag.id == null || !drag.lifted) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val y = drag.fingerY
            val viewport = listState.layoutInfo.viewportSize.height
            val step = when {
                y > viewport - bottomEdge -> 16f
                y < topEdge -> -16f
                else -> 0f
            }
            if (step != 0f) listState.scrollBy(step)
            evaluate()
        }
    }

    // "+ N more below": accounts that are cut off at the bottom of the visible list.
    val orderedIds = remember(activeList, idleList) { (activeList + idleList).map { it.id } }
    val posById = remember(orderedIds) { orderedIds.withIndex().associate { it.value to it.index } }
    val moreBelow by remember(orderedIds, posById) {
        derivedStateOf {
            if (orderedIds.isEmpty()) return@derivedStateOf 0
            val info = listState.layoutInfo
            val limit = info.viewportSize.height - info.afterContentPadding
            var lastPos = -1
            var cutOff = false
            for (item in info.visibleItemsInfo) {
                val pos = (item.key as? Long)?.let { posById[it] } ?: continue
                if (pos > lastPos) {
                    lastPos = pos
                    cutOff = item.offset + item.size > limit + 1
                }
            }
            when {
                lastPos < 0 -> if (listState.canScrollForward) orderedIds.size else 0
                else -> orderedIds.size - lastPos - 1 + if (cutOff) 1 else 0
            }
        }
    }
    var shownMore by remember { mutableStateOf(0) }
    if (moreBelow > 0) shownMore = moreBelow
    val imeOpen = WindowInsets.ime.getBottom(density) > 0

    // First-time swipe warning is shown on the card itself while dragging, until one skip has happened.
    var skipNoticeSeen by remember(demoMode) { mutableStateOf(prefs.skipNoticeShown) }
    // Up next stands alone: only the accounts, the pick history and the window length decide it.
    // It is recomputed when those change or an account becomes ready, not on every clock tick, so
    // the card never flips by itself while the person is looking at it.
    val readyKey = accounts.filter { it.isReady(now) }.map { it.id }
    val nextPick = remember(accounts, readyKey, pickEvents, cycleMinutes, ProviderWindows.current) {
        pickNext(accounts, now, pickEvents, windowMinutesFor = { account -> windowFor(account, cycleMinutes) })
    }
    val forecastAt = remember(accounts, now) { if (nextPick == null) nextReadyAt(accounts, now) else null }
    val forecastAccount = remember(accounts, forecastAt) {
        forecastAt?.let { at -> accounts.filter { it.active && it.resetAt == at }.minByOrNull { it.position } }
    }

    val subtitle = when {
        accounts.isEmpty() -> "Nothing here yet"
        filtered -> "${shown.size} of ${accounts.size} shown · filtered"
        // While the Prism card shows the ready / running / cooling counts, the subtitle does not repeat them.
        showUpNext && (nextPick != null || forecastAccount != null) -> buildString {
            append("Track every account's reset window")
            if (idleCount > 0) append(" · $idleCount not in use")
        }
        else -> buildString {
            append("$readyCount ready")
            if (runningCount > 0) append(" · $runningCount running")
            if (coolingCount > 0) append(" · $coolingCount cooling")
            if (idleCount > 0) append(" · $idleCount not in use")
        }
    }

    // A task was passed to an account: pin that account to the top and pulse it green.
    LaunchedEffect(passedTo) {
        val event = passedTo ?: return@LaunchedEffect
        if (event.undone) {
            // Handoff taken back: the card leaves the pinned spot.
            if (pinId == event.accountId) pinId = null
            if (pulsePinId == event.accountId) pulsePinId = null
        } else {
            val target = accounts.firstOrNull { it.id == event.accountId && it.active }
            if (target != null) {
                pinId = target.id
                pulsePinId = target.id
                flashPending = false
                // A group pill that does not include the account would hide the pinned card too.
                if (selectedGroup != null && !target.group.equals(selectedGroup, true)) selectedGroup = null
                scrollRequest += 1
            }
        }
        onPassedToHandled(event)
    }

    // Scroll up to the pinned card as soon as it is in the list, so it never has to be looked for.
    val pinnedKey = pinned?.id
    val scrollCalm = rememberReducedMotion()
    LaunchedEffect(scrollRequest, pinnedKey, reorder) {
        if (scrollDone == scrollRequest || pinnedKey == null || reorder) return@LaunchedEffect
        // Marked done up front; it is not a key of this effect, so the scroll below is not restarted.
        scrollDone = scrollRequest
        if (scrollCalm) listState.scrollToItem(0) else listState.animateScrollToItem(0)
        // On a short screen the title, Up next card and group pills can push the card off the bottom:
        // bring it fully into view.
        withFrameNanos { }
        repeat(4) {
            val info = listState.layoutInfo
            val limit = info.viewportSize.height - info.afterContentPadding
            val row = info.visibleItemsInfo.firstOrNull { it.key == pinnedKey }
            val shortfall = if (row == null) info.viewportSize.height / 2 else row.offset + row.size - limit
            if (shortfall <= 0) return@LaunchedEffect
            if (scrollCalm) listState.scrollBy(shortfall.toFloat()) else listState.animateScrollBy(shortfall.toFloat())
            withFrameNanos { }
        }
    }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentPadding = PaddingValues(
            start = 14.dp, end = 14.dp, top = topInset + 6.dp, bottom = bottomInset + 110.dp
        ),
        verticalArrangement = Arrangement.spacedBy(RowGap)
    ) {
        item(key = "title") {
            TitleBar(
                title = if (reorder) "Reorder" else "Accounts",
                subtitle = if (reorder) "Hold a card, then drag it" else subtitle,
                reorder = reorder,
                onToggleReorder = {
                    haptic(Haptic.CONFIRM)
                    onToggleReorder()
                },
                onAdd = onAdd,
                showAdd = accounts.isNotEmpty()
            )
        }

        if (!reorder) {
            if (loaded && accounts.isNotEmpty()) {
                item(key = "list-tools") {
                    ListTools(filter = filter, sort = sort, onFilter = onFilter, onSort = onSort)
                }
                pendingRating?.let { pending ->
                    item(key = "rate-return") {
                        RateReturnBanner(pending, onRate = { onRateNow(pending) }, onLater = { onRateLater(pending) })
                    }
                }
                if (loaded && showUpNext) {
                    nextPick?.let { pick ->
                        item(key = "use-next") {
                            UseNextCard(
                                pick = pick,
                                readyCount = readyCount,
                                runningCount = runningCount,
                                coolingCount = coolingCount,
                                showSwipeWarning = !skipNoticeSeen,
                                onOpenDetails = { account -> onOpenDetails(account) },
                                onCheckIn = { account, task ->
                                    pinId = account.id
                                    pulsePinId = null
                                    flashPending = true
                                    onUpNextCheckIn(account, task)
                                },
                                onSkip = { account ->
                                    haptic(Haptic.SELECT)
                                    onUpNextSwipe(account)
                                    if (!skipNoticeSeen) {
                                        skipNoticeSeen = true
                                        prefs.skipNoticeShown = true
                                    }
                                }
                            )
                        }
                    } ?: forecastAccount?.let { waitingAccount ->
                        item(key = "none-ready") {
                            NoneReadyCard(waitingAccount, forecastAt!!, readyCount, runningCount, coolingCount)
                        }
                    }
                }
            }
            if (loaded && accounts.isNotEmpty()) {
                item(key = "group-rail") {
                    GroupPillRail(
                        sections = sections,
                        selected = activeSection?.name,
                        now = now,
                        onSelect = { selectedGroup = it },
                        onAddGroup = onAddGroup,
                        onEditGroup = onEditGroup
                    )
                }
                if (showTip) {
                    item(key = "group-tip") {
                        AnimatedVisibility(
                            visible = !tipClosing,
                            exit = fadeOut(pTween(160)) + shrinkVertically(pTween(220))
                        ) {
                            GroupTip(
                                onCreate = onAddGroup,
                                onDismiss = {
                                    haptic(Haptic.SELECT)
                                    prefs.groupTipDismissed = true
                                    tipClosing = true
                                    scope.launch {
                                        delay(240)
                                        tipDismissed = true
                                    }
                                }
                            )
                        }
                    }
                }
                if (accounts.isNotEmpty() && !multiProvider) {
                    item(key = "group-caption") {
                        GroupCaption(
                            section = activeSection,
                            groupCount = namedGroupCount,
                            allLabel = when {
                                leadProvider != null -> leadProvider
                                sort == SortMode.DEFAULT -> "All accounts"
                                else -> "All accounts, flat list"
                            },
                            onTapAll = if (flatMode) ({ haptic(Haptic.SELECT); toggleAllKinds() }) else null,
                            onEditGroup = onEditGroup,
                            onDeleteGroup = onDeleteGroup,
                            onExportGroup = onExportGroup,
                            toggles = toggles,
                            onGroupToggle = onGroupToggle,
                            onUseGlobalToggles = onUseGlobalToggles,
                            onAddAccount = onAdd,
                            onGlobalToggle = onGlobalToggle
                        )
                    }
                }
            }
            if (loaded && accounts.isEmpty()) {
                item(key = "empty") { EmptyState(onAdd) }
            }
            if (loaded && accounts.isNotEmpty() && activeSection == null && base.isEmpty()) {
                item(key = "nomatch") { NoMatch(onFilter) }
            }
            if (loaded && activeSection != null && shown.isEmpty()) {
                item(key = "group-empty") {
                    GroupEmpty(
                        if (activeSection.members.isEmpty()) "No accounts in this group yet."
                        else "No accounts in this group match the filter."
                    )
                }
            }
            items(entries, key = { entryKey(it) }) { e ->
                // One soft motion for every fold and unfold: cards fade in a beat late while the ones
                // below glide to their new place, so nothing pops or jumps.
                val foldMotion = Modifier.fillMaxWidth().animateItem(
                    fadeInSpec = pTween(FOLD_MS, delayMillis = FOLD_FADE_DELAY_MS, easing = FastOutSlowInEasing),
                    placementSpec = pTween(FOLD_MS, easing = FastOutSlowInEasing),
                    fadeOutSpec = pTween(FOLD_MS / 2, easing = FastOutSlowInEasing)
                )
                when (e) {
                    is Entry.Stack -> Box(foldMotion) { FoldedStack(
                        title = if (e.kind == "available") "Ready" else "On timer",
                        summary = "${e.members.size} ${if (e.members.size == 1) "account" else "accounts"}",
                        provider = null,
                        members = e.members,
                        now = now,
                        toggles = toggles,
                        dupSuffix = dupSuffix,
                        onToggle = { haptic(Haptic.SELECT); toggleKind(e.kind) }
                    ) }
                    is Entry.RunHeader -> Box(foldMotion) { RunningHeader(e.count) }
                    is Entry.Header -> Box(foldMotion) {
                        if (providerRuns) {
                            val members = activeList.filter { it.provider.label == e.group }
                            ProviderHeader(
                                name = e.group,
                                members = members,
                                now = now,
                                collapsed = e.group in collapsedProviders,
                                toggles = toggles,
                                dupSuffix = dupSuffix,
                                onToggle = { haptic(Haptic.SELECT); toggleProvider(e.group) }
                            )
                        } else GroupHeading(if (e.group.isBlank()) "No group" else e.group)
                    }
                    is Entry.Row -> Box(foldMotion) {
                        val a = e.account
                        val isPinned = pinned?.id == a.id
                        val flash = remember { Animatable(0f) }
                        val calm = rememberReducedMotion()
                        // Up next check-in: plays once when the pinned card has landed at the top, a soft
                        // green layer fading on and off for about 2.5 s, then the card stays un-highlighted.
                        LaunchedEffect(isPinned) {
                            if (isPinned && flashPending) {
                                flashPending = false
                                if (calm) {
                                    flash.animateTo(0.18f, pTween(200))
                                    delay(1_800)
                                    flash.animateTo(0f, pTween(400))
                                } else {
                                    repeat(4) {
                                        flash.animateTo(0.2f, pTween(320, easing = FastOutSlowInEasing))
                                        flash.animateTo(0f, pTween(320, easing = FastOutSlowInEasing))
                                    }
                                }
                            }
                        }
                        // Passed task: the accepting card pulses with the same animation as the Up next check-in (about 2.5 s), counted from the moment it is on screen.
                        // Scrolling it out of view pauses it; it starts over when it is back. When it has
                        // run its course the pulse is done, but the card stays pinned.
                        val waitingPulse = isPinned && pulsePinId == a.id
                        val onScreen by remember(a.id, isPinned) {
                            derivedStateOf {
                                if (!isPinned) false else {
                                    val info = listState.layoutInfo
                                    val limit = info.viewportSize.height - info.afterContentPadding
                                    info.visibleItemsInfo.any { it.key == a.id && it.offset + it.size / 2 in 0..limit }
                                }
                            }
                        }
                        LaunchedEffect(waitingPulse, onScreen) {
                            if (waitingPulse && onScreen) {
                                flashPending = false
                                try {
                                    // Exactly the Up next check-in animation.
                                    if (calm) {
                                        flash.animateTo(0.18f, pTween(200))
                                        delay(1_800)
                                        flash.animateTo(0f, pTween(400))
                                    } else {
                                        repeat(4) {
                                            flash.animateTo(0.2f, pTween(320, easing = FastOutSlowInEasing))
                                            flash.animateTo(0f, pTween(320, easing = FastOutSlowInEasing))
                                        }
                                    }
                                } finally {
                                    withContext(NonCancellable) { flash.animateTo(0f, tween(250)) }
                                }
                                // Only reached when the pulse ran to the end (a cancel skips this).
                                pulsePinId = null
                            }
                        }
                        val flashColor = LocalPalette.current.green
                        val runPos = runningList.indexOfFirst { it.id == a.id }
                        val railTab = showsPowerTab(LocalRatingEnv.current, toggles.forGroup(a.group), a)
                        RunningRail(
                            position = runPos, total = runningList.size,
                            dotY = 36.dp + if (railTab) PowerTabExtra else 0.dp
                        ) {
                        Box(Modifier.drawWithContent {
                            drawContent()
                            if (flash.value > 0f) {
                                drawRoundRect(
                                    color = flashColor.copy(alpha = flash.value),
                                    cornerRadius = CornerRadius(AccountCardRadius.toPx())
                                )
                            }
                        }) {
                        AccountCard(
                            a = a,
                            now = now,
                            nameSuffix = dupSuffix[a.id].orEmpty(),
                            toggles = toggles.forGroup(a.group),
                            expanded = expandedId == a.id,
                            onToggle = { toggleCard(a.id) },
                            onCheckIn = { task ->
                                haptic(Haptic.CONFIRM)
                                onCheckIn(a, task)
                            },
                            onCancelCheckIn = {
                                haptic(Haptic.CONFIRM)
                                if (pinId == a.id) { pinId = null; pulsePinId = null; flashPending = false }
                                onCancelCheckIn(a)
                            },
                            onSetTime = { onSetTime(a) },
                            onClearTimer = { onClearTimer(a) },
                            onDetails = { onOpenDetails(a) },
                            onCopyEmail = { copyEmailWithFeedback(a.id, a.email) },
                            copiedEmail = copiedEmailId == a.id,
                            onQuickCopyEmail = { copyEmailWithFeedback(a.id, a.email, toast = true) },
                            onTask = { text -> onTask(a, text) },
                            onFinishTask = { task -> onFinishTask(a, task) },
                            cycleMinutes = cycleMinutes,
                            dormantDays = dormantDays,
                            onHandoff = { onHandoff(a) },
                            onMarkLimited = { onMarkLimited(a) },
                            showNoTaskStrip = noTaskStrip && needsTask(a, now),
                            handoffBadge = handoffPaths.badge(a, accounts, now),
                            onShowPath = { onShowPath(a) },
                            runningStyle = runPos >= 0
                        )
                        }
                        }
                    }
                }
            }
            if (idleList.isNotEmpty()) {
                item(key = "idle-label") { SectionLabel("Not in use") }
                items(idleList, key = { it.id }) { a ->
                    IdleRow(a, toggles = toggles.forGroup(a.group)) { onOpenDetails(a) }
                }
            }
            if (loaded && accounts.isNotEmpty()) {
                item(key = "icon-legend") { HandoffLegend() }
            }
        } else {
            items(display, key = { entryKey(it) }) { e ->
                when (e) {
                    is Entry.Stack -> Unit
                    is Entry.RunHeader -> Unit
                    is Entry.Header -> Box(motionItem()) {
                        GroupHeading(if (e.group.isBlank()) "No group" else e.group)
                    }
                    is Entry.Row -> {
                        val a = e.account
                        val mine = drag.id == a.id
                        val lift by animateFloatAsState(
                            if (mine && drag.lifted) 1f else 0f,
                            pTween(220, easing = FastOutSlowInEasing), label = "lift"
                        )
                        // Starts at 0 and opens up, so the card eases narrower as the handle appears.
                        var revealed by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { revealed = true }
                        val handleW by animateDpAsState(
                            if (revealed) HandleWidth else 0.dp,
                            pTween(300, easing = FastOutSlowInEasing), label = "handle"
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                // The lifted card is placed by the finger, not by the list.
                                .animateItem(
                                    placementSpec = if (mine) null else pSpring(
                                        stiffness = Spring.StiffnessMedium
                                    )
                                )
                                .zIndex(if (mine) 1f else 0f)
                                // One focus stop per card, with Move up / Move down in the actions menu.
                                .semantics(mergeDescendants = true) {
                                    customActions = listOf(
                                        CustomAccessibilityAction("Move up") { moveBy(a.id, -1) },
                                        CustomAccessibilityAction("Move down") { moveBy(a.id, 1) }
                                    )
                                }
                                .graphicsLayer {
                                    if (mine) {
                                        val info = listState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.key == a.id }
                                        if (info != null) {
                                            translationY =
                                                (drag.pillTop(pillPx) - info.offset) * drag.follow.value
                                        }
                                        val sc = 1f + 0.03f * lift
                                        scaleX = sc
                                        scaleY = sc
                                        shadowElevation = 14.dp.toPx() * lift
                                        shape = PillShape
                                        clip = false
                                    }
                                }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    AnimatedContent(
                                        targetState = mine && drag.lifted,
                                        modifier = Modifier.fillMaxWidth(),
                                        transitionSpec = {
                                            (fadeIn(pTween(180)) togetherWith fadeOut(pTween(120))) using
                                                SizeTransform(clip = true) { _, _ ->
                                                    pTween(240, easing = FastOutSlowInEasing)
                                                }
                                        },
                                        label = "pill"
                                    ) { asPill ->
                                        when {
                                            asPill -> ReorderRow(a)
                                            a.active -> AccountCard(
                                                a = a,
                                                now = now,
                                                nameSuffix = dupSuffix[a.id].orEmpty(),
                                                toggles = toggles.forGroup(a.group),
                                                expanded = false,
                                                onToggle = {},
                                                onCheckIn = {},
                                                onCancelCheckIn = {},
                                                onSetTime = {},
                                                onClearTimer = {},
                                                onDetails = {},
                                                onCopyEmail = {},
                                                onTask = {},
                                                dormantDays = dormantDays
                                            )
                                            else -> IdleRow(a, toggles = toggles.forGroup(a.group)) {}
                                        }
                                    }
                                }
                                // The drag handle slides in on the right and the card shrinks to make room.
                                Box(
                                    Modifier
                                        .width(handleW)
                                        .clipToBounds()
                                        .graphicsLayer { alpha = handleW.toPx() / HandleWidth.toPx() },
                                    contentAlignment = Alignment.Center
                                ) { GripGlyph(LocalPalette.current.sub, 18.dp) }
                            }
                            // Over the card: taps do nothing here, a long press lifts it.
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .pointerInput(a.id) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { off -> startDrag(a.id, off.y) },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                drag.fingerY += amount.y
                                            },
                                            onDragEnd = { endDrag() },
                                            onDragCancel = { endDrag() }
                                        )
                                    }
                            )
                            // Over the handle: drags straight away, no long press needed.
                            Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                                Box(
                                    Modifier
                                        .width(HandleWidth)
                                        .fillMaxHeight()
                                        .pointerInput(a.id) {
                                            detectDragGestures(
                                                onDragStart = { off -> startDrag(a.id, off.y) },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    drag.fingerY += amount.y
                                                },
                                                onDragEnd = { endDrag() },
                                                onDragCancel = { endDrag() }
                                            )
                                        }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // The pill itself floats above the nav bar in OverlayLayer (so it can share the nav bar's live blur);
    // this page only publishes whether it is wanted and what tapping it does.
    val showMorePill = moreBelow > 0 && !reorder && !imeOpen
    val scrollDown by androidx.compose.runtime.rememberUpdatedState<() -> Unit> {
        haptic(Haptic.SELECT)
        scope.launch {
            val info = listState.layoutInfo
            val page = (info.viewportSize.height - info.afterContentPadding) * 0.8f
            listState.animateScrollBy(page, pTween(320, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(showMorePill, shownMore) {
        MoreBelowHost.state = if (showMorePill) MoreBelowState(shownMore) { scrollDown() } else null
    }
    DisposableEffect(Unit) { onDispose { MoreBelowHost.state = null } }
    }
}

@Composable
private fun TitleBar(
    title: String,
    subtitle: String,
    reorder: Boolean,
    onToggleReorder: () -> Unit,
    onAdd: () -> Unit,
    showAdd: Boolean = true
) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title, color = p.text, fontSize = 28.sp,
                fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp
            )
            Text(
                subtitle, color = p.sub, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (reorder) {
            Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Done", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .pressable(onToggleReorder)
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )
            }
        } else if (showAdd) {
            // 48dp touch area around the 36dp circle; shifted 6dp so the circle ends at the card edge.
            RoundIconButton(
                onAdd, description = "Add account", hit = 48.dp,
                modifier = Modifier.offset(x = 6.dp)
            ) {
                Icon(
                    Icons.Default.Add, contentDescription = null,
                    tint = packAccent(p), modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Filter and Sort, one labelled button each. The labels carry the current state ("Filter · 2",
 * "Sort · Resets soonest") and an active button is drawn selected, so nothing depends on a colour dot.
 */
@Composable
private fun ListTools(filter: ListFilter, sort: SortMode, onFilter: () -> Unit, onSort: () -> Unit) {
    val p = LocalPalette.current
    val n = filter.activeCount
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ToolbarPill(
            label = if (n > 0) "Filter · $n" else "Filter",
            active = n > 0,
            description = if (n > 0) "Filter accounts, ${if (n == 1) "1 filter" else "$n filters"} on" else "Filter accounts",
            onClick = onFilter
        ) { FilterGlyph(p.sub, 16.dp) }
        ToolbarPill(
            label = "Sort · ${sort.label}",
            active = sort != SortMode.DEFAULT,
            description = "Sort accounts, currently ${sort.label}",
            onClick = onSort
        ) { SortGlyph(p.sub, 16.dp) }
    }
}

@Composable
private fun GroupEmpty(text: String) {
    val p = LocalPalette.current
    Text(
        text, color = p.faint, fontSize = 13.sp, textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp, horizontal = 24.dp)
    )
}

@Composable
private fun EmptyState(onAdd: () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("No accounts yet", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Add one by hand, or import your list from a CSV file in Settings.",
            color = p.sub, fontSize = 13.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        FilledButton("Add account", onAdd, Modifier.width(180.dp))
    }
}

@Composable
private fun NoMatch(onFilter: () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Nothing matches", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text("Change or reset the filter.", color = p.sub, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        FilledButton("Open filters", onFilter, Modifier.width(160.dp))
    }
}

/** Passive forecast shown only when active accounts exist but none is ready yet. */
@Composable
private fun NoneReadyCard(account: Account, readyAt: Long, readyCount: Int, runningCount: Int, coolingCount: Int) {
    // Same Prism skin as the Up next card; the approved mark sits alone, with nothing over it.
    val c = prismColors()
    Row(
        Modifier.fillMaxWidth().prismSkin(animate = !rememberReducedMotion()).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(
                if (LocalPalette.current.dark) R.drawable.prism_mark_color else R.drawable.prism_mark_color_light
            ),
            contentDescription = null,
            modifier = Modifier.height(40.dp).aspectRatio(PRISM_MARK_RATIO)
        )
        Column(Modifier.weight(1f)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("None ready.\n") }
                    withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = c.ink.copy(alpha = 0.75f))) {
                        append("Next ready at ${fmtTime(readyAt)} (${account.name})")
                    }
                },
                color = c.ink, fontSize = 13.5.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Start
            )
            Spacer(Modifier.height(8.dp))
            PrismCountChips(readyCount, runningCount, coolingCount)
        }
    }
}

/** How long the Up next check-in countdown runs before the check-in is approved. */
private const val CHECK_IN_COUNTDOWN_MS = 2_000

/** A swipe has to travel this fraction of the card width to send it to the back of the queue. */
private const val SKIP_SWIPE_FRACTION = 0.55f

/**
 * Suggested ready account. The card body opens details; the button starts a short countdown and the
 * check-in is approved only if it runs out untouched (Cancel stops it).
 *
 * Skin: the Prism (see PrismCard.kt): gradient, light wave, the approved Prism mark top right with nothing over it,
 * the account photo next to the name, and ready / running / cooling count chips along the bottom.
 *
 * Motion (all of it eased, none of it abrupt):
 *  - dragging tilts the card slightly and fades it as it nears the skip line, with a tick when it crosses;
 *  - release short of the line: a soft spring settles it back;
 *  - release past the line: it glides off in the swipe direction, then the next pick rises into place
 *    (small scale + lift + fade) instead of popping in;
 *  - any other change of pick (after a check-in, when time moves on): the old card lifts away while the
 *    new one eases up from below, and the card's height follows without a jump;
 *  - Check in <-> countdown cross-fade in place.
 * Reduce-motion keeps only short fades.
 */
@Composable
private fun UseNextCard(
    pick: Pick,
    readyCount: Int,
    runningCount: Int,
    coolingCount: Int,
    showSwipeWarning: Boolean,
    onOpenDetails: (Account) -> Unit,
    onCheckIn: (Account, String) -> Unit,
    onSkip: (Account) -> Unit
) {
    val p = LocalPalette.current
    val c = prismColors()
    val haptic = rememberHaptic()
    val reduceMotion = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val swipeX = remember { Animatable(0f) }
    // 0 -> 1 as a freshly skipped-to card rises into place; 1 the rest of the time.
    val riseIn = remember { Animatable(1f) }
    var exiting by remember { mutableStateOf(false) }
    // Direction of the last skip (-1 / 1), 0 when the pick changed some other way. Read by the transition.
    var skipDir by remember { mutableStateOf(0) }
    var cardWidthPx by remember { mutableStateOf(0f) }
    val currentPick by rememberUpdatedState(pick)
    val latestCheckIn by rememberUpdatedState(onCheckIn)
    // Same task / new task (or a name, when there is no task yet): asked before the countdown starts.
    val (cardOrigin, cardOriginMod) = rememberCardOrigin()
    var askTask by remember(pick.account.id) { mutableStateOf(false) }
    var chosenTask by remember(pick.account.id) { mutableStateOf("") }
    val latestSkip by rememberUpdatedState(onSkip)

    // Check-in countdown: null = idle, otherwise the running job. Leaving the screen cancels it.
    val countdown = remember { Animatable(0f) }
    var countdownJob by remember { mutableStateOf<Job?>(null) }
    val counting = countdownJob != null
    val countingNow by rememberUpdatedState(counting)
    val exitingNow by rememberUpdatedState(exiting)

    // "Checked in" beat after the countdown finishes, and the "Cancelled" cue after a user cancel.
    var doneFlash by remember { mutableStateOf(false) }
    var cancelledCue by remember { mutableStateOf(false) }
    val shakeX = remember { Animatable(0f) }
    // 0 -> 1 while the Check in button grows over the account info to become the countdown bar.
    val expand by animateFloatAsState(
        if (counting) 1f else 0f,
        pTween(if (reduceMotion) 120 else 320, easing = FastOutSlowInEasing),
        label = "check-in-expand"
    )

    // The sweep keeps its last value while the pill cross-fades away, then resets for next time.
    fun resetSweepSoon() {
        scope.launch {
            delay(280)
            if (countdownJob == null) countdown.snapTo(0f)
        }
    }

    fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        doneFlash = false
        resetSweepSoon()
    }

    // The person pressed Cancel: stop, give the card a small shake and say so for a moment.
    fun cancelByUser() {
        cancelCountdown()
        cancelledCue = true
        scope.launch {
            if (!reduceMotion) {
                for (x in listOf(-5f, 5f, -3f, 3f, 0f)) shakeX.animateTo(x, tween(50))
            }
        }
        scope.launch {
            delay(900)
            cancelledCue = false
        }
    }

    fun startCountdown() {
        if (countdownJob != null) return
        val account = currentPick.account
        countdownJob = scope.launch {
            countdown.snapTo(0f)
            countdown.animateTo(1f, tween(CHECK_IN_COUNTDOWN_MS, easing = LinearEasing))
            // Ran out without a cancel: the check-in is approved. A short "Checked in" beat shows first
            // (Cancel is gone by then); the check-in itself still happens even if the screen is left.
            haptic(Haptic.CONFIRM)
            doneFlash = true
            try {
                delay(if (reduceMotion) 120 else 320)
            } finally {
                doneFlash = false
                countdownJob = null
                latestCheckIn(account, chosenTask)
                resetSweepSoon()
            }
        }
    }

    if (askTask) {
        val acct = currentPick.account
        CheckInChoiceDialog(
            accountName = acct.name,
            currentTask = taskLabelOf(composeTask(acct.displayTitle, acct.displayDetails)),
            onConfirm = { choice ->
                askTask = false
                chosenTask = if (choice is CheckInChoice.NewTask) choice.title else ""
                startCountdown()
            },
            onDismiss = { askTask = false },
            origin = cardOrigin
        )
    }

    // A new card starts centred, and a countdown never carries over to a different account.
    LaunchedEffect(pick.account.id) {
        if (!exitingNow) swipeX.snapTo(0f)
        if (countdownJob != null) cancelCountdown()
    }
    var previousKey by remember { mutableStateOf("${pick.account.id}|${pick.reason}") }
    var showUpdatedCue by remember { mutableStateOf(false) }

    LaunchedEffect(pick.account.id, pick.reason) {
        val key = "${pick.account.id}|${pick.reason}"
        if (previousKey != key) {
            previousKey = key
            showUpdatedCue = true
            delay(1_700)
            showUpdatedCue = false
        }
    }

    val dragging = kotlin.math.abs(swipeX.value) > 12f
    val pastThreshold = kotlin.math.abs(swipeX.value) > cardWidthPx * SKIP_SWIPE_FRACTION
    // A light tick the moment the card crosses the line where letting go will skip it.
    LaunchedEffect(pastThreshold) { if (pastThreshold) haptic(Haptic.TICK) }

    Box(Modifier.fillMaxWidth()) {
    AnimatedContent(
        targetState = pick,
        modifier = Modifier
            .fillMaxWidth()
            .then(cardOriginMod)
            .onSizeChanged { cardWidthPx = it.width.toFloat() }
            .offset { IntOffset(swipeX.value.roundToInt(), 0) }
            .graphicsLayer {
                val w = cardWidthPx.coerceAtLeast(1f)
                val frac = swipeX.value / w
                alpha = ((1f - kotlin.math.abs(frac) * 0.9f).coerceIn(0f, 1f)) * riseIn.value
                if (!reduceMotion) {
                    rotationZ = frac * 10f
                    val scale = 0.94f + 0.06f * riseIn.value
                    scaleX = scale
                    scaleY = scale
                    translationY = (1f - riseIn.value) * 10.dp.toPx()
                }
            }
            .pointerInput(Unit) {
                // A long swipe (past 55% of the card, either direction) sends the card to the back.
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val w = cardWidthPx.coerceAtLeast(1f)
                        val skip = !countingNow && !exitingNow &&
                            kotlin.math.abs(swipeX.value) > w * SKIP_SWIPE_FRACTION
                        if (skip) {
                            val dir = if (swipeX.value > 0f) 1 else -1
                            exiting = true
                            skipDir = dir
                            scope.launch {
                                // Glide the rest of the way off the screen, picking up speed as it goes...
                                swipeX.animateTo(
                                    dir * w * 1.05f,
                                    pTween(if (reduceMotion) 120 else 240, easing = FastOutLinearInEasing)
                                )
                                // ...then the queue moves on and the next card rises into place.
                                latestSkip(currentPick.account)
                                riseIn.snapTo(0f)
                                swipeX.snapTo(0f)
                                exiting = false
                                riseIn.animateTo(1f, pTween(if (reduceMotion) 160 else 380, easing = LinearOutSlowInEasing))
                                delay(120)
                                skipDir = 0
                            }
                        } else if (!exitingNow) {
                            scope.launch {
                                swipeX.animateTo(0f, pSpring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow))
                            }
                        }
                    },
                    onDragCancel = {
                        if (!exitingNow) scope.launch {
                            swipeX.animateTo(0f, pSpring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow))
                        }
                    },
                    onHorizontalDrag = { change, dx ->
                        // No swiping while a countdown runs or a skip is already gliding away.
                        if (!countingNow && !exitingNow) {
                            change.consume()
                            scope.launch { swipeX.snapTo(swipeX.value + dx) }
                        }
                    }
                )
            },
        transitionSpec = {
            when {
                // After a skip the wrapper above does the entrance, so the content swaps cleanly.
                skipDir != 0 ->
                    (EnterTransition.None togetherWith ExitTransition.None) using
                        SizeTransform(clip = false) { _, _ -> pTween(320, easing = FastOutSlowInEasing) }
                reduceMotion ->
                    (fadeIn(pTween(160)) togetherWith fadeOut(pTween(120))) using SizeTransform(clip = true)
                else ->
                    (fadeIn(pTween(320, delayMillis = 80, easing = LinearOutSlowInEasing)) +
                        slideInVertically(pTween(380, easing = FastOutSlowInEasing)) { it / 8 }) togetherWith
                        (fadeOut(pTween(180, easing = FastOutLinearInEasing)) +
                            slideOutVertically(pTween(260, easing = FastOutSlowInEasing)) { -it / 10 }) using
                        SizeTransform(clip = true) { _, _ -> pTween(340, easing = FastOutSlowInEasing) }
            }
        },
        label = "next-account-transition"
    ) { animatedPick ->
        val a = animatedPick.account
        val openDetails = {
            if (countdownJob != null) cancelCountdown()
            onOpenDetails(a)
        }
        // Prism skin: gradient, light wave and the Prism mark behind everything; the mark has nothing on top of it.
        Box(
            Modifier
                .fillMaxWidth()
                // After a skip the outgoing card is already off screen: keep it hidden while it is removed.
                .graphicsLayer {
                    if (skipDir != 0 && a.id != currentPick.account.id) alpha = 0f
                    translationX = shakeX.value.dp.toPx()
                }
                .prismSkin(animate = !reduceMotion)
        ) {
            PrismMark(
                height = 52.dp, slide = doneFlash, animate = !reduceMotion,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 16.dp)
            )
            // Swipe hint tucked into the free space under the mark, so the card gets no taller.
            PrismSwipeHint(
                animate = !reduceMotion,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 66.dp, end = 16.dp)
                    .graphicsLayer { alpha = 0.8f * (1f - expand * 1.6f).coerceIn(0f, 1f) }
            )
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
                // Hero: why it is next, how long it has been idle, and who it is. Tapping opens details.
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 76.dp).pressable(Role.Button, openDetails)
                        .semantics { contentDescription = "Next: ${a.name}, ${a.email}, ${animatedPick.reason}. Account details" },
                    verticalAlignment = Alignment.Top
                ) {
                    // Only 58% wide, so no text can ever reach the logo.
                    Column(Modifier.fillMaxWidth(0.58f)) {
                        Row(Modifier.heightIn(min = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(c.ready))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "NEXT \u00b7 ${animatedPick.label.ifBlank { animatedPick.reason }}".uppercase(),
                                color = c.label, fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.4.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (animatedPick.idle.isNotBlank()) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(animatedPick.idle, color = if (doneFlash) c.accentText else c.ink,
                                    fontSize = 40.sp, lineHeight = 40.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1.5).sp, maxLines = 1)
                                if (a.lastCheckIn > 0L) {
                                    Spacer(Modifier.width(6.dp))
                                    Text("idle", color = c.muted, fontSize = 14.sp,
                                        fontWeight = FontWeight.Normal, modifier = Modifier.padding(bottom = 6.dp))
                                }
                            }
                        }
                        // Fixed height, so the New pick tag fading in never nudges the lines above it.
                        Box(Modifier.height(18.dp), contentAlignment = Alignment.CenterStart) {
                            val cueAlpha by animateFloatAsState(
                                targetValue = if (showUpdatedCue) 1f else 0f,
                                animationSpec = if (showUpdatedCue) pTween(260, easing = LinearOutSlowInEasing) else pTween(320),
                                label = "new-pick-cue"
                            )
                            if (cueAlpha > 0f) {
                                Text("NEW PICK", color = PrismNavy, fontSize = 9.5.sp, fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.8.sp,
                                    modifier = Modifier.graphicsLayer { alpha = cueAlpha }
                                        .clip(CircleShape).background(PrismLight).padding(horizontal = 7.dp, vertical = 2.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                // Bottom row: name, logo and email on the left, Check in on the right. When the countdown
                // starts the info fades and shrinks away and the button grows across the whole row, so Cancel
                // gets a wide, thumb-sized target. It all runs back the other way when the countdown ends.
                BoxWithConstraints(Modifier.fillMaxWidth().height(44.dp)) {
                    val gap = 10.dp
                    val idleButtonW = 128.dp
                    val infoFullW = (maxWidth - idleButtonW - gap).coerceAtLeast(0.dp)
                    val buttonW = idleButtonW + (maxWidth - idleButtonW) * expand
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.width(infoFullW * (1f - expand)).fillMaxHeight().clipToBounds()
                                .graphicsLayer { alpha = (1f - expand * 1.6f).coerceIn(0f, 1f) }
                        ) {
                            Row(
                                Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(infoFullW).fillMaxHeight()
                                    .pressable(Role.Button, openDetails),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(a.name, color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false))
                                        Spacer(Modifier.width(6.dp))
                                        ProviderLogo(a.provider, 16.dp)
                                    }
                                    Text(a.email, color = c.muted, fontSize = 11.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        Spacer(Modifier.width(gap * (1f - expand)))
                        Box(Modifier.width(buttonW)) {
                            // Same 44dp slot either way; the two states cross-fade in place, so nothing on the page moves.
                            Crossfade(targetState = counting, animationSpec = pTween(200), label = "check-in-button") { running ->
                                if (running) {
                                    PrismCountdownButton(
                                        progress = { countdown.value },
                                        accountName = a.name,
                                        done = doneFlash,
                                        onCancel = {
                                            haptic(Haptic.SELECT)
                                            cancelByUser()
                                        }
                                    )
                                } else {
                                    PrismCheckInButton(
                                        text = if (cancelledCue) "Cancelled" else "Check in",
                                        onClick = {
                                            cancelledCue = false
                                            chosenTask = ""
                                            askTask = true
                                        },
                                        modifier = Modifier.fillMaxWidth().semantics {
                                            contentDescription = "Check in ${a.name}"
                                            role = Role.Button
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(9.dp))
                PrismCountLine(readyCount, runningCount, coolingCount)
            }
        }
    }
    // Soft first-time warning, anchored over the card while it is being dragged.
    AnimatedVisibility(
        visible = showSwipeWarning && dragging,
        enter = fadeIn(pTween(160, easing = LinearOutSlowInEasing)),
        exit = fadeOut(pTween(220)),
        modifier = Modifier.align(Alignment.Center)
    ) {
        Text(
            if (pastThreshold) "Release to send to the back of the queue"
            else "Keep swiping to send to the back of the queue",
            color = p.text, fontSize = 12.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(CircleShape)
                .background(p.insetSurface.copy(alpha = 0.92f))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
    }

}

/**
 * Account card: the collapsed front shows the account's name, email and reset status. Tapping the
 * rest of the card expands it in place for Check in, Set time and task editing.
 */
@Composable
internal fun AccountCard(
    a: Account,
    now: Long,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCheckIn: (String) -> Unit,
    onCancelCheckIn: () -> Unit,
    onSetTime: () -> Unit,
    onClearTimer: () -> Unit,
    onDetails: () -> Unit,
    onCopyEmail: () -> Unit,
    copiedEmail: Boolean = false,
    onQuickCopyEmail: () -> Unit = {},
    onTask: (String) -> Unit,
    onFinishTask: (String) -> Unit = {},
    /** Dim " · 2" shown after the name when several accounts share it; blank = none. */
    nameSuffix: String = "",
    /** Which parts of the card are shown (per group, see [CardTogglesState]). */
    toggles: CardToggles = CardToggles(),
    /** Extra modifier for the card's main (focusable) row; the Groups tab hangs reorder actions here. */
    rowModifier: Modifier = Modifier,
    /** Window length, used by the "Restart window" confirmation to show the new end time. */
    cycleMinutes: Int = DEFAULT_WINDOW_MINUTES,
    dormantDays: Int = 0,
    onHandoff: () -> Unit = {},
    onMarkLimited: () -> Unit = {},
    /** Checked in with no task: show the soft amber strip in place of the task bar. */
    showNoTaskStrip: Boolean = false,
    /** The task was handed off or passed on: the task pill gets the linked-rings icon (blue while this account runs it, grey otherwise). */
    handoffBadge: HandoffBadge? = null,
    onShowPath: () -> Unit = {},
    /** The card is only a picture (Settings preview): no long-press actions. */
    previewOnly: Boolean = false,
    /** Part of the pinned Running block: a blue edge (no tint) so it reads at a glance. */
    runningStyle: Boolean = false
) {
    val p = LocalPalette.current
    val ready = a.resetAt <= now && !a.openRun
    val idle = if (dormantDays > 0 && isDormant(a, now, dormantDays)) idleDays(a.lastCheckIn, now) else null
    // Only the task title is shown on the front (one line); the details are in the expanded panel.
    val task = a.displayTitle.ifBlank { "No task yet" }
    val reduceMotion = rememberReducedMotion()
    // Done closes the card more gently than the arrow does; reset as soon as it opens again.
    var slowClose by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) { if (expanded) slowClose = false }
    val closeMs = if (slowClose) DONE_COLLAPSE_MS else EXPAND_MS
    val chevronRotation by animateFloatAsState(
        if (expanded) -90f else 90f,
        if (reduceMotion) snap()
        else pTween(if (expanded) EXPAND_MS else closeMs, easing = FastOutSlowInEasing),
        label = "chevron"
    )

    val dimText = if (p.dark) p.faint else p.sub
    // The check-in card opens from, and shrinks back into, this account card.
    val (cardOrigin, cardOriginMod) = rememberCardOrigin()
    val ratingEnv = LocalRatingEnv.current
    val power = ratingEnv.power[a.id]
    val showTab = showsPowerTab(ratingEnv, toggles, a)

    // Long press on the card opens the same Check in dialog as the Check in button: "same task or a new one"
    // when the account is ready, or the "this replaces the running timer" confirmation when it is waiting
    // (the button reads Restart then). Undo is never triggered from here.
    val editGuard = remember(a.id) { TaskEditGuard() }
    var longAsk by remember(a.id) { mutableStateOf(false) }
    var longRestart by remember(a.id) { mutableStateOf(false) }
    val openCheckIn: (() -> Unit)? =
        if (previewOnly) null else ({ if (a.isWaiting(now)) longRestart = true else longAsk = true })
    val quickCopy: (() -> Unit)? = if (previewOnly) null else onQuickCopyEmail
    CheckInDialogs(
        a = a, now = now, task = composeTask(a.displayTitle, a.displayDetails),
        askTask = longAsk, confirmRestart = longRestart,
        onClose = { longAsk = false; longRestart = false },
        onCheckIn = onCheckIn, cycleMinutes = cycleMinutes, cardOrigin = cardOrigin,
        onTaskReplaced = { editGuard.discard = true }
    )

    Column(
        Modifier
            .fillMaxWidth()
            .then(cardOriginMod)
            .frostedCard(AccountCardRadius)
            .then(
                if (runningStyle) Modifier
                    .border(1.dp, p.running.copy(alpha = 0.55f), RoundedCornerShape(AccountCardRadius))
                else Modifier
            )
    ) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .pressableLong(onToggle, openCheckIn, onLongClickLabel = "Check in")
                    .then(rowModifier)
                    .padding(start = 14.dp, end = 12.dp, top = CardPad + if (showTab) PowerTabExtra else 0.dp,
                        // Running cards end on the timer row; trim the space below it.
                        bottom = if (runningStyle && !a.openRun && a.resetAt > a.lastCheckIn) (CardPad - 4.dp).coerceAtLeast(0.dp) else CardPad)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (toggles.shows(CardPart.AVATAR)) {
                        Box(Modifier.pressableLong(onDetails, openCheckIn, onLongClickLabel = "Check in")) { AvatarWithProvider(a, 38.dp, p.level1, toggles.shows(CardPart.LOGO)) }
                        Spacer(Modifier.width(10.dp))
                    }
                    val quietCtx = LocalContext.current
                    val heldAt = remember(a.id, a.resetAt, a.notifyOn, a.active, now / 60_000L) {
                        val pr = Prefs(quietCtx)
                        heldAlertAt(a, now, pr.quietEnabled, pr.quietStartMinutes, pr.quietEndMinutes, java.time.ZoneId.systemDefault())
                    }
                    val st = rememberStatusTimeParts(
                        ready, a.resetAt, now, a.lastCheckIn,
                        showStatus = toggles.shows(CardPart.STATUS),
                        showWindow = toggles.shows(CardPart.WINDOW),
                        limited = a.limited, openRun = a.openRun, heldAlertAt = heldAt
                    )
                    // The big time floats top-right; its measured width keeps the name row clear of it.
                    var figureW by remember { mutableStateOf(0) }
                    val figureGap = with(LocalDensity.current) { figureW.toDp() } + 8.dp
                    // The caption lives IN the email row and is baseline-aligned with the email text, so the two
                    // always share one baseline whatever the fonts or line heights are.
                    Box(Modifier.weight(1f)) {
                    Column(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(end = if (st.main != null) figureGap else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                a.name, color = p.nameColor(p.text), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .pressableLong(onToggle, openCheckIn, onLongClickLabel = "Check in")
                            )
                            if (nameSuffix.isNotEmpty()) {
                                Text(
                                    nameSuffix, color = dimText, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                            // Every account shows its service's logo (Claude included), unless switched off.
                            if (toggles.shows(CardPart.LOGO) && !toggles.shows(CardPart.AVATAR)) {
                                Spacer(Modifier.width(6.dp))
                                ProviderLogo(a.provider, 14.dp)
                            }
                        }
                        val showCaption = st.caption.isNotEmpty() && !runningStyle
                        if (toggles.shows(CardPart.EMAIL) || idle != null || showCaption) {
                            Row(
                                Modifier.padding(end = if (runningStyle && st.main != null) figureGap else 0.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (toggles.shows(CardPart.EMAIL)) {
                                    Text(
                                        a.email, color = dimText, fontSize = 11.sp, lineHeight = 14.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).alignByBaseline()
                                            .pressableLong(onToggle, quickCopy, onLongClickLabel = "Copy email")
                                    )
                                } else Spacer(Modifier.weight(1f))
                                if (idle != null) {
                                    Box(Modifier.semantics { contentDescription = "Not used for $idle days" }) {
                                        PillTag("Idle ${idle}d", p.orange)
                                    }
                                }
                                if (showCaption) {
                                    Text(
                                        st.caption, color = st.captionColor, fontSize = 10.sp, lineHeight = 13.sp,
                                        fontWeight = FontWeight.Normal, maxLines = 1, softWrap = false,
                                        modifier = Modifier.alignByBaseline()
                                            .pressableLong(onToggle, openCheckIn, onLongClickLabel = "Check in")
                                            .semantics { contentDescription = st.description }
                                    )
                                }
                            }
                        }
                        if (a.bestFor.isNotEmpty()) {
                            Text(
                                "Best for · " + Skill.values().filter { it in a.bestFor }.joinToString(" · ") { it.label },
                                color = p.faint, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                    if (st.main != null && runningStyle) {
                        Column(
                            Modifier.align(Alignment.TopEnd).onSizeChanged { figureW = it.width },
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                st.main, color = p.running, fontSize = 20.sp, lineHeight = 22.sp,
                                fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                                modifier = Modifier.pressableLong(onSetTime, openCheckIn, onClickLabel = "Set timer", onLongClickLabel = "Check in")
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "Started " + ledgerFlowTime(a.lastCheckIn), color = Color.White,
                                fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium,
                                maxLines = 1, softWrap = false,
                                modifier = Modifier.background(p.running, RoundedCornerShape(50))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    } else if (st.main != null) {
                        Text(
                            st.main, color = p.text, fontSize = 18.sp, lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                            modifier = Modifier.align(Alignment.TopEnd).onSizeChanged { figureW = it.width }
                                .pressableLong(onSetTime, openCheckIn, onClickLabel = "Set timer", onLongClickLabel = "Check in")
                        )
                    }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (showNoTaskStrip) {
                    NoTaskStrip(chevronRotation = chevronRotation, color = if (a.isCooling(now)) p.orange else p.running)
                } else if (toggles.shows(CardPart.TASK)) {
                    TaskPill(task, blank = a.displayTitle.isBlank(), chevronRotation = chevronRotation, handedOff = handoffBadge, onShowPath = onShowPath)
                } else {
                    // No task bar to carry the arrow, so a lone one keeps the card visibly expandable.
                    // It stays at the right end, where the task bar's arrow sits (not in the middle).
                    Box(
                        Modifier.fillMaxWidth().padding(end = 10.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        ChevronGlyph(p.sub, 12.dp, rotation = chevronRotation)
                    }
                }
                if (runningStyle && !a.openRun && a.resetAt > a.lastCheckIn) RunningProgress(a, now)
            }
            if (showTab) {
                PowerTab(
                    a, power, AccountCardRadius,
                    onRate = { ratingEnv.onRate(a.id) },
                    onHistory = { ratingEnv.onHistory(a.id) },
                    modifier = Modifier.align(Alignment.TopStart)
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = if (reduceMotion) EnterTransition.None else
                expandVertically(pTween(EXPAND_MS, easing = FastOutSlowInEasing)) +
                    fadeIn(pTween(EXPAND_MS, easing = FastOutSlowInEasing)),
            exit = if (reduceMotion) ExitTransition.None else
                shrinkVertically(pTween(closeMs, easing = FastOutSlowInEasing)) +
                    fadeOut(pTween(closeMs / 2))
        ) {
            ExpandedPanel(
                a, ready, a.canUndoCheckIn(now), now, onCheckIn, onCancelCheckIn, onSetTime, onClearTimer, onDetails, onTask,
                onFinishTask = onFinishTask,
                cycleMinutes = cycleMinutes,
                onHandoff = onHandoff,
                onMarkLimited = onMarkLimited,
                onCopyEmail = onCopyEmail,
                copiedEmail = copiedEmail,
                cardOrigin = cardOrigin,
                editGuard = editGuard,
                // Done on valid text closes the card; only ever collapses, never opens.
                onCollapse = {
                    if (expanded) {
                        slowClose = true
                        onToggle()
                    }
                }
            )
        }
    }
}

/**
 * The Collab icon with its "Collab" label under it. The label spans the rings' visible width (about 79% of the
 * icon box), sits a little higher, and is sized in dp so system font scale cannot make it wider than the rings.
 * [size] is the icon box; the label scales with it (20.dp is the task pill's size).
 */
@Composable
private fun CollabIconLabeled(color: Color, size: Dp, glyphSize: Dp = size) {
    val p = LocalPalette.current
    val k = size.value / 20f
    // The glyph is drawn at [glyphSize] centred in the [size] box, so the label keeps its place and size.
    Box(Modifier.size(size), contentAlignment = Alignment.Center) { CollabGlyph(color, glyphSize) }
    Text(
        "Collab",
        color = if (p.dark) Color.White.copy(alpha = 0.6f) else Color.Black.copy(alpha = 0.6f),
        fontWeight = FontWeight.Medium,
        fontSize = with(LocalDensity.current) { (5f * k).dp.toSp() },
        lineHeight = with(LocalDensity.current) { (7f * k).dp.toSp() },
        maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
        modifier = Modifier.requiredWidth((15.8f * k).dp).offset(y = (-2f * k).dp)
    )
}

/** Size of the three glyphs in the legend (24dp was too small to read). */
private val LegendGlyphSize = 34.dp

/** Layout box of the Collab icon in the legend (the label is sized from it); its glyph is drawn at [LegendGlyphSize]. */
private val LegendCollabSize = 37.dp

/**
 * Bottom of the Accounts list: what the task-pill icons mean, in small faint text (light on dark theme,
 * dark on light theme). Always sits a clear gap below the last card.
 */
/** Overall opacity of the handoff legend at the bottom of the Accounts tab. */
private const val LegendDim = 0.7f

@Composable
private fun HandoffLegend() {
    val p = LocalPalette.current
    val base = if (p.dark) Color.White else Color.Black
    val titleColor = base.copy(alpha = 0.45f)
    val bodyColor = base.copy(alpha = 0.5f)
    val noteColor = base.copy(alpha = 0.4f)
    @Composable
    fun Row3(icon: @Composable () -> Unit, text: String, hang: Dp = 0.dp, slotHeight: Dp = LegendGlyphSize) {
        // The icon is centred on the description's block (one or two lines). Its slot is as tall as the glyph and
        // anything below it (the "Collab" caption) hangs out of the slot, so it never shifts the alignment.
        Row(Modifier.fillMaxWidth().padding(bottom = hang), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.width(40.dp).height(slotHeight).wrapContentHeight(Alignment.Top, unbounded = true),
                horizontalAlignment = Alignment.CenterHorizontally
            ) { icon() }
            Spacer(Modifier.width(10.dp))
            Text(text, color = bodyColor, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.weight(1f))
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 20.dp)
            // Slightly dimmed as a whole (icons and text): the legend is a notice, not primary information.
            .alpha(LegendDim)
            .semantics(mergeDescendants = true) { }
    ) {
        // Faint hairline between the last card and the legend.
        Box(Modifier.fillMaxWidth().height(1.dp).background(base.copy(alpha = 0.1f)))
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Task icons", color = titleColor, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Row3({ HandoffGlyph(p.running, LegendGlyphSize) }, "Handed off, running. This task moved from another account, and this account is working on it now.")
        Row3({ HandoffGlyph(p.sub, LegendGlyphSize) }, "Handed off, not running. This task moved between accounts, but this account isn't working on it now.")
        Row3({ CollabIconLabeled(p.running, LegendCollabSize, glyphSize = LegendGlyphSize) }, "Collab. Two or more accounts are working on this same task at the same time.", hang = 9.dp, slotHeight = LegendCollabSize)
        Text("Tap an icon on a card to see the task's path.", color = noteColor, fontSize = 11.sp)
        }
    }
}

internal const val EXPAND_MS = 260

/** Folding or unfolding a stack of cards: slow and soft enough to follow, never a pop. */
private const val FOLD_MS = 420

/** Opening cards wait a beat so the room is made before they fade in. */
private const val FOLD_FADE_DELAY_MS = 90

/** Collapse speed after Done: slower and softer than the arrow's [EXPAND_MS]. */
internal const val DONE_COLLAPSE_MS = 560

/** Fixed line height of the task title (13sp type), so single-line cards share the same collapsed height. */
private val TaskLineHeight = 19.sp

/**
 * The current task in its own inner block: document icon, the task title and the expand chevron.
 * The title stays on one line when it fits and wraps to a second line on narrow screens or with
 * large system text (an ellipsis only if it still overflows). The details are shown in the
 * expanded panel.
 */
@Composable
private fun TaskPill(title: String, blank: Boolean, chevronRotation: Float, handedOff: HandoffBadge? = null, onShowPath: () -> Unit = {}) {
    val p = LocalPalette.current
    val dimText = if (p.dark) p.faint else p.sub
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(TaskBoxRadius))
            .background(p.insetSurface)
            .padding(start = 12.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (handedOff != null) {
            // Fixed blue (not the user's accent) only while this account runs the task; grey while it is parked or a passer.
            val linkColor = if (handedOff.running) p.running else p.sub
            val linkText = buildString {
                append(if (handedOff.collab) "Task shared in collab" else "Task handed off")
                append(if (handedOff.running) ", running" else ", not running")
                if (handedOff.tappable) append(". Tap to see the path")
            }
            Column(
                Modifier
                    .then(if (handedOff.tappable) Modifier.pressable(Role.Button) { onShowPath() } else Modifier)
                    .semantics { contentDescription = linkText },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (handedOff.collab) {
                    CollabIconLabeled(linkColor, 20.dp)
                } else {
                    HandoffGlyph(linkColor, 20.dp)
                }
            }
        } else {
            NotesGlyph(dimText, 16.dp)
        }
        Spacer(Modifier.width(10.dp))
        Text(
            title,
            color = if (blank) p.faint else p.task,
            fontSize = 13.sp, lineHeight = TaskLineHeight, fontWeight = FontWeight.Medium,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(16.dp))
        ChevronGlyph(p.sub, 12.dp, rotation = chevronRotation)
    }
}

/**
 * Soft reminder for a checked-in account that has no task: a bar in the account's own status colour
 * ([color]: Running blue or Cooling orange) that takes the place of the task bar, with the same notes
 * icon and expand arrow. Tapping it opens the card like any other card (the task field is in the
 * expanded panel). It clears by itself once a task title exists or the window ends.
 */
@Composable
private fun NoTaskStrip(chevronRotation: Float, color: Color) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(TaskBoxRadius)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .hairlineBorder(shape, color.copy(alpha = 0.35f))
            .padding(start = 12.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NotesGlyph(color, 16.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            "Add a task",
            color = color,
            fontSize = 13.sp, lineHeight = TaskLineHeight, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(16.dp))
        ChevronGlyph(p.sub, 12.dp, rotation = chevronRotation)
    }
}

/**
 * True when the user has turned system animations off ("Remove animations" / animator duration
 * scale 0), which is Android's reduced-motion setting.
 */
@Composable
internal fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    val system = remember(resolver) {
        android.provider.Settings.Global.getFloat(
            resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) == 0f
    }
    return system || PowerSave.on
}

/**
 * The two check-in confirmations: "same task or a new one" for a Ready account, and "this replaces the running
 * timer" for one that is waiting. Shared by the Check in button (expanded panel) and the card's long press.
 */
@Composable
private fun CheckInDialogs(
    a: Account,
    now: Long,
    task: String,
    askTask: Boolean,
    confirmRestart: Boolean,
    onClose: () -> Unit,
    onCheckIn: (String) -> Unit,
    cycleMinutes: Int,
    cardOrigin: CardOrigin?,
    confirmUndo: Boolean = false,
    onUndo: () -> Unit = {},
    /** Called when the person picked a new task title, before the check-in is sent. */
    onTaskReplaced: () -> Unit = {}
) {
    if (askTask) {
        CheckInChoiceDialog(
            accountName = a.name,
            currentTask = taskLabelOf(task),
            onConfirm = { choice ->
                if (choice is CheckInChoice.NewTask) onTaskReplaced()
                onClose()
                onCheckIn(if (choice is CheckInChoice.NewTask) choice.title else task)
            },
            onDismiss = onClose,
            origin = cardOrigin
        )
    }
    if (confirmRestart) {
        RestartWindowDialog(
            a = a, now = now, cycleMinutes = checkInMinutes(a, cycleMinutes),
            onConfirm = { onClose(); onCheckIn(task) },
            onDismiss = onClose
        )
    }
    if (confirmUndo) {
        UndoCheckInDialog(a = a, now = now, onConfirm = { onClose(); onUndo() }, onDismiss = onClose)
    }
}

@Composable
private fun ExpandedPanel(
    a: Account,
    ready: Boolean,
    checkedIn: Boolean,
    now: Long,
    onCheckIn: (String) -> Unit,
    onCancelCheckIn: () -> Unit,
    onSetTime: () -> Unit,
    onClearTimer: () -> Unit,
    onDetails: () -> Unit,
    onTask: (String) -> Unit,
    onFinishTask: (String) -> Unit,
    cycleMinutes: Int,
    onHandoff: () -> Unit,
    onMarkLimited: () -> Unit,
    onCopyEmail: () -> Unit,
    copiedEmail: Boolean,
    cardOrigin: CardOrigin? = null,
    editGuard: TaskEditGuard? = null,
    onCollapse: () -> Unit
) {
    val p = LocalPalette.current
    var current by remember(a.id, a.taskTitle, a.lastTask) {
        mutableStateOf(composeTask(a.displayTitle, a.displayDetails))
    }
    // Text removed by "New task", kept so one tap on "Undo" brings it back.
    var cleared by remember(a.id) { mutableStateOf<String?>(null) }
    // A running timer (RUNNING or COOLING) can be edited or cleared, after a dialog that says which timer it is.
    val waiting = a.resetAt > now
    var timerDialog by remember(a.id) { mutableStateOf(false) }
    // Check in on a waiting account replaces its timer: ask first.
    var confirmRestart by remember(a.id) { mutableStateOf(false) }
    // Check in always asks first: same task or a new one, or (no task yet) what to call it.
    var askTask by remember(a.id) { mutableStateOf(false) }
    // Undo check-in drops the running timer for good: ask first.
    var confirmUndo by remember(a.id) { mutableStateOf(false) }
    CheckInDialogs(
        a = a, now = now, task = current, askTask = askTask, confirmRestart = confirmRestart,
        onClose = { askTask = false; confirmRestart = false; confirmUndo = false },
        onCheckIn = onCheckIn, cycleMinutes = cycleMinutes, cardOrigin = cardOrigin,
        confirmUndo = confirmUndo, onUndo = onCancelCheckIn,
        onTaskReplaced = { editGuard?.discard = true }
    )
    if (timerDialog) {
        TimerDialog(
            label = timerLabel(a), resetAt = a.resetAt, now = now,
            onEdit = { timerDialog = false; onSetTime() },
            onClear = { timerDialog = false; onClearTimer() },
            onDismiss = { timerDialog = false }
        )
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 0.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(HairlineWidth)
                .background(p.hairline)
        )
        Spacer(Modifier.height(8.dp))
        if (a.plan == Plan.PAID && a.billingDay?.let { it in 1..31 } == true) {
            Text(renewalDisplay(a.billingDay!!, java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate()), color = p.sub, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
        }
        SegRow {
            // The first cell follows the account's state: "Check in" while there is nothing to undo, "Undo"
            // (red) once this cycle has been checked in, "Restart" when a hand-set timer is running.
            if (checkedIn) {
                SegCell(
                    "Undo", segLabelColor(p.red), { confirmUndo = true }, "Undo check-in",
                    icon = { c -> SegGlyph(c, UndoParts) }
                )
            } else if (waiting) {
                // A timer is running (set by hand): a check-in would replace it, so say so and ask first.
                SegCell(
                    "Restart", segLabelColor(p.orange), { confirmRestart = true }, "Restart window",
                    tint = true
                )
            } else {
                SegCell(
                    "Check in", segLabelColor(p.green),
                    { askTask = true }, "Check in",
                    icon = { c -> SegGlyph(c, CheckParts) }, tint = true, haptic = Haptic.CONFIRM
                )
            }
            SegDivider()
            // No timer on this service (openRun): "Finish" ends the run and makes the account ready again.
            SegCell(
                if (a.openRun) "Finish" else if (waiting) "Clear timer" else "Set timer", p.text,
                { if (a.openRun) onClearTimer() else if (waiting) timerDialog = true else onSetTime() },
                if (a.openRun) "Finish the run" else if (waiting) "Clear the timer" else "Set the timer"
            )
            SegDivider()
            // Clears only the task text (history is never touched); turns into Restore until typing resumes.
            val undo = cleared
            if (undo != null && current.isEmpty()) {
                SegCell("Restore", p.text, { onTask(undo); cleared = null }, "Restore the cleared task")
            } else {
                SegCell(
                    "New task", p.text,
                    {
                        val prev = current.ifEmpty { composeTask(a.displayTitle, a.displayDetails) }
                        if (prev.isNotEmpty()) {
                            cleared = prev
                            onTask("")
                        }
                    },
                    "New task"
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        // Limit hit / Cancel limit + Hand off only exist while a window is open (Running or Cooling). On a Ready
        // account they are not shown, so the card is shorter; the row slides in and out as the state changes
        // (check in, limit hit, timer running out) instead of popping.
        //   Running: Limit hit + Hand off.   Cooling: Cancel limit + Hand off.   Ready: no row.
        //   Drawn as quiet text actions (QuietLimitActions), not a filled capsule.
        val reduceMotion = rememberReducedMotion()
        val limitRowVisible = a.showsLimitActions(now)
        // Cooling or not, as of the last frame the row was showing: when the timer runs out the row fades out
        // with the labels it had, instead of flipping "Cancel limit" to "Limit hit" on its way out.
        val lastCooling = remember { booleanArrayOf(false) }
        if (limitRowVisible) lastCooling[0] = a.isCooling(now)
        AnimatedVisibility(
            visible = limitRowVisible,
            enter = if (reduceMotion) EnterTransition.None else
                expandVertically(pTween(EXPAND_MS, easing = FastOutSlowInEasing)) +
                    fadeIn(pTween(EXPAND_MS, easing = FastOutSlowInEasing)),
            exit = if (reduceMotion) ExitTransition.None else
                shrinkVertically(pTween(EXPAND_MS, easing = FastOutSlowInEasing)) +
                    fadeOut(pTween(EXPAND_MS / 2))
        ) {
            val cooling = lastCooling[0]
            val actionColor = if (p.dark) p.orange else Color(0xFF9A5700)
            Column {
                // Secondary actions: two quiet text actions (Limit hit / Cancel limit, Hand off), no fill.
                QuietLimitActions(
                    limitLabel = if (cooling) "Cancel limit" else "Limit hit",
                    limitHint = if (cooling) "Mark as usable" else "Start cooldown",
                    limitDescription = if (cooling) "Cancel limit, back to running" else "Mark limit hit, cooling until the reset time",
                    onLimit = onMarkLimited,
                    handoffDescription = "Hand off the task to another account",
                    onHandoff = onHandoff,
                    color = actionColor
                )
                Spacer(Modifier.height(8.dp))
            }
        }
        // Title (required) and details (optional). Saves by itself once there is a title (pause, tap
        // outside, collapse the card, leave the app); Done is optional.
        TaskFields(
            savedTitle = a.displayTitle,
            savedDetails = a.displayDetails,
            onSave = onTask,
            modifier = Modifier.fillMaxWidth(),
            onText = { current = it; if (it.isNotEmpty()) cleared = null },
            onDone = onCollapse,
            onFinish = onFinishTask,
            guard = editGuard
        )
        Spacer(Modifier.height(2.dp))
        Text(
            if (a.lastCheckIn > 0) "Last check-in ${fmtDateTime(a.lastCheckIn)}"
            else if (ready) "Never checked in" else "Timer running",
            color = p.faint, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (ProviderLink.available(a.provider)) Arrangement.SpaceBetween else Arrangement.End
        ) {
            // Provider link, bottom left: same size, font, colour and padding as Copy email / Open page.
            if (ProviderLink.available(a.provider)) {
                val ctx = LocalContext.current
                Row(
                    Modifier
                        .weight(1f, fill = false)
                        .heightIn(min = 32.dp)
                        .pressable(Role.Button) { ProviderLink.open(ctx, a.provider, a.email) }
                        .semantics { contentDescription = "Open ${a.provider.label} for ${a.name}" }
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProviderLogo(a.provider, 14.dp)
                    Spacer(Modifier.width(5.dp))
                    Text(
                        a.provider.label, color = p.sub, fontSize = 12.sp, fontWeight = ActionLabelWeight,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            // Blue icon in front of each label.
            Row(
                Modifier
                    .heightIn(min = 32.dp)
                    .pressable(Role.Button, onCopyEmail)
                    .semantics { contentDescription = if (copiedEmail) "Email copied for ${a.name}" else "Copy email for ${a.name}" }
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsIcon(SettingsIconKind.ActionCopy, if (copiedEmail) p.green else p.accent, 14.dp)
                Spacer(Modifier.width(5.dp))
                Text(
                    if (copiedEmail) "Copied" else "Copy email",
                    color = if (copiedEmail) p.green else p.sub,
                    fontSize = 12.sp, fontWeight = ActionLabelWeight
                )
            }
            Row(
                Modifier
                    .heightIn(min = 32.dp)
                    .pressable(Role.Button, onDetails)
                    .semantics { contentDescription = "Open account details for ${a.name}" }
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsIcon(SettingsIconKind.ActionOpen, p.accent, 14.dp)
                Spacer(Modifier.width(5.dp))
                Text("Open page", color = p.sub, fontSize = 12.sp, fontWeight = ActionLabelWeight)
            }
        }
    }
}

/** Weight of the Copy email / Open page labels: Regular, in the app font. */
private val ActionLabelWeight = FontWeight.Normal

/** What the account card's status/time block shows (design B, no badges). */
private class StatusTimeParts(val main: String?, val caption: String, val captionColor: Color, val description: String)

/**
 * Design B status/time: [StatusTimeParts.main] is the big bold figure (Ready "Now", Running elapsed, Cooling
 * time left); [StatusTimeParts.caption] is the one-line status text ("Running · resets 10:33") that sits on the
 * email's baseline. The Groups rows keep [StatusText].
 */
@Composable
private fun rememberStatusTimeParts(
    ready: Boolean, resetAt: Long, now: Long, startAt: Long,
    showStatus: Boolean, showWindow: Boolean, limited: Boolean, openRun: Boolean, heldAlertAt: Long
): StatusTimeParts {
    val p = LocalPalette.current
    val color = if (ready) p.green else if (limited) p.orange else p.accent
    val left = (resetAt - now).coerceAtLeast(0L)
    val elapsed = (now - startAt).coerceAtLeast(0L)
    val stale = openRun && elapsed >= OPEN_RUN_STALE_MS
    val held = ready && heldAlertAt > now
    val main: String? = when {
        !showWindow -> null
        ready -> "Now"
        openRun -> fmtElapsed(elapsed)
        limited -> fmtRemaining(left)
        startAt in 1 until now -> fmtElapsed(elapsed)
        else -> fmtRemaining(left)
    }
    val word = if (showStatus) (if (ready) "Ready" else if (limited) "Cooling" else "Running") else null
    val detail: String? = when {
        !showWindow -> null
        ready -> if (held) "Alert " + fmtTime(heldAlertAt) else null
        openRun -> null
        else -> "resets " + fmtTime(resetAt)
    }
    val caption = listOfNotNull(word, detail).joinToString(" · ")
    val description = listOfNotNull(
        word, main?.let { if (ready) "ready now" else if (limited) "$it left" else "running for $it" }, detail
    ).joinToString(", ")
    return StatusTimeParts(main, caption, if (stale) p.orange else color, description)
}

/**
 * READY pill when the account is ready. Otherwise RUNNING (window open) or COOLING (limit hit), with
 * the reset clock time and countdown under it.
 */
@Composable
private fun StatusText(
    ready: Boolean, resetAt: Long, now: Long, startAt: Long,
    showStatus: Boolean = true, showWindow: Boolean = true, limited: Boolean = false,
    openRun: Boolean = false,
    /** Quiet hours hold this Ready account's alert until then (0 = not held). */
    heldAlertAt: Long = 0L
) {
    val p = LocalPalette.current
    Column(horizontalAlignment = Alignment.End) {
        if (ready) {
            if (showStatus) StatusPill("READY", p.green)
            if (heldAlertAt > now && showWindow) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Alert " + fmtTime(heldAlertAt),
                    color = if (p.dark) p.faint else p.sub, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1
                )
            }
        } else {
            if (showStatus) {
                if (limited) StatusPill("COOLING", p.orange, blink = true) else StatusPill("RUNNING", p.accent)
            }
            if (showStatus && showWindow) Spacer(Modifier.height(6.dp))
            if (showWindow) {
                if (openRun) {
                    // No timer on this service: count up from the check-in instead of down to a reset.
                    val elapsed = (now - startAt).coerceAtLeast(0L)
                    val stale = elapsed >= OPEN_RUN_STALE_MS
                    Text(
                        "Running " + fmtElapsed(elapsed),
                        color = if (stale) p.orange else (if (p.dark) p.faint else p.sub),
                        fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1
                    )
                } else {
                    // Running with a timer: count up how long it has run, keep the reset time beside it.
                    // Cooling keeps the countdown, because there the time left is what matters.
                    WaitingTime(resetAt, now, fontSize = 10.sp, lineHeight = 13.sp, startAt = startAt, showElapsed = !limited)
                }
            }
        }
    }
}

/**
 * "(ring) 2h 44m · 15:00": the time left is what people scan for, so it is the bright, bold part;
 * the clock time it ends at is secondary. A small ring the size of the old word "in" shows how
 * much of the wait is left. Shared by the Accounts cards and the Groups rows.
 *
 * [startAt] is when the wait began (the last check-in). When it is unknown or does not make sense,
 * the ring is measured against the default window.
 */
@Composable
internal fun WaitingTime(
    resetAt: Long,
    now: Long,
    fontSize: androidx.compose.ui.unit.TextUnit,
    lineHeight: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    startAt: Long = 0L,
    /** Running accounts: show "Running <elapsed>" instead of the time left. Off by default (Groups rows, cooling). */
    showElapsed: Boolean = false
) {
    val p = LocalPalette.current
    val dimText = if (p.dark) p.faint else p.sub
    val left = (resetAt - now).coerceAtLeast(0L)
    val elapsedMs = if (showElapsed && startAt > 0L && startAt < now) now - startAt else -1L
    val span = resetAt - startAt
    val total = if (startAt > 0L && span > 0L && span <= MAX_WINDOW_MINUTES * 60_000L) span
    else DEFAULT_WINDOW_MINUTES * 60_000L
    val remaining = (left.toFloat() / total).coerceIn(0f, 1f)
    // Running accounts fill the ring forward (how much of the window has been used); cooling drains it.
    val ringFill = if (elapsedMs >= 0L) (elapsedMs.toFloat() / total).coerceIn(0f, 1f) else remaining
    val remainingText = fmtRemaining(left)

    val ring = mapOf(
        "ring" to InlineTextContent(
            Placeholder(fontSize, fontSize, PlaceholderVerticalAlign.TextCenter)
        ) {
            val track = dimText.copy(alpha = 0.35f)
            Canvas(Modifier.fillMaxSize()) {
                val stroke = size.minDimension * 0.17f
                val d = size.minDimension * 0.86f - stroke
                val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
                val arcSize = androidx.compose.ui.geometry.Size(d, d)
                drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
                drawArc(
                    p.text, -90f, 360f * ringFill, false, topLeft, arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
            }
        }
    )
    Text(
        buildAnnotatedString {
            appendInlineContent("ring", "o")
            withStyle(SpanStyle(color = p.text, fontWeight = FontWeight.Bold)) {
                append(if (elapsedMs >= 0L) " Running ${fmtElapsed(elapsedMs)}" else " $remainingText")
            }
            // Running shows only how long it has run; the reset time is for waiting / cooling.
            if (elapsedMs < 0L) withStyle(SpanStyle(color = dimText, fontWeight = FontWeight.Normal)) {
                append(" · ${fmtTime(resetAt)}")
            }
        },
        inlineContent = ring,
        fontSize = fontSize, lineHeight = lineHeight, maxLines = 1,
        modifier = Modifier.semantics {
            contentDescription = if (elapsedMs >= 0L) "Running for ${fmtElapsed(elapsedMs)}"
            else "Resets in $remainingText, at ${fmtTime(resetAt)}"
        }
    )
}

@Composable
internal fun IdleRow(
    a: Account,
    rowModifier: Modifier = Modifier,
    toggles: CardToggles = CardToggles(),
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .frostedCard(AppCardCorner)
            .pressable(onClick)
            .then(rowModifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (toggles.shows(CardPart.AVATAR)) {
            Box(Modifier.graphicsLayer { alpha = 0.55f }) { Avatar(a.photo, 34.dp, a.email.ifBlank { a.name }) }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                a.name, color = p.dimNameColor(), fontSize = 14.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (toggles.shows(CardPart.EMAIL)) {
                Text(
                    a.email, color = p.faint, fontSize = 11.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            // Last task stays visible on the front even while the account is not in use.
            if (toggles.shows(CardPart.TASK)) {
                Text(
                    if (a.displayTitle.isBlank()) "No task yet" else "Last: ${a.displayTitle}",
                    color = p.faint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (toggles.shows(CardPart.STATUS)) {
            StatusPill(StatusFilter.NOT_IN_USE)
            Spacer(Modifier.width(8.dp))
        }
        ChevronGlyph(p.faint)
    }
}

/** Group heading above a run of accounts. Same style as a group name on the Groups tab. */
@Composable
private fun GroupHeading(name: String) {
    val p = LocalPalette.current
    Text(
        name,
        color = p.nameColor(p.text), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 16.dp, bottom = 8.dp)
            .semantics { heading() }
    )
}

/**
 * Header of one provider's block of cards; tap it to fold or unfold the block.
 * Open: the provider name with the account count, no arrow (every card below already has one).
 * Folded: one rounded card with the logo, "5 accounts · 2 ready", a few avatars and an arrow,
 * in the same shape as the "Not in use" rows.
 */
@Composable
private fun ProviderHeader(
    name: String,
    members: List<Account>,
    now: Long,
    collapsed: Boolean,
    toggles: CardTogglesState,
    dupSuffix: Map<Long, String>,
    onToggle: () -> Unit
) {
    val p = LocalPalette.current
    val provider = members.firstOrNull()?.provider
    val n = members.size
    val noun = if (n == 1) "account" else "accounts"
    val state = if (collapsed) "Folded" else "Open"
    // The open heading and the folded stack trade places with a soft fade while the height eases.
    AnimatedContent(
        targetState = collapsed,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = {
            (fadeIn(pTween(FOLD_MS, delayMillis = FOLD_FADE_DELAY_MS, easing = FastOutSlowInEasing)) togetherWith
                fadeOut(pTween(FOLD_MS / 2, easing = FastOutSlowInEasing))) using
                SizeTransform(clip = false) { _, _ -> pTween(FOLD_MS, easing = FastOutSlowInEasing) }
        },
        label = "providerFold"
    ) { isCollapsed ->
    if (!isCollapsed) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .heightIn(min = 36.dp)
                .clip(AppCardShape)
                .pressable(Role.Button, onToggle)
                .padding(start = 4.dp, end = 4.dp)
                .semantics {
                    heading()
                    contentDescription = "$name, $n $noun. Tap to fold."
                    stateDescription = state
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                name, color = p.sub, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Text(
                "  \u00B7  $n", color = p.faint, fontSize = 14.sp, maxLines = 1
            )
        }
    } else {
        val ready = members.count { it.isReady(now) }
        val running = members.count { it.isRunning(now) }
        val cooling = members.count { it.isCooling(now) }
        val summary = buildList {
            add("$n $noun")
            if (ready > 0) add("$ready ready")
            if (running > 0) add("$running running")
            if (cooling > 0) add("$cooling cooling")
        }.joinToString(" \u00B7 ")
        FoldedStack(name, summary, provider, members, now, toggles, dupSuffix, onToggle)
    }
    }
}

/**
 * A folded run of cards drawn as a classic iOS stack: one rounded container with a heading row
 * (name, summary, arrow) and under it the FRONT card, which is the first card of the run in its
 * unfolded order, with up to two cards peeking out below it. The front card is taller than a
 * normal card and carries the avatar cluster with the count of the run. Tapping anywhere unfolds.
 */
@Composable
private fun FoldedStack(
    title: String,
    summary: String,
    provider: Provider?,
    members: List<Account>,
    now: Long,
    toggles: CardTogglesState,
    dupSuffix: Map<Long, String>,
    onToggle: () -> Unit
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .padding(top = 4.dp)
            .fillMaxWidth()
            .frostedCard(AppCardCorner)
            .pressable(Role.Button, onToggle)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)
            .semantics {
                heading()
                contentDescription = "$title, $summary. Tap to unfold."
                stateDescription = "Folded"
            }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (provider != null) {
                ProviderBadge(provider, 30.dp)
                Spacer(Modifier.width(10.dp))
            }
            // Title and count take all the free width, so the chevron always sits at the right end.
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    summary, color = p.faint, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            Spacer(Modifier.width(8.dp))
            ChevronGlyph(p.faint, rotation = 90f)
            // 14dp card padding + 8dp = the 22dp inset of the chevron on an account card.
            Spacer(Modifier.width(8.dp))
        }
        Spacer(Modifier.height(12.dp))
        StackDeck(members, now, toggles, dupSuffix)
    }
}

private val StackPeek = 7.dp

/** The front card plus the cards peeking out behind it. */
@Composable
private fun StackDeck(
    members: List<Account>,
    now: Long,
    toggles: CardTogglesState,
    dupSuffix: Map<Long, String>
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(CardRadius)
    val front = members.first()
    val layers = minOf(2, members.size - 1)
    val t = toggles.forGroup(front.group)
    val ready = front.resetAt <= now && !front.openRun
    val statusColor = if (ready) p.green else if (front.isRunning(now)) p.running else p.orange
    val dimText = if (p.dark) p.faint else p.sub
Box(Modifier.fillMaxWidth().padding(bottom = StackPeek * layers)) {
        // Deepest card first, so nearer ones draw over it. Each is narrower and a little lower.
        for (depth in layers downTo 1) {
            Box(
                Modifier
                    .matchParentSize()
                    .offset(y = StackPeek * depth)
                    .padding(horizontal = 10.dp * depth)
                    .clip(shape)
                    .background(p.level2.copy(alpha = if (depth == 1) 0.75f else 0.5f))
                    .hairlineBorder(shape)
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(p.level2)
                .hairlineBorder(shape)
                .drawBehind { drawRect(statusColor, size = Size(AccentBarWidth.toPx(), size.height)) }
                .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (t.shows(CardPart.AVATAR)) {
                    AvatarWithProvider(front, 40.dp, p.level2, t.shows(CardPart.LOGO))
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            front.name, color = p.nameColor(p.text), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        dupSuffix[front.id]?.let {
                            Text(it, color = dimText, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                        if (t.shows(CardPart.LOGO) && !t.shows(CardPart.AVATAR)) {
                            Spacer(Modifier.width(6.dp))
                            ProviderLogo(front.provider, 14.dp)
                        }
                    }
                    if (t.shows(CardPart.EMAIL)) {
                        Text(front.email, color = dimText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.width(8.dp))
                StatusText(
                    ready, front.resetAt, now, front.lastCheckIn,
                    showStatus = t.shows(CardPart.STATUS),
                    showWindow = t.shows(CardPart.WINDOW),
                    limited = front.limited,
                    openRun = front.openRun
                )
            }
            Spacer(Modifier.height(12.dp))
            // Bottom bar: the front account's task on the left, the avatar cluster + count on the right.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(AppCardShape)
                    .background(p.level1)
                    .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (t.shows(CardPart.TASK)) {
                    NotesGlyph(dimText, 16.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        front.displayTitle.ifBlank { "No task yet" },
                        color = if (front.displayTitle.isBlank()) p.faint else p.task,
                        fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                AvatarCluster(members)
            }
        }
    }
}

/** Up to three overlapping avatars of the stack, then "+N" for the rest (as on the old folded header). */
@Composable
private fun AvatarCluster(members: List<Account>) {
    val p = LocalPalette.current
    val n = members.size
    Row(horizontalArrangement = Arrangement.spacedBy((-8).dp), verticalAlignment = Alignment.CenterVertically) {
        members.take(3).forEach { a ->
            Box(Modifier.clip(CircleShape).background(p.level3).padding(1.5.dp)) {
                Avatar(a.photo, 24.dp, a.email.ifBlank { a.name })
            }
        }
        if (n > 3) {
            Box(
                Modifier.size(27.dp).clip(CircleShape).background(p.level3),
                contentAlignment = Alignment.Center
            ) { Text("+${n - 3}", color = p.sub, fontSize = 10.sp, fontWeight = FontWeight.Medium) }
        }
    }
}

/** The compact pill a card turns into while it is lifted. */
@Composable
private fun ReorderRow(a: Account) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(ReorderRowHeight)
            .clip(PillShape)
            .background(p.level3)
            .hairlineBorder(PillShape, active = true)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(a.photo, 32.dp, a.email.ifBlank { a.name })
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                a.name, color = if (a.active) p.nameColor(p.text) else p.dimNameColor(), fontSize = 14.sp,
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                a.email,
                color = p.faint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(12.dp))
    }
}
