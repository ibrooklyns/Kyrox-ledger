package com.kyrox.ledger

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext

/** One category of accounts. [name] is blank for accounts that have no group. */
internal class GroupSection(val name: String, val description: String, val members: List<Account>)

/**
 * Created groups come first, in the order they were made (empty ones included). Groups that
 * exist only as text on an account (typed in the account editor) follow, then one trailing
 * "No group" section (blank name) for accounts without a group.
 */
internal fun sectionsOf(accounts: List<Account>, groups: List<GroupInfo>, sort: GroupSort): List<GroupSection> {
    val out = ArrayList<GroupSection>()
    val seen = HashSet<String>()
    for (g in groups) {
        if (seen.add(g.name.lowercase())) {
            out.add(GroupSection(g.name, g.description, accounts.filter { it.group.equals(g.name, true) }))
        }
    }
    for (a in accounts) {
        if (a.group.isNotBlank() && seen.add(a.group.lowercase())) {
            out.add(GroupSection(a.group, "", accounts.filter { it.group.equals(a.group, true) }))
        }
    }
    // Sorting only reorders named groups; the "No group" section always stays last.
    val sorted = when (sort) {
        GroupSort.MANUAL -> out
        GroupSort.NAME -> out.sortedBy { it.name.lowercase() }
        GroupSort.SIZE -> out.sortedByDescending { it.members.size }
    }.toMutableList()
    val none = accounts.filter { it.group.isBlank() }
    if (none.isNotEmpty()) sorted.add(GroupSection("", "", none))
    return sorted
}

/** One pill's slot while the rail is being measured: where it sits in the scrolling row and how wide it is. */
private class PillSlotInfo(val name: String, val left: Float, val width: Float)

/**
 * Horizontally scrolling row of group pills at the top of the Accounts tab: "All", one pill per
 * group (a green dot when the group has an account that is ready) and a "+" pill to create a group.
 * [selected] is null for All, a blank string for accounts without a group, otherwise a group name.
 * Names are limited to [GROUP_NAME_MAX] characters when typed; a longer name from older data is
 * cut with an ellipsis so one pill never takes over the row.
 *
 * Reordering is press-and-hold, then drag: the held pill lifts and follows the finger, the other
 * pills wiggle (like iOS home-screen icons) and slide aside to open a gap, and on release the pill
 * glides into its slot. Near either edge the row auto-scrolls. Pinned pills can only be reordered
 * among themselves, and likewise the unpinned ones. Double-tapping a pill
 * opens its menu (Rename, Pin / Unpin, Hide).
 */
