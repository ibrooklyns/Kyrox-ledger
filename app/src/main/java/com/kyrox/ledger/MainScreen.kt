package com.kyrox.ledger

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInParent
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private enum class LedgerTabView { NOW, LOG }

@Composable
private fun rememberNow(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(15_000)
            value = System.currentTimeMillis()
        }
    }
    return now
}

/**
 * Layer 1: the pages themselves. This is the view that nav bar and sheets blur live,
 * so it carries the background art and nothing that floats above it.
 */
@Composable
fun ContentLayer(vm: MainViewModel) {
    val p = LocalPalette.current
    val accounts by vm.accounts.collectAsState()
    val history by vm.history.collectAsState()
    val threads by vm.threads.collectAsState()
    val checkpoints by vm.checkpoints.collectAsState()
    val bookings by vm.bookings.collectAsState()
    val loaded by vm.loaded.collectAsState()
    val theme by vm.theme.collectAsState()
    val sort by vm.sort.collectAsState()
    val pickEvents by vm.pickEvents.collectAsState()
    val ratings by vm.ratings.collectAsState()
    val isPro by vm.isPro.collectAsState()
    val showUpNext by vm.showUpNext.collectAsState()
    val noTaskStrip by vm.noTaskStrip.collectAsState()
    val passedTo by vm.passedTo.collectAsState()
    val dormantDays by vm.dormantDays.collectAsState()
    val cycle by vm.cycleMinutes.collectAsState()
    val tab by vm.tab.collectAsState()
    val ledgerAccount by vm.ledgerAccount.collectAsState()
    val ledgerOpenAllVersion by vm.ledgerOpenAllVersion.collectAsState()
    val ledgerLogOpenVersion by vm.ledgerLogOpenVersion.collectAsState()
    val ledgerNowOpenVersion by vm.ledgerNowOpenVersion.collectAsState()
    var ledgerView by rememberSaveable { mutableStateOf(LedgerTabView.NOW) }
    LaunchedEffect(ledgerLogOpenVersion) {
        if (ledgerLogOpenVersion > 0) ledgerView = LedgerTabView.LOG
    }
    LaunchedEffect(ledgerNowOpenVersion) {
        if (ledgerNowOpenVersion > 0) ledgerView = LedgerTabView.NOW
    }
    val groups by vm.groups.collectAsState()
    val groupSort by vm.groupSort.collectAsState()
    val cardToggles by vm.cardToggles.collectAsState()
    val sheets by vm.sheets.collectAsState()
    val filter by vm.filter.collectAsState()
    val reorder by vm.reorder.collectAsState()
    val demoMode by vm.demoMode.collectAsState()
    val demoPad by animateDpAsState(if (demoMode) DemoBannerHeight else 0.dp, pTween(200), label = "demoPad")
    // Power ratings are a Pro feature, but demo mode shows every feature (it never changes the real Pro state).
    val ratingsOn = isPro || demoMode
    val llm by vm.llmFilter.collectAsState()
    val resetSummary by vm.resetSummary.collectAsState()
    val prompts by vm.prompts.collectAsState()
    val now = rememberNow()
    // Each tab keeps its own saved state (scroll positions, open sections, selections) while another
    // tab is showing, so leaving a tab and coming back finds it exactly as it was.
    val tabState = rememberSaveableStateHolder()
    // Keep each Ledger sub-view's scroll, search and filter state when switching Now / Log.
    val ledgerViewState = rememberSaveableStateHolder()

    // Nav bar auto-hide: one scroll listener over every tab (see NavAutoHide.kt). Not used with a screen
    // reader's touch exploration, where a bar that slides away would be hard to find again.
    val navAutoHide by vm.navAutoHide.collectAsState()
    val appContext = LocalContext.current
    val touchExploring = remember {
        (appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
            ?.isTouchExplorationEnabled == true
    }
    val hideActive = navAutoHide && !touchExploring
    val hideDensity = LocalDensity.current
    val hideConnection = remember(hideDensity) {
        NavAutoHideConnection(with(hideDensity) { NavAutoHide.Distance.toPx() })
    }
    // Always start a tab, and always turn the feature off, with the bar showing.
    LaunchedEffect(tab, hideActive) { NavAutoHide.offset = 0f; BlurActivity.poke() }

    // Back from any other tab returns to Accounts (the home tab); only Accounts lets back close the app.
    BackHandler(enabled = tab != MainTab.ACCOUNTS && sheets.isEmpty()) { vm.selectTab(MainTab.ACCOUNTS) }

    // Back (button or gesture) leaves reorder mode instead of closing the app. A sheet that is open
    // registers its own back handler later, so it still closes first.
    BackHandler(enabled = reorder && sheets.isEmpty()) { vm.setReorder(false) }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // The page behind dialogs, cards and sheets gets only a VERY slight blur (PageBlur in Blur.kt), so it stays
    // readable like iOS; the glass itself does the real blurring (see BlurPanel).
    val blurRadius by animateDpAsState(
        if (sheets.any { it !is Sheet.Time } || OpenSheets.count > 0 || OpenDialogs.count > 0 || ProjectEditorHost.request != null || TaskLaunchPadHost.request != null) PageBlur else 0.dp, pTween(70), label = "blur"
    )
    val sheetBlur =
        if (!PowerSave.on && Build.VERSION.SDK_INT >= 31 && blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier
    Box(
        Modifier
            .fillMaxSize()
            .then(sheetBlur)
            .appBackground(p)
    ) {
        // The orange demo banner (overlay layer) sits right under the status bar; make room for it.
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = demoPad)
                .then(if (hideActive) Modifier.nestedScroll(hideConnection) else Modifier)
        ) {
        tabState.SaveableStateProvider(tab.name) {
        when (tab) {
            MainTab.ACCOUNTS -> CompositionLocalProvider(
                LocalRatingEnv provides remember(ratings, ratingsOn) {
                    RatingEnv(
                        // Power rating is a Pro feature: free users get no power tab.
                        enabled = ratingsOn,
                        power = powerByAccount(ratings),
                        onRate = { vm.push(Sheet.Rate(it)) },
                        onHistory = { vm.push(Sheet.RatingHistory(it)) }
                    )
                }
            ) { AccountsScreen(
                pendingRating = remember(accounts, ratings, now / 60_000L, ratingsOn) { if (ratingsOn) pendingWindow(accounts, ratings, now) else null },
                onRateNow = { vm.push(Sheet.Rate(it.id)) },
                onRateLater = { vm.rateWindow(WindowRating(it.id, it.currentCheckInId, System.currentTimeMillis())) },
                accounts = accounts,
                groups = groups,
                groupSort = groupSort,
                loaded = loaded,
                now = now,
                filter = filter,
                sort = sort,
                reorder = reorder,
                onOpenDetails = { vm.push(Sheet.Detail(it.id)) },
                onCheckIn = { a, task -> vm.checkIn(a.id, task, via = HistoryVia.CARD) },
                onCancelCheckIn = { a -> vm.cancelCheckIn(a.id) },
                onSetTime = { vm.push(Sheet.Time(it.id)) },
                onClearTimer = { vm.clearTimer(it.id) },
                onHandoff = { vm.requestHandoff(it.id) },
                onMarkLimited = { vm.markLimited(it.id) },
                handoffPaths = remember(history, accounts) { HandoffPaths(history, accounts) },
                onShowPath = { vm.push(Sheet.HandoffPath(it.id)) },
                onTask = { a, text -> vm.setLastTask(a.id, text) },
                onFinishTask = { a, task -> vm.finishTaskEdit(a.id, task) },
                onAdd = { vm.push(Sheet.Editor(null)) },
                onFilter = { vm.push(Sheet.Filter) },
                onSort = { vm.push(Sheet.Sort) },
                onToggleReorder = { vm.setReorder(!reorder) },
                onCommitLayout = { vm.commitLayout(it) },
                onAddGroup = { vm.push(Sheet.Group(null)) },
                onEditGroup = { vm.push(Sheet.Group(it)) },
                onDeleteGroup = { vm.deleteGroup(it) },
                toggles = cardToggles,
                demoMode = demoMode,
                onGroupToggle = { g, part, on -> vm.setGroupToggle(g, part, on) },
                onUseGlobalToggles = { vm.clearGroupToggles(it) },
                onGlobalToggle = { part, on -> vm.setGlobalToggle(part, on) },
                onToast = { vm.showToast(it) },
                cycleMinutes = cycle,
                pickEvents = pickEvents,
                onUpNextCheckIn = { a, task -> vm.checkIn(a.id, task, source = PickKind.UP_NEXT) },
                onUpNextSwipe = { a -> vm.logUpNextSwipe(a.id) },
                showUpNext = showUpNext,
                dormantDays = dormantDays,
                noTaskStrip = noTaskStrip,
                passedTo = passedTo,
                onPassedToHandled = { vm.consumePassedTo(it) }
            ) }
            MainTab.LEDGER -> Column(Modifier.fillMaxSize()) {
                // Tasks are the Ledger. The round button at the top right (where the other tabs have their +)
                // opens the activity log; inside the log the same button goes back to the tasks.
                val ledgerLogButton: @Composable () -> Unit = {
                    RoundIconButton(
                        { ledgerView = LedgerTabView.LOG },
                        description = "Activity log", hit = 48.dp,
                        modifier = Modifier.offset(x = 6.dp)
                    ) {
                        Icon(
                            androidx.compose.material.icons.Icons.Outlined.History, contentDescription = null,
                            tint = packAccent(LocalPalette.current), modifier = Modifier.size(20.dp)
                        )
                    }
                }
                val ledgerTasksButton: @Composable () -> Unit = {
                    RoundIconButton(
                        { ledgerView = LedgerTabView.NOW },
                        description = "Back to tasks", hit = 48.dp,
                        modifier = Modifier.offset(x = 6.dp)
                    ) {
                        Icon(
                            androidx.compose.material.icons.Icons.Outlined.Checklist, contentDescription = null,
                            tint = packAccent(LocalPalette.current), modifier = Modifier.size(20.dp)
                        )
                    }
                }
                // The system back gesture leaves the log for the tasks (a sheet on top still closes first).
                BackHandler(enabled = ledgerView == LedgerTabView.LOG && sheets.isEmpty()) { ledgerView = LedgerTabView.NOW }
                Box(Modifier.fillMaxSize()) {
                    ledgerViewState.SaveableStateProvider(ledgerView.name) {
                        if (ledgerView == LedgerTabView.NOW) {
                            LedgerScreen(
                                accounts = accounts,
                                groups = groups,
                                history = history,
                                threads = threads,
                                now = now,
                                groupSort = groupSort,
                                onOpenAccount = { vm.push(Sheet.Detail(it)) },
                                accountFocus = ledgerAccount,
                                openAllVersion = ledgerOpenAllVersion,
                                onClearAccountFocus = { vm.clearLedgerAccount() },
                                headerAction = ledgerLogButton
                            )
                        } else {
                            LedgerLogScreen(
                                accounts = accounts,
                                history = history,
                                now = now,
                                accountFocus = ledgerAccount,
                                onOpenAccount = { vm.push(Sheet.Detail(it)) },
                                onClearAccountFocus = { vm.clearLedgerAccount() },
                                headerAction = ledgerTasksButton
                            )
                        }
                    }
                }
            }
            MainTab.PROMPTS -> PromptBoardScreen(
                prompts = prompts,
                vm = vm,
                onNew = { vm.push(Sheet.PromptEditor(null, it)) },
                onEdit = { vm.push(Sheet.PromptEditor(it)) },
                onToast = { vm.showToast(it) }
            )
            MainTab.PROJECTS -> ProjectsScreen(accounts = accounts, groups = groups, demoMode = demoMode)
            MainTab.SETTINGS -> SettingsScreen(
                vm = vm,
                theme = theme,
                cycleMinutes = cycle
            )
        }
        }
        }

        // Solid bar behind the status bar so scrolling content never runs under the clock.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(topInset)
                .background(p.bg)
        )
    }
}

