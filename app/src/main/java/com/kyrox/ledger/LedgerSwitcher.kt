package com.kyrox.ledger

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 1 to 999 as is, then 1.2k, 12k, and 99k+ so a long count never stretches the pill. */
internal fun compactCount(n: Int): String = when {
    n < 1_000 -> n.coerceAtLeast(0).toString()
    n < 10_000 -> (n / 100 / 10.0).toString().removeSuffix(".0") + "k"
    n < 100_000 -> (n / 1_000).toString() + "k"
    else -> "99k+"
}

/**
 * Ledger Tasks / Log switcher: a glass capsule that wraps its content (each side is icon, title and a count
 * badge). The glass thumb slides between the two sides and stretches to each side's own measured width.
 */
@Composable
fun LedgerSwitcher(
    isLog: Boolean,
    taskCount: Int,
    logCount: Int,
    onSelect: (log: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val height = 34.dp
    var w0 by remember { mutableIntStateOf(0) }
    var w1 by remember { mutableIntStateOf(0) }
    val w0dp = with(density) { w0.toDp() }
    val w1dp = with(density) { w1.toDp() }
    val goingRight = isLog
    val lead = pSpring<Dp>(dampingRatio = LeadDamping, stiffness = LeadStiffness)
    val trail = pSpring<Dp>(dampingRatio = TrailDamping, stiffness = TrailStiffness)
    val left by animateDpAsState(if (isLog) w0dp else 0.dp, if (goingRight) trail else lead, label = "swLeft")
    val right by animateDpAsState(if (isLog) w0dp + w1dp else w0dp, if (goingRight) lead else trail, label = "swRight")
    val haptic = rememberHaptic()

    Box(
        modifier
            .clip(CircleShape)
            .background(p.insetSurface)
            .hairlineBorder(CircleShape)
            .padding(3.dp)
    ) {
        Box(
            Modifier
                .offset(x = left)
                .width((right - left).coerceAtLeast(0.dp))
                .height(height)
                .drawBehind {
                    drawGlassPill(
                        cx = size.width / 2f, slotW = size.width,
                        bulge = 0f, stretch = 0f, dir = if (goingRight) 1f else -1f, alpha = 1f,
                        base = Color.White, dark = p.dark,
                        insetXDp = 0.dp, insetYDp = 0.dp,
                        strength = if (p.dark) 2.4f else 2.0f,
                        squash = 0f
                    )
                }
        )
        Row {
            SwitcherSide(
                Icons.Outlined.Checklist, "Tasks", taskCount, !isLog, height,
                Modifier.onSizeChanged { w0 = it.width }
            ) { if (isLog) { haptic(Haptic.SELECT); onSelect(false) } }
            SwitcherSide(
                Icons.Outlined.History, "Log", logCount, isLog, height,
                Modifier.onSizeChanged { w1 = it.width }
            ) { if (!isLog) { haptic(Haptic.SELECT); onSelect(true) } }
        }
    }
}

@Composable
private fun SwitcherSide(
    icon: ImageVector,
    title: String,
    count: Int,
    selected: Boolean,
    height: Dp,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val label = compactCount(count)
    Row(
        modifier
            .height(height)
            .pressable(Role.Tab) { onClick() }
            .semantics {
                this.selected = selected
                contentDescription = "$title, $count"
            }
            .padding(start = 13.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, null, tint = if (selected) p.text else p.sub, modifier = Modifier.size(16.dp))
        Text(
            title, color = if (selected) p.text else p.sub, fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1, softWrap = false
        )
        // Fixed minimum so 1 digit is a circle; grows sideways for 2 or more characters.
        Box(
            Modifier
                .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                .clip(CircleShape)
                .background(if (selected) p.accent.copy(alpha = 0.22f) else p.text.copy(alpha = 0.08f))
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label, color = if (selected) p.accent else p.sub, fontSize = 11.sp, lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip
            )
        }
    }
}