@Composable
internal fun GroupPillRail(
    sections: List<GroupSection>,
    selected: String?,
    now: Long,
    onSelect: (String?) -> Unit,
    onAddGroup: () -> Unit,
    onEditGroup: (String) -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val prefs = remember(context) { Prefs(context) }
    val haptic = rememberHaptic()
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val reduced = motionReduced(context)
    var menuGroup by remember { mutableStateOf<String?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var allMenuExpanded by remember { mutableStateOf(false) }
    var order by remember { mutableStateOf(prefs.groupPillOrder) }
    var hidden by remember { mutableStateOf(prefs.hiddenGroupPills) }
    var pinned by remember { mutableStateOf(prefs.pinnedGroupPills) }

    val named = sections.filter { it.name.isNotBlank() }
    val byName = named.associateBy { it.name.lowercase() }
    val activePins = pinned.filter { pin -> named.any { it.name.equals(pin, true) } }.take(3)
    val ordered = remember(named, order, hidden, pinned) {
        val base = named.sortedBy { section ->
            val i = order.indexOfFirst { it.equals(section.name, true) }
            if (i < 0) Int.MAX_VALUE else i
        }
        val visible = base.filterNot { s -> hidden.any { it.equals(s.name, true) } }
        val pinNames = activePins.filter { pin -> visible.any { it.name.equals(pin, true) } }
        pinNames.mapNotNull { byName[it.lowercase()] } + visible.filterNot { s -> pinNames.any { it.equals(s.name, true) } } +
            sections.filter { it.name.isBlank() }
    }
    // The pills that can be dragged: named, visible, pinned ones first (same order as on screen).
    val draggableNames = ordered.filter { it.name.isNotBlank() }.map { it.name }
    val pinCountNow = draggableNames.count { n -> activePins.any { it.equals(n, true) } }
    val draggableNow by rememberUpdatedState(draggableNames)
    val pinCountState by rememberUpdatedState(pinCountNow)

    // ---- drag state -------------------------------------------------------------------------------
    val gapPx = with(density) { 8.dp.toPx() }
    val edgePx = with(density) { 56.dp.toPx() }
    val moveSlopPx = with(density) { 6.dp.toPx() }
    val bounds = remember { mutableStateMapOf<String, Rect>() }      // measured slot per pill (lower-case name)
    var railW by remember { mutableIntStateOf(0) }
    var dragName by remember { mutableStateOf<String?>(null) }
    var dragDx by remember { mutableFloatStateOf(0f) }               // finger travel, in row content pixels
    var fromIdx by remember { mutableIntStateOf(-1) }
    var target by remember { mutableIntStateOf(-1) }                 // slot the held pill would drop into
    var snap by remember { mutableStateOf(emptyList<PillSlotInfo>()) }
    var snapPins by remember { mutableIntStateOf(0) }
    var settling by remember { mutableStateOf(false) }
    val settle = remember { Animatable(0f) }

    fun recomputeTarget() {
        val s = snap
        val from = fromIdx
        if (from !in s.indices) return
        val c = s[from].left + s[from].width / 2f + dragDx
        var idx = 0
        s.forEachIndexed { j, sl -> if (j != from && sl.left + sl.width / 2f < c) idx++ }
        // Pinned pills stay in the pinned block, the others in theirs.
        val lo = if (from < snapPins) 0 else snapPins
        val hi = if (from < snapPins) snapPins - 1 else s.size - 1
        val t = idx.coerceIn(lo, maxOf(lo, hi))
        if (t != target) {
            target = t
            haptic(Haptic.TICK)
        }
    }

    fun startDrag(name: String) {
        if (dragName != null || settling) return
        val names = draggableNow
        val slots = names.mapNotNull { n -> bounds[n.lowercase()]?.let { PillSlotInfo(n, it.left, it.width) } }
        val from = slots.indexOfFirst { it.name.equals(name, true) }
        if (slots.size != names.size || from < 0) return
        snap = slots
        snapPins = pinCountState
        fromIdx = from
        target = from
        dragDx = 0f
        dragName = name
        menuExpanded = false
        haptic(Haptic.START)
    }

    fun settleTotal(): Float {
        val s = snap
        val f = fromIdx
        val t = target
        if (f !in s.indices || t !in s.indices || t == f) return 0f
        return if (t > f) s[t].left + s[t].width - s[f].width - s[f].left else s[t].left - s[f].left
    }

    fun commit(from: Int, to: Int) {
        if (from == to) return
        val items = snap.map { it.name }.toMutableList()
        val moved = items.removeAt(from)
        items.add(to, moved)
        // Hidden groups are not on the rail: keep their saved place after the visible ones.
        order = (items + order.filterNot { o -> items.any { it.equals(o, true) } }).distinct()
        prefs.groupPillOrder = order
        if (from < snapPins) {
            val newPins = items.take(snapPins)
            pinned = newPins + pinned.filterNot { pn -> newPins.any { it.equals(pn, true) } }
            prefs.pinnedGroupPills = pinned
        }
    }

    fun endDrag(cancelled: Boolean) {
        val name = dragName ?: return
        if (settling) return
        val from = fromIdx
        if (cancelled) target = from
        scope.launch {
            settle.snapTo(dragDx)
            settling = true
            settle.animateTo(settleTotal(), spring(dampingRatio = 0.78f, stiffness = 520f))
            commit(from, target)
            // Everything below lands in the same frame as the new order, so nothing jumps.
            dragName = null
            settling = false
            dragDx = 0f
            fromIdx = -1
            target = -1
        }
    }

    fun shiftFor(j: Int): Float {
        val f = fromIdx
        val t = target
        val s = snap
        if (f !in s.indices || j == f) return 0f
        val w = s[f].width + gapPx
        return when {
            f < t && j in (f + 1)..t -> -w
            f > t && j in t until f -> w
            else -> 0f
        }
    }

    // Edge auto-scroll while a pill is held near the left or right end of the row.
    LaunchedEffect(dragName) {
        if (dragName == null) return@LaunchedEffect
        while (true) {
            delay(16)
            if (settling) continue
            val s = snap
            val f = fromIdx
            if (f !in s.indices) continue
            val vc = s[f].left + s[f].width / 2f + dragDx - scroll.value
            val speed = when {
                vc < edgePx -> -((edgePx - vc) / edgePx).coerceIn(0f, 1f) * 18f
                vc > railW - edgePx -> ((vc - (railW - edgePx)) / edgePx).coerceIn(0f, 1f) * 18f
                else -> 0f
            }
            if (speed != 0f) {
                val got = scroll.scrollBy(speed)
                if (got != 0f) {
                    dragDx += got
                    recomputeTarget()
                }
            }
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            // The row is 6dp taller on each side so a lifted or wiggling pill is not clipped, and
            // reports its normal height, so the page layout does not change.
            .layout { m, c ->
                val pad = 6.dp.roundToPx()
                val pl = m.measure(c)
                layout(pl.width, pl.height - pad * 2) { pl.place(0, -pad) }
            }
            .onSizeChanged { railW = it.width }
            .horizontalScroll(scroll, enabled = dragName == null)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            GroupPill(
                "All", selected == null, dot = false,
                onClick = { if (dragName == null) onSelect(null) },
                // Always opens, even with nothing hidden, so the double tap never feels dead.
                onDoubleClick = { if (dragName == null) { haptic(Haptic.SELECT); allMenuExpanded = true } }
            )
            if (allMenuExpanded) {
                PopupMenuCard(onDismiss = { allMenuExpanded = false }, offsetY = 40.dp) {
                    // Only hidden pills are listed, each ticked. Unticking one shows its pill again and
                    // takes it off this list.
                    val hiddenGroups = named
                        .filter { sec -> hidden.any { it.equals(sec.name, true) } }
                        .sortedBy { sec ->
                            val i = order.indexOfFirst { it.equals(sec.name, true) }
                            if (i < 0) Int.MAX_VALUE else i
                        }
                    if (hiddenGroups.isEmpty()) {
                        PopupMenuNote("No hidden tabs")
                    } else {
                        PopupMenuNote(if (hiddenGroups.size == 1) "Hidden tab" else "Hidden tabs")
                        hiddenGroups.forEach { sec ->
                            PopupMenuCheckItem(sec.name, checked = true) {
                                haptic(Haptic.SELECT)
                                hidden = hidden.filterNot { it.equals(sec.name, true) }
                                prefs.hiddenGroupPills = hidden
                            }
                        }
                    }
                }
            }
        }
        ordered.forEach { section ->
            val label = section.name.ifBlank { "No group" }
            val isSel = selected != null && selected.equals(section.name, true)
            val isNamed = section.name.isNotBlank()
            val key = section.name.lowercase()
            val holding = dragName != null
            val isDragged = holding && dragName?.equals(section.name, true) == true
            val snapIdx = if (holding && isNamed) snap.indexOfFirst { it.name.equals(section.name, true) } else -1
            // Every named pill except the held one slides aside and wiggles while a drag is on.
            val reacting = holding && isNamed && !isDragged && snapIdx >= 0
            PillSlot(
                modifier = if (!isNamed) Modifier else Modifier
                    .onGloballyPositioned { if (dragName == null) bounds[key] = it.boundsInParent() }
                    // Before graphicsLayer, so the finger is measured in the pill's untransformed space.
                    .pointerInput(key) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { startDrag(section.name) },
                            onDrag = { change, amount ->
                                if (dragName?.equals(section.name, true) == true && !settling) {
                                    change.consume()
                                    dragDx += amount.x
                                    recomputeTarget()
                                }
                            },
                            onDragEnd = { endDrag(false) },
                            onDragCancel = { endDrag(true) }
                        )
                    },
                isDragged = isDragged,
                reacting = reacting,
                wiggle = reacting && !reduced,
                seed = if (snapIdx >= 0) snapIdx else 0,
                shiftTarget = if (reacting) shiftFor(snapIdx) else 0f,
                dragOffset = { if (settling) settle.value else dragDx }
            ) {
                GroupPill(
                    label, isSel, dot = section.members.any { it.isReady(now) },
                    onClick = { if (dragName == null) onSelect(section.name) },
                    // Named pills use press-and-hold to drag (see the rail's pointerInput); a double tap
                    // opens the menu below.
                    onDoubleClick = {
                        if (dragName == null) {
                            haptic(Haptic.SELECT)
                            menuGroup = section.name
                            menuExpanded = true
                        }
                    }
                )
                if (menuExpanded && menuGroup == section.name) {
                    val isPinned = activePins.any { it.equals(section.name, true) }
                    PopupMenuCard(onDismiss = { menuExpanded = false }, offsetY = 40.dp) {
                        PopupMenuItem("Rename group") { menuExpanded = false; onEditGroup(section.name) }
                        PopupMenuItem(
                            "${if (isPinned) "Unpin" else "Pin"} group",
                            color = if (isPinned || activePins.size < 3) null else p.sub
                        ) {
                            if (isPinned || activePins.size < 3) {
                                pinned = if (isPinned) activePins.filterNot { it.equals(section.name, true) }
                                    else activePins + section.name
                                prefs.pinnedGroupPills = pinned
                            }
                            menuExpanded = false
                        }
                        PopupMenuItem("Hide pill") {
                            hidden = hidden + section.name
                            prefs.hiddenGroupPills = hidden
                            menuExpanded = false
                            if (selected.equals(section.name, true)) onSelect(null)
                        }
                    }
                }
            }
            // Thin divider after the last pinned pill, only when unpinned pills follow it.
            if (pinCountNow > 0 && isNamed && section.name.equals(draggableNames.getOrNull(pinCountNow - 1), true) &&
                ordered.size > pinCountNow
            ) {
                Box(
                    Modifier.width(1.dp).height(20.dp).background(p.sep)
                        .semantics { contentDescription = "End of pinned groups" }
                )
            }
        }
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(p.insetSurface).hairlineBorder(CircleShape)
                .pressable(Role.Button, onAddGroup).semantics { contentDescription = "Create group" },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Add, contentDescription = null, tint = p.sub, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * Wrapper that gives a pill its drag look: the held pill lifts (scale + shadow) and follows the finger
 * ([dragOffset]); the other pills slide by [shiftTarget] to open a gap and, when [wiggle] is on, rock
 * a few degrees, each with its own rhythm so they never move in lockstep.
 */
@Composable
private fun PillSlot(
    modifier: Modifier,
    isDragged: Boolean,
    reacting: Boolean,
    wiggle: Boolean,
    seed: Int,
    shiftTarget: Float,
    dragOffset: () -> Float,
    content: @Composable () -> Unit
) {
    val shift by animateFloatAsState(shiftTarget, spring(dampingRatio = 0.8f, stiffness = 520f), label = "pillShift")
    val lift by animateFloatAsState(if (isDragged) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 600f), label = "pillLift")
    val tilt: State<Float>? = if (wiggle) {
        rememberInfiniteTransition(label = "pillWiggle").animateFloat(
            initialValue = -3.2f, targetValue = 3.2f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 105 + (seed % 3) * 17, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
                initialStartOffset = StartOffset((seed * 37) % 100)
            ),
            label = "pillTilt"
        )
    } else null
    val shadowShape = RoundedCornerShape(50)
    Box(
        modifier
            .zIndex(if (isDragged) 1f else 0f)
            .graphicsLayer {
                translationX = if (isDragged) dragOffset() else if (reacting) shift else 0f
                val s = 1f + 0.07f * lift
                scaleX = s
                scaleY = s
                rotationZ = tilt?.value ?: 0f
                shadowElevation = 10.dp.toPx() * lift
                shape = shadowShape
                clip = false
            }
    ) { content() }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun GroupPill(label: String, selected: Boolean, dot: Boolean, onClick: () -> Unit, onDoubleClick: (() -> Unit)? = null) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val shape = RoundedCornerShape(50)
    val selectedBg = if (p.dark) Color(0x33FFFFFF) else Color(0x14000000)
    Row(
        Modifier
            .height(36.dp)
            .widthIn(max = 168.dp)
            .clip(shape)
            .background(if (selected) selectedBg else p.insetSurface)
            .hairlineBorder(shape, active = selected)
            .combinedClickable(
                role = Role.Button,
                onClick = { haptic(Haptic.SELECT); onClick() },
                onDoubleClick = onDoubleClick
            )
            .semantics {
                this.selected = selected
                contentDescription = "Group $label" + if (dot) ", has ready accounts" else ""
            }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = if (selected) p.onSel else p.sub,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (dot) {
            Spacer(Modifier.width(7.dp))
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(p.green)
            )
        }
    }
}