/** Layer 2: everything that floats above the pages (nav bar, sheets, toast). */
@Composable
fun OverlayLayer(vm: MainViewModel) {
    val p = LocalPalette.current
    val accounts by vm.accounts.collectAsState()
    val history by vm.history.collectAsState()
    val threads by vm.threads.collectAsState()
    val cycle by vm.cycleMinutes.collectAsState()
    val tab by vm.tab.collectAsState()
    val groups by vm.groups.collectAsState()
    val groupSort by vm.groupSort.collectAsState()
    val sheets by vm.sheets.collectAsState()
    val filter by vm.filter.collectAsState()
    val sort by vm.sort.collectAsState()
    val pickEvents by vm.pickEvents.collectAsState()
    val ratings by vm.ratings.collectAsState()
    val isPro by vm.isPro.collectAsState()
    val toast by vm.toast.collectAsState()
    val toastUndo by vm.toastUndo.collectAsState()
    val demoMode by vm.demoMode.collectAsState()
    val demoSplash by vm.demoSplash.collectAsState()
    val now = rememberNow()
    val noTaskStripOn by vm.noTaskStrip.collectAsState()
    val noTaskDots = if (noTaskStripOn) noTaskDotStates(accounts, now) else emptyList()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(if (toastUndo?.message == toast) 4500 else 2400)
            vm.clearToast()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = sheets.isEmpty() && OpenSheets.count == 0 && OpenDialogs.count == 0 && !imeOpen,
            enter = fadeIn(pTween(200)),
            exit = fadeOut(pTween(120)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            GlassTabBar(
                selected = tab,
                onSelect = { vm.selectTab(it) },
                noTaskDots = noTaskDots,
                modifier = Modifier
                    // offset (not graphicsLayer) so the bar's live blur re-reads its position as it moves.
                    .offset { IntOffset(0, (NavAutoHide.Distance.toPx() * NavAutoHide.offset).roundToInt()) }
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .fillMaxWidth()
            )
        }

        if (demoMode) DemoBadge(Modifier.align(Alignment.TopStart))

        // The Prompt writer's pencil button lives here, not in the Prompt Board page: the live blur copies the
        // page layer, so a blurred button inside the page would copy itself and show as plain translucent.
        if (tab == MainTab.PROMPTS) PromptWriterFab(vm)

        TaskLaunchPadHost.request?.let { r ->
            key(r) { TaskLaunchPadSheet(r, accounts, groups, vm, onDismiss = { r.onSave(); TaskLaunchPadHost.request = null }) }
        }

        ProjectEditorHost.request?.let { r ->
            key(r) {
                ProjectEditorDialog(r.project, accounts, groups, onDismiss = { r.onDismiss(); ProjectEditorHost.request = null }, onSave = r.onSave, onDelete = r.onDelete)
            }
        }

        sheets.forEach { sheet ->
            key(sheet) {
                val pop = { vm.pop() }
                when (sheet) {
                    is Sheet.Detail -> DetailSheet(sheet.id, accounts, history, now, vm, { vm.push(it) }, pop)
                    is Sheet.Editor -> EditorSheet(sheet.id, accounts, vm, pop)
                    is Sheet.CheckIn -> CheckInSheet(sheet.id, accounts, history, cycle, vm, pop)
                    is Sheet.Time -> TimeSheet(sheet.id, accounts, vm, pop)
                    is Sheet.Handoff -> HandoffSheet(sheet.id, accounts, now, cycle, pickEvents, vm, pop, sheet.preferredTargetId, threads, history, groups, groupSort)
                    is Sheet.HandoffPath -> HandoffPathDialog(sheet.id, accounts, history, now, pop)
                    is Sheet.Activity -> ActivitySheet(
                        sheet.accountId, sheet.firstTs, accounts, groups, groupSort, history, threads, now,
                        { vm.push(it) }, pop
                    )
                    is Sheet.Paste -> PasteSheet(vm, pop)
                    is Sheet.PromptEditor -> PromptEditorSheet(sheet.id, sheet.prefill, vm, pop)
                    is Sheet.SaveCheckpoint -> SaveCheckpointSheet(sheet.text, vm, pop)
                    is Sheet.Filter -> FilterSheet(accounts, filter, sort, now, vm, pop)
                    is Sheet.Group -> GroupSheet(sheet.name, accounts, groups, now, vm, pop)
                    is Sheet.Sort -> SortSheet(groups, sort, groupSort, vm, pop)
                    is Sheet.SortGroups -> SortGroupsSheet(groups, accounts, groupSort, vm, pop)
                    is Sheet.Rate -> if (isPro || demoMode) RatingSheet(sheet.id, accounts, ratings, vm, pop) else ProSheet(vm, pop)
                    is Sheet.RatingHistory -> if (isPro || demoMode) RatingHistorySheet(sheet.id, accounts, ratings, pop) else ProSheet(vm, pop)
                    is Sheet.Pro -> ProSheet(vm, pop)
                }
            }
        }

        val message = toast
        if (message != null) {
            key(message) {
                AnimatedVisibility(
                    visibleState = remember { MutableTransitionState(false).apply { targetState = true } },
                    enter = fadeIn(pTween(180)) + slideInVertically(pTween(220)) { it / 2 },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        // Sinks with the nav bar so it doesn't float over an empty gap.
                        .offset { IntOffset(0, (70.dp.toPx() * NavAutoHide.offset).roundToInt()) }
                        .padding(bottom = bottomInset + 84.dp, start = 24.dp, end = 24.dp)
                ) {
                    val undo = toastUndo?.takeIf { it.message == message }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (p.dark) Color(0xEBF2F2F7) else Color(0xEB222226))
                            .hairlineBorder(RoundedCornerShape(50))
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            message,
                            color = if (p.dark) Color.Black else Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                        if (undo != null) {
                            Spacer(Modifier.width(14.dp))
                            Text(
                                "Undo",
                                color = p.accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.pressable {
                                    undo.action()
                                    vm.clearToast()
                                }
                            )
                        }
                    }
                }
            }
        }

        // Topmost: blocks all input while demo mode switches.
        DemoSwitchSplash(demoSplash)
    }
}

