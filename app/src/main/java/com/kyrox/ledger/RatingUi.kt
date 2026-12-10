package com.kyrox.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What the account cards need to show ratings, provided once above the pages: each account's power and what
 * the rating buttons do. [enabled] is false outside the real pages (the Settings preview card), where the
 * cards behave exactly as before.
 */
class RatingEnv(
    val enabled: Boolean = false,
    val power: Map<Long, AccountPower> = emptyMap(),
    val onRate: (Long) -> Unit = {},
    val onHistory: (Long) -> Unit = {}
)

val LocalRatingEnv = staticCompositionLocalOf { RatingEnv() }

/** Strong windows read blue, middling ones amber, weak ones red. */
internal fun powerColor(p: Palette, value: Double): Color = when {
    value >= 3.0 -> p.accent
    value >= 2.0 -> p.orange
    else -> p.red
}

/** Extra height the card's top padding gets while the power tab is shown. */
internal val PowerTabExtra = 14.dp

/**
 * Power tab: a small labelled tab on the card's top-left corner ("Power 4.2", coloured by [powerColor]). It
 * does not depend on the avatar, so hiding the profile picture never hides it. An account with no score yet
 * but a check-in to rate shows a quiet "Rate" tab instead; no score and nothing to rate = no tab (see
 * [showsPowerTab]). Tapping it opens the popover, which is anchored to the tab.
 */
@Composable
internal fun PowerTab(
    a: Account,
    power: AccountPower?,
    cardRadius: Dp,
    onRate: () -> Unit,
    onHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val color = if (power != null) powerColor(p, power.value) else p.sub
    val bg = if (power != null) color.copy(alpha = 0.16f) else p.sep
    val label = if (power != null) "Power ${fmtPower(power.value)}" else "Rate"
    Box(
        modifier
            .clip(RoundedCornerShape(bottomEnd = 14.dp))
            .background(bg)
            .pressable(Role.Button) { open = true }
            .semantics {
                contentDescription = if (power != null) "Power ${fmtPower(power.value)} of 5 for ${a.name}. Rating options"
                else "Rate a window for ${a.name}"
            }
            .padding(start = 12.dp, end = 10.dp)
            .height(PowerTabExtra + 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = color, fontSize = 11.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        if (open) {
            PowerPopover(a, power, onRate = onRate, onHistory = onHistory, onDismiss = { open = false })
        }
    }
}

/** The tab is shown when ratings are live, the card part is on, and there is a score or a window to rate. */
internal fun showsPowerTab(env: RatingEnv, toggles: CardToggles, a: Account): Boolean =
    env.enabled && toggles.shows(CardPart.RATING) && (env.power[a.id] != null || a.currentCheckInId > 0L)

/** Five small bars, [filled] of them coloured. */
@Composable
internal fun PowerPips(filled: Int, color: Color, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (i in 0 until 5) {
            Box(
                Modifier.width(12.dp).height(5.dp).clip(RoundedCornerShape(2.dp))
                    .background(if (i < filled) color else p.sep)
            )
        }
    }
}

/** Small popover under the avatar: the power, and Rate window / History. */
@Composable
internal fun PowerPopover(
    a: Account,
    power: AccountPower?,
    onRate: () -> Unit,
    onHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
    val provider = remember(gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize
            ): IntOffset {
                val x = anchorBounds.left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                var y = anchorBounds.bottom + gap
                if (y + popupContentSize.height > windowSize.height) {
                    y = (anchorBounds.top - gap - popupContentSize.height).coerceAtLeast(0)
                }
                return IntOffset(x, y)
            }
        }
    }
    val canRate = a.currentCheckInId > 0L
    val shape = RoundedCornerShape(24.dp)
    Popup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Box(
            Modifier
                .width(240.dp)
                .shadow(
                    elevation = if (p.dark) 6.dp else 10.dp,
                    shape = shape,
                    ambientColor = Color(0x26000000),
                    spotColor = Color(0x40000000)
                )
                .clip(shape)
        ) {
        // Same material as the nav bar, the dialogs and the popup menus.
        BlurPanel(Modifier.matchParentSize(), topCorner = AppCardCorner, tinted = true, allCorners = true)
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (power != null) "Power ${fmtPower(power.value)}" else "Not rated yet",
                    color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold
                )
                if (power != null) PowerPips(power.filled, powerColor(p, power.value))
            }
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    power != null -> typicalLastedText(power.filled) + " \u00b7 " +
                        (if (power.windows == 1) "1 window" else "${power.windows} windows")
                    canRate -> "Rate a window to start its power score."
                    else -> "Check in first, then rate the window."
                },
                color = p.sub, fontSize = 12.sp
            )
            if (canRate || power != null) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (canRate) FilledButton("Rate window", { onDismiss(); onRate() }, Modifier.weight(1f), height = 38.dp, fontSize = 13.sp)
                    if (power != null) TintButton("History", { onDismiss(); onHistory() }, Modifier.weight(1f), height = 38.dp, fontSize = 13.sp)
                }
            }
        }
        }
    }
}

/**
 * Shown on the Accounts tab when the person is back from a check-in that has no rating yet: Rate now opens the
 * question flow, Later dismisses it for that window (Rate window stays available on the card).
 */