/**
 * Line under the pills. For All it reads "All accounts, flat list" with an Add an account / Card details menu; for a
 * group it shows the group's name, size and description with the Edit / Delete / Export / Card details menu.
 * "No group" is not a real group, so it has no menu.
 */
@Composable
internal fun GroupCaption(
    section: GroupSection?,
    groupCount: Int,
    allLabel: String = "All accounts, flat list",
    /** Flat list only: tapping the caption folds / unfolds the Available and Waiting stacks. Null = plain text. */
    onTapAll: (() -> Unit)? = null,
    onEditGroup: (String) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onExportGroup: (String) -> Unit,
    toggles: CardTogglesState,
    onGroupToggle: (String, CardPart, Boolean) -> Unit,
    onUseGlobalToggles: (String) -> Unit,
    onAddAccount: () -> Unit = {},
    onGlobalToggle: (CardPart, Boolean) -> Unit = { _, _ -> }
) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            val text = when {
                section == null -> allLabel
                else -> {
                    val n = section.members.size
                    section.name.ifBlank { "No group" } + " · $n " + if (n == 1) "account" else "accounts"
                }
            }
            Text(
                text, color = p.sub, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .then(
                        if (section == null && onTapAll != null)
                            Modifier.fillMaxWidth().heightIn(min = 36.dp).wrapContentHeight(Alignment.CenterVertically).pressable(onTapAll)
                        else Modifier
                    )
                    .semantics { heading() }
            )
            if (section != null && section.description.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    section.description, color = lerp(p.sub, p.text, 0.25f), fontSize = 13.sp,
                    lineHeight = 18.sp, maxLines = 3, overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (section == null) {
            AllMenuButton(toggles, onAddAccount, onGlobalToggle)
        } else if (section.name.isNotBlank()) {
            GroupMenuButton(
                section.name, section.members.size, onEditGroup, onDeleteGroup, onExportGroup,
                toggles, onGroupToggle, onUseGlobalToggles
            )
        }
    }
}

