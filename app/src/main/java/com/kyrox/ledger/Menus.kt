package com.kyrox.ledger

import androidx.compose.foundation.Canvas
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * Small floating menu card that follows the app theme: Level 3 ([Palette.level3]), the top surface layer
 * (a lifted slate in Dark, white with a deeper shadow in Light). Put it inside the Box that holds the button it belongs
 * to; it opens just under that box, aligned to its right edge. The card is only as wide as its longest label
 * (never wider than it needs to be) and pops in with a quick fade and scale from the corner it hangs from.
 */
@Composable
fun PopupMenuCard(
    onDismiss: () -> Unit,
    offsetY: Dp,
    /** Pulls the card's right edge this far in from the anchor's right edge (to line up with a glyph centred in a wider tap area). */
    endInset: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val shape = AppCardShape
    // The popup window clips its own shadow, so the card gets a little breathing room that the offset cancels out.
    val room = 8.dp
    Popup(
        alignment = Alignment.TopEnd,
        offset = IntOffset(with(density) { (room - endInset).roundToPx() }, with(density) { (offsetY - room).roundToPx() }),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        val visible = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            visibleState = visible,
            enter = fadeIn(pTween(110)) + scaleIn(
                pTween(150), initialScale = 0.9f, transformOrigin = TransformOrigin(1f, 0f)
            )
        ) {
            Box(
                Modifier
                    .padding(room)
                    .shadow(
                        elevation = if (p.dark) 6.dp else 10.dp,
                        shape = shape,
                        ambientColor = Color(0x26000000),
                        spotColor = Color(0x40000000)
                    )
                    .clip(shape)
            ) {
                // Same material as the nav bar (and the dialogs).
                BlurPanel(Modifier.matchParentSize(), topCorner = AppCardCorner, tinted = true, allCorners = true)
                Column(
                    Modifier
                        .widthIn(min = 112.dp, max = 220.dp)
                        .width(IntrinsicSize.Max)
                        .padding(vertical = 4.dp),
                    content = content
                )
            }
        }
    }
}

/**
 * Press feedback for a menu row: a soft rounded highlight sits behind the row while a finger is on it, and
 * stays for a beat after the tap so it is seen before the menu closes. Apply it to the full-width row, then
 * add the text padding after it; the 4dp outer inset keeps the highlight off the card's rounded edge.
 */
@Composable
private fun Modifier.menuRowPress(onClick: () -> Unit): Modifier {
    val p = LocalPalette.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    var chosen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val fill by animateColorAsState(
        if (pressed || chosen) p.text.copy(alpha = if (p.dark) 0.12f else 0.08f) else Color.Transparent,
        pTween(80), label = "menu-row-press"
    )
    return this
        .padding(horizontal = 4.dp)
        .clip(AppPillShape)
        .background(fill)
        .clickable(interactionSource = source, indication = null) {
            if (!chosen) {
                chosen = true
                scope.launch { delay(110); onClick() }
            }
        }
}

@Composable
fun PopupMenuItem(label: String, color: Color? = null, selected: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .menuRowPress(onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = color ?: if (selected) (p.contentAccent ?: p.accent) else p.text, fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Small faint line of text inside a menu card: a heading or an empty-state note. Not tappable. */
@Composable
fun PopupMenuNote(text: String) {
    val p = LocalPalette.current
    Text(
        text,
        color = p.sub.copy(alpha = 0.75f), fontSize = 12.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
    )
}

/** Menu row with a checkbox in front of the label. */
@Composable
fun PopupMenuCheckItem(label: String, checked: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val accent = p.contentAccent ?: p.accent
    val box = RoundedCornerShape(5.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .menuRowPress(onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(box)
                .background(if (checked) accent else Color.Transparent)
                .border(1.5.dp, if (checked) accent else p.sub, box),
            contentAlignment = Alignment.Center
        ) {
            if (checked) Icon(Icons.Default.Check, contentDescription = "Ticked", tint = Color.White, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(label, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

/** Thin line between groups of menu items. */
@Composable
fun PopupMenuDivider() {
    val p = LocalPalette.current
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp, horizontal = 12.dp)
            .height(HairlineWidth)
            .background(p.hairline)
    )
}

/** Vertical three-dot "more" icon. */
@Composable
fun MoreGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension * 0.09f
        val cx = this.size.width / 2f
        listOf(0.2f, 0.5f, 0.8f).forEach { f ->
            drawCircle(color, r, Offset(cx, this.size.height * f))
        }
    }
}