@Composable
internal fun RateReturnBanner(a: Account, onRate: () -> Unit, onLater: () -> Unit, modifier: Modifier = Modifier) {
    val c = prismColors()
    val reduceMotion = rememberReducedMotion()
    Column(
        modifier.fillMaxWidth().prismSkin(animate = !reduceMotion).padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            "BACK FROM ${a.name}".uppercase(), color = c.label, fontSize = 11.sp, fontWeight = FontWeight.Medium,
            letterSpacing = 1.4.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text("Rate that window? Takes 10 seconds", color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrismCheckInButton("Rate now", onRate, Modifier.weight(1f))
            Box(
                Modifier
                    .weight(0.55f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(50))
                    .background(c.chipBg)
                    .pressable(Role.Button, onLater),
                contentAlignment = Alignment.Center
            ) {
                Text("Later", color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/** The question flow: one question at a time, one tap answers and moves on, Skip or Next anytime. */
@Composable
fun RatingSheet(
    accountId: Long,
    accounts: List<Account>,
    ratings: List<WindowRating>,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    GlassFloatingCard(onDismiss = onDismiss) { close ->
        val a = accounts.firstOrNull { it.id == accountId }
        if (a == null || a.currentCheckInId <= 0L) {
            LaunchedEffect(Unit) { close() }
            return@GlassFloatingCard
        }
        val p = LocalPalette.current
        val scope = rememberCoroutineScope()
        val histId = remember { a.currentCheckInId }
        val existing = remember { ratings.firstOrNull { it.histId == histId } }
        var draft by remember { mutableStateOf(existing ?: WindowRating(a.id, histId, 0L)) }
        var step by remember { mutableIntStateOf(0) }
        val questions = RatingQ.entries
        val q = questions[step]
        val last = step == questions.lastIndex
        val finish = {
            vm.rateWindow(draft.copy(ts = System.currentTimeMillis()))
            close()
        }

        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 22.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                questions.forEachIndexed { i, _ ->
                    Box(
                        Modifier.weight(1f).height(20.dp).pressable(Role.Button) { step = i },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
                                .background(if (i <= step) p.accent else p.sep)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("${a.name} \u00b7 question ${step + 1} of ${questions.size}", color = p.sub, fontSize = 12.sp)
            Spacer(Modifier.height(2.dp))
            Text(q.title, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                q.options.forEachIndexed { i, label ->
                    val chosen = draft.answer(q) == i + 1
                    Box(
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(AppCardShape)
                            .background(if (chosen) p.accent else p.insetSurface)
                            .semantics { selected = chosen }
                            .pressable(Role.RadioButton) {
                                draft = draft.with(q, i + 1)
                                if (!last) {
                                    val from = step
                                    scope.launch {
                                        delay(220)
                                        if (step == from) step = from + 1
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label, color = if (chosen) p.onAccent else p.text, fontSize = 14.sp,
                            fontWeight = FontWeight.Medium, maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TintButton("Skip", { if (last) { finish() } else { step += 1 } }, Modifier.weight(1f))
                FilledButton(if (last) "Done" else "Next", { if (last) { finish() } else { step += 1 } }, Modifier.weight(1f))
            }
        }
    }
}

/** One account's power and its recent rated windows. */
@Composable
fun RatingHistorySheet(
    accountId: Long,
    accounts: List<Account>,
    ratings: List<WindowRating>,
    onDismiss: () -> Unit
) {
    GlassFloatingCard(onDismiss = onDismiss) { close ->
        val a = accounts.firstOrNull { it.id == accountId }
        if (a == null) {
            LaunchedEffect(Unit) { close() }
            return@GlassFloatingCard
        }
        val p = LocalPalette.current
        val rows = remember(ratings, accountId) {
            ratings.filter { it.accountId == accountId && it.hasAnswers }.sortedByDescending { it.ts }
        }
        val power = remember(rows) { powerOf(rows) }
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 22.dp)
        ) {
            Text("Power", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(a.name, color = p.sub, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            if (power == null) {
                Text("No window has a \u201cHow long did it last?\u201d answer yet.", color = p.sub, fontSize = 14.sp)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(fmtPower(power.value), color = p.text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(12.dp))
                    PowerPips(power.filled, powerColor(p, power.value))
                }
                Text(
                    typicalLastedText(power.filled) + " \u00b7 " +
                        (if (power.windows == 1) "1 window" else "${power.windows} windows"),
                    color = p.sub, fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                RatingQ.entries.forEach { q ->
                    val avg = power.averages[q] ?: return@forEach
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(q.short, color = p.sub, fontSize = 13.sp)
                        Text(optionLabel(q, avg), color = p.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Hairline(0.dp)
            Spacer(Modifier.height(10.dp))
            Text("Recent windows", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            rows.take(10).forEach { r ->
                Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Text(fmtDateTime(r.ts), color = p.faint, fontSize = 11.sp)
                    Text(
                        RatingQ.entries.mapNotNull { q -> r.answer(q)?.let { q.options[it - 1] } }.joinToString(" \u00b7 "),
                        color = p.text, fontSize = 13.sp
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            TintButton("Close", { close() }, Modifier.fillMaxWidth())
        }
    }
}