/**
 * The three-dot menu on the All pill. There is no group to edit, delete or export, so it offers
 * Add an account and Card details (the global setting every group follows unless it has its own).
 */
@Composable
internal fun AllMenuButton(
    toggles: CardTogglesState,
    onAddAccount: () -> Unit,
    onToggle: (CardPart, Boolean) -> Unit
) {
    val p = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    var showToggles by remember { mutableStateOf(false) }
    Box {
        // Same 36dp circle, 48dp touch area and right edge as the header's + button.
        RoundIconButton(
            { open = true }, description = "Options for all accounts", hit = 48.dp,
            modifier = Modifier.offset(x = 6.dp)
        ) { MoreGlyph(packAccent(p), 18.dp) }
        if (open) {
            PopupMenuCard(onDismiss = { open = false }, offsetY = 43.dp, endInset = 19.dp) {
                PopupMenuItem("Add an account") { open = false; onAddAccount() }
                PopupMenuItem("Card details") { open = false; showToggles = true }
            }
        }
    }
    if (showToggles) {
        GroupTogglesDialog(
            group = "",
            toggles = toggles.global,
            hasOwn = false,
            onChange = onToggle,
            onUseGlobal = {},
            onDismiss = { showToggles = false },
            global = true
        )
    }
}

/**
 * The three-dot menu for a group: Edit (opens the group editor), Delete (asks first; the group's
 * accounts are kept and become ungrouped) and Export (CSV of the group's accounts with their last task).
 */