/**
 * Centre "Prompt board" button: diameter and the gap cut around it. The circle is centred on the bar and is
 * taller than it, so it peeks out equally past the top and the bottom edge ((70 - 62) / 2 = 4dp each).
 */
private val CenterButtonSize = 70.dp
private val CenterNotchGap = 5.dp
private val NavBarHeight = 62.dp
/**
 * Side padding of the tab row, the pill and the lens. The pill sits 3dp inside its slot, so the pill's outer edge is
 * NavRowPad + 3dp = 4dp from the bar's end, the same 4dp it keeps at the top and bottom. That makes the pill's
 * corner (radius 27dp) concentric with the bar's end (radius 31dp), so the gap is even all the way round.
 */
private val NavRowPad = 1.dp
/** Width of the empty slot under the centre button: the button, its notch gap on both sides, and 4dp of air. */
private val CenterSlot = CenterButtonSize + CenterNotchGap * 2 + 4.dp
/** Slot of an icon-only tab that shares a side of the bar with the expanded tab (icon 24dp + 4dp each side). */
private val CollapsedTabWidth = 32.dp

/** The nav bar pill with a round notch cut out around the centre button (everything behind shows through). */
private class NotchedPillShape(private val notchCenterY: Dp, private val notchRadius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val pill = Path().apply {
            addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(size.height / 2f)))
        }
        val r = with(density) { notchRadius.toPx() }
        val cy = with(density) { notchCenterY.toPx() }
        val notch = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(size.width / 2f - r, cy - r, size.width / 2f + r, cy + r))
        }
        return Outline.Generic(Path.combine(PathOperation.Difference, pill, notch))
    }
}