@Composable
internal fun GroupMenuButton(
    name: String,
    accountCount: Int,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit,
    onExport: (String) -> Unit,
    toggles: CardTogglesState,
    onToggle: (String, CardPart, Boolean) -> Unit,
    onUseGlobal: (String) -> Unit
) {
    val p = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showToggles by remember { mutableStateOf(false) }
    Box {
        // Same 36dp circle, 48dp touch area and right edge as the header's + button.
        RoundIconButton(
            { open = true }, description = "Options for group $name", hit = 48.dp,
            modifier = Modifier.offset(x = 6.dp)
        ) { MoreGlyph(packAccent(p), 18.dp) }
        if (open) {
            PopupMenuCard(onDismiss = { open = false }, offsetY = 43.dp, endInset = 19.dp) {
                PopupMenuItem("Edit") { open = false; onEdit(name) }
                PopupMenuItem("Delete", p.red) { open = false; confirmDelete = true }
                PopupMenuItem("Export") { open = false; onExport(name) }
                PopupMenuDivider()
                PopupMenuItem("Card details") { open = false; showToggles = true }
            }
        }
    }
    if (showToggles) {
        GroupTogglesDialog(
            group = name,
            toggles = toggles.forGroup(name),
            hasOwn = toggles.perGroup.containsKey(name.trim().lowercase()),
            onChange = { part, on -> onToggle(name, part, on) },
            onUseGlobal = { onUseGlobal(name) },
            onDismiss = { showToggles = false }
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete group?",
            message = if (accountCount == 0) "\"$name\" will be removed."
            else "\"$name\" will be removed. Its $accountCount ${if (accountCount == 1) "account is" else "accounts are"} " +
                "kept and become ungrouped.",
            confirmLabel = "Delete",
            onConfirm = { confirmDelete = false; onDelete(name) },
            onDismiss = { confirmDelete = false }
        )
    }
}

/** Nav-bar icon for the Groups tab: three stacked rounded bars. */
@Composable
fun GroupsGlyph(color: Color, size: Dp = 24.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val h = s * 0.2f
        val r = CornerRadius(h * 0.4f, h * 0.4f)
        listOf(0.14f, 0.40f, 0.66f).forEach { y ->
            drawRoundRect(color, Offset(s * 0.12f, s * y), Size(s * 0.76f, h), r)
        }
    }
}

/** Sort icon: an up arrow and a down arrow side by side. */
@Composable
fun SortGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val w = s * 0.11f
        fun arrow(x: Float, up: Boolean) {
            val y0 = s * 0.14f
            val y1 = s * 0.86f
            drawLine(color, Offset(x, y0), Offset(x, y1), strokeWidth = w, cap = StrokeCap.Round)
            val tip = if (up) y0 else y1
            val back = if (up) y0 + s * 0.2f else y1 - s * 0.2f
            drawLine(color, Offset(x, tip), Offset(x - s * 0.16f, back), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(color, Offset(x, tip), Offset(x + s * 0.16f, back), strokeWidth = w, cap = StrokeCap.Round)
        }
        arrow(s * 0.3f, up = true)
        arrow(s * 0.7f, up = false)
    }
}

private val TipBlueDark = Color(0xFF0A84FF)
private val TipBlueLight = Color(0xFF007AFF)