/**
 * Floating pill nav bar modelled on the dialer's: 62dp tall, full-width minus 16dp margins,
 * fully rounded, live-blurred backdrop. The selection is one glass pill that springs between tabs
 * (see GlassPill.kt); press and hold it to inflate, drag to another tab and release to switch.
 * The middle tab (Prompt board) is a round, label-less button that rises slightly above the bar, with a
 * ring of the bar cut away around it.
 */
@Composable
private fun GlassTabBar(selected: MainTab, onSelect: (MainTab) -> Unit, modifier: Modifier, noTaskDots: List<NoTaskState> = emptyList()) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val context = LocalContext.current
    val base = p.contentAccent ?: p.onSel
    val promptsSelected = selected == MainTab.PROMPTS
    val notchCenterY = NavBarHeight / 2
    val notchShape = remember(notchCenterY) {
        NotchedPillShape(notchCenterY, CenterButtonSize / 2 + CenterNotchGap)
    }

    val scope = rememberCoroutineScope()
    val pill = remember { GlassPillState(scope) { motionReduced(context) } }

    // While Prompt board is selected the pill fades out but stays parked on the last real tab.
    var lastTab by remember { mutableStateOf(if (selected == MainTab.PROMPTS) MainTab.ACCOUNTS else selected) }
    LaunchedEffect(selected) { if (selected != MainTab.PROMPTS) lastTab = selected }
    val restTab = if (promptsSelected) lastTab else selected
    val restBounds = pill.bounds[restTab]
    // Re-aims when the selection changes, and when the tab slots move (rotation, font scale).
    LaunchedEffect(restTab, restBounds) { if (!pill.pressed) pill.moveTo(restTab) }

    val lensAlpha = animateFloatAsState(
        if (promptsSelected && !pill.pressed) 0f else 1f, pTween(200), label = "pillAlpha"
    )
    val lensBulge = animateFloatAsState(
        if (pill.pressed && !motionReduced(context)) 1f else 0f,
        pSpring(dampingRatio = 0.5f, stiffness = 260f), label = "pillBulge"
    )
    val lensStretch = animateFloatAsState(
        if (motionReduced(context)) 0f else (abs(pill.dragVel) * 0.012f).coerceIn(0f, 0.2f),
        pSpring(dampingRatio = 0.4f, stiffness = 150f), label = "pillStretch"
    )
    // Expanding pill. Each side of the centre button is exactly half the bar minus the centre slot, and the
    // two tabs on a side always share that width: the selected one grows to icon + label, its neighbour
    // shrinks to icon-only. So the centre slot never moves and nothing can slide under the notch.
    // Only slot widths change; the pill springs (and refracts) exactly as before. With Prompt board selected no tab
    // is selected, so every slot is the same.
    val eAccounts by animateFloatAsState(if (selected == MainTab.ACCOUNTS) 1f else 0f, pTween(220), label = "eAccounts")
    val eLedger by animateFloatAsState(if (selected == MainTab.LEDGER) 1f else 0f, pTween(220), label = "eLedger")
    val eProjects by animateFloatAsState(if (selected == MainTab.PROJECTS) 1f else 0f, pTween(220), label = "eProjects")
    val eSettings by animateFloatAsState(if (selected == MainTab.SETTINGS) 1f else 0f, pTween(220), label = "eSettings")
    val ringAlpha by animateFloatAsState(if (promptsSelected) 0.8f else 0f, pTween(200), label = "promptsRing")
    val pillAlpha by lensAlpha
    val bulge by lensBulge
    val stretch by lensStretch

    // 0 = pill is nowhere near this tab, 1 = pill is centred on it. Drives the label colour.
    fun proximity(tab: MainTab): Float {
        val b = pill.bounds[tab] ?: return if (tab == selected) 1f else 0f
        if (pill.width <= 0f) return if (tab == selected) 1f else 0f
        return (1f - abs(pill.centerX - b.center.x) / b.width).coerceIn(0f, 1f) * pillAlpha
    }

    Box(modifier.height(maxOf(NavBarHeight, CenterButtonSize)), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(NavBarHeight)
        ) {
            BlurPanel(
                Modifier
                    .matchParentSize()
                    .clip(notchShape),
                pill = true, tinted = true
            )
            // Top-lit rim around the bar and around the notch.
            Box(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        val outline = notchShape.createOutline(size, layoutDirection, this)
                        if (outline is Outline.Generic) {
                            val top = if (p.dark) 0.22f else 0.55f
                            drawPath(
                                path = outline.path,
                                brush = Brush.verticalGradient(
                                    0f to Color.White.copy(alpha = top),
                                    0.5f to Color.White.copy(alpha = 0.03f),
                                    1f to Color.White.copy(alpha = 0.08f)
                                ),
                                style = Stroke(width = 0.75.dp.toPx())
                            )
                        }
                    }
            )
            // Refraction lens under the pill: dark themes on Android 13+ only. It bends the backdrop through the
            // pill's shape; everywhere else the pill is just its own glass over the blurred bar.
            if (p.dark && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !PowerSave.on) {
                val lensDensity = LocalDensity.current.density
                // A little lighter than the bar's own tint: the lens reads clearer than the bar around it.
                val lensTint = p.navPanel.copy(alpha = p.navPanel.alpha * 0.8f).toArgb()
                val lensGeom = remember(pill) {
                    val buf = FloatArray(7)
                    val shape = FloatArray(5)
                    val geom: LensGeometry = frame@{
                        if (pill.width <= 0f) return@frame null
                        val sq = (pill.elongation() * 0.5f).coerceIn(0f, 0.15f)
                        pillShape(
                            pill.centerX, pill.width, NavBarHeight.value * lensDensity,
                            3f * lensDensity, 4f * lensDensity,
                            lensBulge.value, lensStretch.value, sq, shape
                        )
                        for (i in 0 until 5) buf[i] = shape[i]
                        buf[5] = lensAlpha.value
                        buf[6] = lensBulge.value
                        buf
                    }
                    geom
                }
                Box(
                    Modifier
                        .matchParentSize()
                        .padding(horizontal = NavRowPad)
                ) {
                    AndroidView(
                        factory = { ctx -> GlassLensView(ctx) },
                        modifier = Modifier.matchParentSize(),
                        update = { v ->
                            v.geom = lensGeom
                            v.tint = lensTint
                            v.idleTickMs = BlurActivity.NAV_SAFETY_MS
                        }
                    )
                }
            }
            // The pill. Same padding as the row below, so both share one coordinate space.
            Box(
                Modifier
                    .matchParentSize()
                    .padding(horizontal = NavRowPad)
                    .drawBehind {
                        drawGlassPill(
                            cx = pill.centerX, slotW = pill.width,
                            bulge = bulge, stretch = stretch, dir = pill.dragDir,
                            alpha = pillAlpha, base = base, dark = p.dark,
                            squash = (pill.elongation() * 0.5f).coerceIn(0f, 0.15f)
                        )
                    }
            )
            BoxWithConstraints(
                Modifier
                    .matchParentSize()
                    .padding(horizontal = NavRowPad)
            ) {
                // Pre-maths (all dp): a side is (row width - centre slot) / 2, a tab's even share is half of that.
                // Weight of a tab = even share + (its expand - its neighbour's expand) * (even share - collapsed).
                // The two tabs of a side always add up to one side, so both sides stay equal and the centre slot
                // stays under the centre button. Example, 384dp phone: row 350, side 133, even 66.5,
                // expanded 101, collapsed 32.
                val half = (maxWidth - CenterSlot).value / 4f
                // The label is measured at its real size (font scale capped at 1.15x) and needs icon + gap + label +
                // the tab's own 6dp padding + 6dp of air inside the slot. Phones of about 355dp and wider pass at the
                // default font size, so they look as before; a narrower screen or a larger font drops to icon-only
                // instead of letting the label touch or spill past the highlight.
                val density = LocalDensity.current
                val measurer = rememberTextMeasurer()
                val labelSp = (11f * minOf(density.fontScale, 1.15f) / density.fontScale).sp
                val widest = listOf("Accounts", "Ledger", "Projects", "Settings").maxOf { l ->
                    measurer.measure(
                        l, TextStyle(fontSize = labelSp, fontWeight = FontWeight.SemiBold), maxLines = 1, softWrap = false
                    ).size.width
                } / density.density
                val neededDp = 24f + 3f + widest + 12f
                val labelsFit = (half * 2f - CollapsedTabWidth.value) >= neededDp
                val delta = if (labelsFit) (half - CollapsedTabWidth.value).coerceAtLeast(0f) else 0f
                fun share(e: Float, neighbour: Float) = (half + (e - neighbour) * delta).coerceAtLeast(1f)
                Row(
                    Modifier
                        .fillMaxSize()
                        .glassPillGestures(
                            state = pill,
                            restTab = restTab,
                            onSelect = onSelect,
                            onCross = { haptic(Haptic.SELECT) },
                            onTap = { haptic(Haptic.SELECT) }
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TabItem(MainTab.ACCOUNTS, "Accounts", selected == MainTab.ACCOUNTS, pill, share(eAccounts, eLedger), if (labelsFit) eAccounts else 0f, labelSp, { proximity(MainTab.ACCOUNTS) }, { onSelect(MainTab.ACCOUNTS) }) { tint ->
                        Box {
                            SettingsIcon(SettingsIconKind.NavAccounts, tint, 24.dp)
                            // At most two dots, one per state, in its own status colour (Cooling orange, Running
                            // blue), overlapped like the Mastercard rings: the earliest check-in's state is the
                            // bottom dot (half hidden), the other state is on top in full.
                            if (noTaskDots.isNotEmpty()) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 3.dp, y = (-1).dp)
                                        .width(if (noTaskDots.size > 1) 14.dp else 9.dp)
                                        .height(9.dp)
                                ) {
                                    noTaskDots.forEachIndexed { i, state ->
                                        Box(
                                            Modifier
                                                .offset(x = (5 * i).dp)
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(if (state == NoTaskState.COOLING) p.orange else p.running)
                                                .semantics {
                                                    contentDescription =
                                                        if (state == NoTaskState.COOLING) "Cooling account without a task"
                                                        else "Running account without a task"
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    TabItem(MainTab.LEDGER, "Ledger", selected == MainTab.LEDGER, pill, share(eLedger, eAccounts), if (labelsFit) eLedger else 0f, labelSp, { proximity(MainTab.LEDGER) }, { onSelect(MainTab.LEDGER) }) { tint -> SettingsIcon(SettingsIconKind.NavLedger, tint, 24.dp) }
                    // The centre slot stays empty here; the round button is drawn on top of it below.
                    Spacer(Modifier.width(CenterSlot))
                    TabItem(MainTab.PROJECTS, "Projects", selected == MainTab.PROJECTS, pill, share(eProjects, eSettings), if (labelsFit) eProjects else 0f, labelSp, { proximity(MainTab.PROJECTS) }, { onSelect(MainTab.PROJECTS) }) { tint -> SettingsIcon(SettingsIconKind.NavProjects, tint, 24.dp) }
                    TabItem(MainTab.SETTINGS, "Settings", selected == MainTab.SETTINGS, pill, share(eSettings, eProjects), if (labelsFit) eSettings else 0f, labelSp, { proximity(MainTab.SETTINGS) }, { onSelect(MainTab.SETTINGS) }) { tint ->
                        SettingsIcon(SettingsIconKind.NavSettings, tint, 24.dp)
                    }
                }
            }
        }
        // Selected ring: drawn in the notch gap around the centre button, in the button's own accent colour.
        if (ringAlpha > 0.01f) {
            Box(
                Modifier
                    .requiredSize(CenterButtonSize + CenterNotchGap)
                    .border(1.5.dp, base.copy(alpha = ringAlpha), CircleShape)
            )
        }
        // Centre button: same frosted, tinted, accent-coloured material as the bar, in its own circle.
        Box(
            Modifier
                .size(CenterButtonSize)
                .clip(CircleShape)
                .semantics {
                    contentDescription = "Prompt board"
                    role = Role.Tab
                    this.selected = promptsSelected
                }
                .pressable {
                    haptic(Haptic.SELECT)
                    onSelect(MainTab.PROMPTS)
                },
            contentAlignment = Alignment.Center
        ) {
            BlurPanel(Modifier.matchParentSize(), pill = true, tinted = true)
            Box(
                Modifier
                    .matchParentSize()
                    .background(base.copy(alpha = if (promptsSelected) 0.20f else 0.08f))
                    .hairlineBorder(CircleShape, base.copy(alpha = if (promptsSelected) 0.45f else 0.25f))
            )
            SettingsIcon(SettingsIconKind.NavPrompts, base.copy(alpha = if (promptsSelected) 1f else 0.85f), 32.dp)
        }
    }
}

@Composable
private fun RowScope.TabItem(
    tab: MainTab,
    label: String,
    isSelected: Boolean,
    pill: GlassPillState,
    /** Slot width in dp units, relative to the other tabs (see the pre-maths in GlassTabBar). */
    weight: Float,
    /** 0 = icon-only, 1 = icon + label. */
    expand: Float,
    /** Label size; the system font scale is capped so the label can't outgrow its slot. */
    labelSp: androidx.compose.ui.unit.TextUnit,
    /** 0..1: how much of the sliding pill is under this tab right now. */
    proximity: () -> Float,
    onTap: () -> Unit,
    icon: @Composable (Color) -> Unit
) {
    val p = LocalPalette.current
    // Selected items are white (near-black in the Light theme so they stay visible).
    val base = p.contentAccent ?: p.onSel
    // The label brightens as the pill arrives and dims as it leaves, so it never lags the pill.
    val tint = base.copy(alpha = 0.55f + 0.45f * proximity())
    val labelFraction = expand.coerceIn(0f, 1f)
    Box(
        Modifier
            .weight(weight)
            .height(NavBarHeight)
            .onGloballyPositioned { pill.report(tab, it.boundsInParent()) }
            .padding(horizontal = 3.dp, vertical = 4.dp)
            // Taps and drags are handled by the row (glassPillGestures); this keeps TalkBack working.
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                this.selected = isSelected
                onClick(label = label) { onTap(); true }
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.wrapContentWidth(Alignment.CenterHorizontally, unbounded = true),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon(tint)
            if (labelFraction > 0.01f) {
                Spacer(Modifier.width(3.dp * labelFraction))
                Text(
                    label, color = tint, fontSize = labelSp, maxLines = 1, softWrap = false,
                    modifier = Modifier.graphicsLayer { alpha = labelFraction },
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                )
            }
        }
    }
}