/**
 * Removable notice shown on the Accounts tab while no group exists yet. "Create a group" opens the
 * group editor; the X closes the notice for good (see Prefs.groupTipDismissed). The caller stops
 * showing it as soon as a group exists.
 */
@Composable
internal fun GroupTip(onCreate: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(24.dp)
    val blue = if (p.dark) TipBlueDark else TipBlueLight
    // Readable on the tinted fill: lighter blue on dark themes, deeper blue on light.
    val ink = if (p.dark) lerp(blue, Color.White, 0.4f) else lerp(blue, Color.Black, 0.25f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(blue.copy(alpha = if (p.dark) 0.16f else 0.10f))
            .hairlineBorder(shape, blue.copy(alpha = 0.35f))
            .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Getting crowded?", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() }
            )
            Box(
                Modifier
                    .size(44.dp)
                    .pressable(Role.Button, onDismiss)
                    .semantics { contentDescription = "Dismiss tip" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Close, contentDescription = null,
                    tint = ink, modifier = Modifier.size(18.dp)
                )
            }
        }
        Text(
            "Group accounts like Work or Personal to find them faster.",
            color = ink, fontSize = 13.sp, lineHeight = 17.sp,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            "Create a group", color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .padding(top = 2.dp, bottom = 4.dp)
                .pressable(Role.Button, onCreate)
                .padding(end = 12.dp, top = 6.dp, bottom = 6.dp)
        )
    }
}

/**
 * "+ 15 more below": floats above the nav bar while accounts are cut off at the bottom of the list.
 * Tapping it scrolls the list down by most of a screen; it disappears at the end of the list.
 */
@Composable
internal fun MoreBelowPill(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    // Same material as the nav bar: BlurPanel(tinted) uses the nav bar's tint, so the Transparency setting,
    // the accent and the live blur all follow the nav bar. Under power save it becomes a plain solid panel.
    // The outer box is the 48dp touch area; the drawn pill inside keeps its size.
    Box(
        modifier
            .heightIn(min = 48.dp)
            .pressable(Role.Button, onClick)
            .semantics {
                contentDescription =
                    "$count more ${if (count == 1) "account" else "accounts"} below, tap to scroll down"
            },
        contentAlignment = Alignment.Center
    ) {
        Box(contentAlignment = Alignment.Center) {
            BlurPanel(Modifier.matchParentSize(), pill = true, tinted = true)
            Text(
                "+ $count more below",
                color = p.contentAccent ?: p.sub, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
            )
        }
    }
}

/** What the Accounts tab asks the overlay layer to float above the nav bar. */
internal class MoreBelowState(val count: Int, val onClick: () -> Unit)

/**
 * The "+ N more below" pill is drawn by [OverlayLayer], not by the Accounts page: the live blur copies the
 * page layer, so a blurred panel inside the page layer would copy itself. The page publishes the state here.
 */
internal object MoreBelowHost {
    var state by androidx.compose.runtime.mutableStateOf<MoreBelowState?>(null)
}
