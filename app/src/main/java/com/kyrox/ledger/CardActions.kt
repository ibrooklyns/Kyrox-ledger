package com.kyrox.ledger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Action rows of the expanded account card: joined segmented cells split by hairlines (one rounded
// container per row), a small icon + label per cell. The amber secondary actions are slim pills ([ActionPill]).

/** Height of one segmented row. */
internal val SegRowHeight = 46.dp

/** Height of the amber one-line pills (Limit hit / Hand off). */
internal val ActionPillHeight = 38.dp

private val SegShape = RoundedCornerShape(50)

/** One rounded container whose cells ([SegCell]) sit side by side, separated by hairlines. */
@Composable
internal fun SegRow(modifier: Modifier = Modifier, height: Dp = SegRowHeight, content: @Composable RowScope.() -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(SegShape)
            .background(p.insetSurface),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** Thin vertical divider between two cells. */
@Composable
internal fun RowScope.SegDivider() {
    val p = LocalPalette.current
    Box(Modifier.width(HairlineWidth).fillMaxHeight().background(p.hairline))
}

/**
 * One cell of a [SegRow]: a full-height tap target. [tint] lays a soft wash of the label colour behind the
 * cell (used for the primary action); [caption] is the small line under the label.
 */
@Composable
internal fun RowScope.SegCell(
    label: String,
    color: Color,
    onClick: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    weight: Float = 1f,
    icon: (@Composable (Color) -> Unit)? = null,
    caption: String? = null,
    tint: Boolean = false,
    haptic: Haptic = Haptic.SELECT,
    fontSize: Float = 15f,
    captionSize: Float = 12f
) {
    val p = LocalPalette.current
    val buzz = rememberHaptic()
    // A double tap must not run the action twice (Check in).
    val lastTap = remember { longArrayOf(-10_000L) }
    Box(
        modifier
            .weight(weight)
            .fillMaxHeight()
            .then(if (tint) Modifier.background(color.copy(alpha = 0.14f)) else Modifier)
            .pressable(Role.Button) {
                val t = android.os.SystemClock.uptimeMillis()
                if (t - lastTap[0] >= 500L) {
                    lastTap[0] = t
                    buzz(haptic)
                    onClick()
                }
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    icon(color)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    label, color = color, fontSize = fontSize.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                )
            }
            if (caption != null) {
                Text(
                    caption, color = color.copy(alpha = 0.72f), fontSize = captionSize.sp,
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
        }
    }
}

/**
 * One slim pill for the secondary actions (Limit hit / Cancel limit, Hand off): a soft wash and hairline of
 * [color], icon + label on one line. A small info mark at the right end ([onInfo]) opens a short explanation,
 * and [description] is what TalkBack reads for the main tap area.
 */
@Composable
internal fun RowScope.ActionPill(
    label: String,
    color: Color,
    onClick: () -> Unit,
    description: String,
    icon: @Composable (Color) -> Unit,
    onInfo: () -> Unit,
    infoDescription: String,
    modifier: Modifier = Modifier,
    haptic: Haptic = Haptic.SELECT
) {
    val p = LocalPalette.current
    val buzz = rememberHaptic()
    // A double tap must not run the action twice.
    val lastTap = remember { longArrayOf(-10_000L) }
    val shape = RoundedCornerShape(50)
    // Lit glass, same recipe as TintButton: soft wash of the colour, top-lit gradient, hairline and lit rim.
    // The pill hugs its content (icon, label, info mark): it is never stretched to fill the row.
    Row(
        modifier
            .height(ActionPillHeight)
            .clip(shape)
            .background(color.copy(alpha = 0.12f))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (p.dark) 0.10f else 0.45f),
                        Color.White.copy(alpha = if (p.dark) 0.03f else 0f)
                    )
                )
            )
            .hairlineBorder(shape, color.copy(alpha = 0.3f))
            .litRim(shape, p.dark),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier
                .fillMaxHeight()
                .pressable(Role.Button) {
                    val t = android.os.SystemClock.uptimeMillis()
                    if (t - lastTap[0] >= 500L) {
                        lastTap[0] = t
                        buzz(haptic)
                        onClick()
                    }
                }
                .semantics { contentDescription = description }
                .padding(start = 14.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon(color)
            Spacer(Modifier.width(8.dp))
            Text(
                label, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, softWrap = false
            )
        }
        Box(
            Modifier
                .width(34.dp)
                .fillMaxHeight()
                .pressable(Role.Button) { buzz(Haptic.SELECT); onInfo() }
                .semantics { contentDescription = infoDescription },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Info, null, tint = color.copy(alpha = 0.75f), modifier = Modifier.size(15.dp))
        }
    }
}

/**
 * The two secondary actions as one joined capsule (Limit hit / Cancel limit | Hand off | info): cells split by
 * hairlines, hugging their content, lit glass like the other buttons. The single info mark explains both.
 */
@Composable
internal fun ActionCapsule(
    leftLabel: String,
    leftIcon: @Composable (Color) -> Unit,
    leftDescription: String,
    onLeft: () -> Unit,
    rightLabel: String,
    rightIcon: @Composable (Color) -> Unit,
    rightDescription: String,
    onRight: () -> Unit,
    color: Color,
    onInfo: () -> Unit,
    infoDescription: String,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val buzz = rememberHaptic()
    val lastTap = remember { longArrayOf(-10_000L, -10_000L) }
    val shape = RoundedCornerShape(50)
    val divider = color.copy(alpha = 0.35f)
    @Composable
    fun Cell(i: Int, label: String, icon: @Composable (Color) -> Unit, description: String, onClick: () -> Unit) {
        Row(
            Modifier
                .fillMaxHeight()
                .pressable(Role.Button) {
                    val t = android.os.SystemClock.uptimeMillis()
                    if (t - lastTap[i] >= 500L) {
                        lastTap[i] = t
                        buzz(Haptic.SELECT)
                        onClick()
                    }
                }
                .semantics { contentDescription = description }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon(color)
            Spacer(Modifier.width(8.dp))
            Text(
                label, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, softWrap = false
            )
        }
    }
    Row(
        modifier
            .height(40.dp)
            .clip(shape)
            .background(color.copy(alpha = 0.12f))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (p.dark) 0.10f else 0.45f),
                        Color.White.copy(alpha = if (p.dark) 0.03f else 0f)
                    )
                )
            )
            .hairlineBorder(shape, color.copy(alpha = 0.3f))
            .litRim(shape, p.dark),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cell(0, leftLabel, leftIcon, leftDescription, onLeft)
        Box(Modifier.width(HairlineWidth).height(20.dp).background(divider))
        Cell(1, rightLabel, rightIcon, rightDescription, onRight)
        Box(Modifier.width(HairlineWidth).height(20.dp).background(divider))
        Box(
            Modifier
                .width(40.dp)
                .fillMaxHeight()
                .pressable(Role.Button) { buzz(Haptic.SELECT); onInfo() }
                .semantics { contentDescription = infoDescription },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Info, null, tint = color.copy(alpha = 0.75f), modifier = Modifier.size(16.dp))
        }
    }
}

/**
 * Limit hit / Cancel limit and Hand off as two quiet text actions, centred under the segmented row. Same look as
 * the Copy email / Open page links at the bottom of the card: no fill, no border. Only the limit action carries
 * the amber [color]; Hand off is the Running blue. Each has at least a 48dp touch area, and a double tap runs it only once.
 * The icons are [LimitIconInk] tall, level with the top of the label and the bottom of the hint.
 */
@Composable
internal fun QuietLimitActions(
    limitLabel: String,
    limitHint: String,
    limitDescription: String,
    onLimit: () -> Unit,
    handoffDescription: String,
    onHandoff: () -> Unit,
    color: Color,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val buzz = rememberHaptic()
    val lastTap = remember { longArrayOf(-10_000L, -10_000L) }
    @Composable
    fun Action(i: Int, label: String, hint: String, tint: Color, description: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
        Row(
            Modifier
                .heightIn(min = 48.dp)
                .pressable(Role.Button) {
                    val t = android.os.SystemClock.uptimeMillis()
                    if (t - lastTap[i] >= 500L) {
                        lastTap[i] = t
                        buzz(Haptic.SELECT)
                        onClick()
                    }
                }
                .semantics { contentDescription = description }
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon()
            Spacer(Modifier.width(8.dp))
            Column {
                Text(label, color = tint, fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.Normal, maxLines = 1, softWrap = false)
                Text(hint, color = p.sub.copy(alpha = 0.75f), fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Normal, maxLines = 1, softWrap = false)
            }
        }
    }
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Action(0, limitLabel, limitHint, color, limitDescription, { LimitWarnGlyph(color) }, onLimit)
        Action(1, "Hand off", "Move this task", p.running, handoffDescription, { HandoffRingsGlyph(p.running) }, onHandoff)
    }
}

/** Which secondary action the info dialog explains. */
internal enum class ActionInfo { LIMIT, UNMARK, HANDOFF, LIMIT_AND_HANDOFF, UNMARK_AND_HANDOFF }

/** Short plain-words explanation of one secondary action, opened from the pill's info mark. */
@Composable
internal fun ActionInfoDialog(info: ActionInfo, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val (title, body) = when (info) {
        ActionInfo.LIMIT -> "Limit hit" to
            "Use this when the provider says you have run out of messages. The account goes to Cooling and " +
            "comes back to Ready when its timer resets, so you can see at a glance which accounts to skip."
        ActionInfo.UNMARK -> "Cancel limit" to
            "Marked by mistake, or the limit cleared early? This takes the account out of Cooling and puts it " +
            "back to Running."
        ActionInfo.HANDOFF -> "Hand off" to
            "Pass the current task to another account so you can keep going. You pick the account, and it " +
            "receives the task title and details."
        ActionInfo.LIMIT_AND_HANDOFF -> "Limit hit and Hand off" to
            "Limit hit: use it when the provider says you have run out of messages. The account goes to Cooling " +
            "until its timer resets.\n\nHand off: pass the current task, with its title and details, to another account " +
            "so you can keep going."
        ActionInfo.UNMARK_AND_HANDOFF -> "Cancel limit and Hand off" to
            "Cancel limit: marked by mistake, or the limit cleared early? This takes the account out of Cooling " +
            "and puts it back to Running.\n\nHand off: pass the current task, with its title and details, to " +
            "another account so you can keep going."
    }
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = { Text(body, color = p.sub, fontSize = 14.sp, lineHeight = 19.sp) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got it", color = p.text, fontWeight = FontWeight.SemiBold) } }
    )
}

/** Label colour for a tinted cell: the plain colour on Light, a lighter one on dark themes (as TintButton). */
@Composable
internal fun segLabelColor(color: Color): Color {
    val p = LocalPalette.current
    return if (p.dark) androidx.compose.ui.graphics.lerp(color, Color.White, 0.3f) else color
}

/** Stroked 24-unit icon built from SVG path strings (Tabler outline set). */
@Composable
internal fun SegGlyph(color: Color, parts: List<String>, size: Dp = 18.dp) {
    val paths = remember(parts) { parts.map { PathParser().parsePathString(it).toPath() } }
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        withTransform({ scale(s, s, pivot = Offset.Zero) }) {
            paths.forEach { drawPath(it, color, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
    }
}

/**
 * Height of the Limit hit / Hand off icons: the ink of the two text lines beside them. The label (13sp) and the
 * hint (11sp) fill 28dp of line boxes, but the letters only run from the cap height of the first line to the
 * baseline of the second, about 22dp. The icon is drawn so its visible edges (stroke included) sit on those two
 * lines, instead of filling the whole 28dp box and looking too big next to the words.
 */
internal val LimitIconInk = 22.dp

/** Stroke of the two icons above, in dp (not scaled with the glyph, so both match the weight of the text). */
private val LimitIconStroke = 1.75.dp

/** Warning triangle cropped to its own bounds: [height] is the visible height, stroke included. */
@Composable
internal fun LimitWarnGlyph(color: Color, height: Dp = LimitIconInk) {
    val paths = remember { WarnParts.map { PathParser().parsePathString(it).toPath() } }
    val bounds = remember(paths) { paths[1].getBounds() }
    val aspect = bounds.width / bounds.height
    val stroke = LimitIconStroke
    Canvas(Modifier.height(height).width((height - stroke) * aspect + stroke)) {
        val sw = stroke.toPx()
        val s = (this.size.height - sw) / bounds.height
        withTransform({
            translate(sw / 2f - bounds.left * s, sw / 2f - bounds.top * s)
            scale(s, s, pivot = Offset.Zero)
        }) {
            paths.forEach { drawPath(it, color, style = Stroke(sw / s, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
    }
}

/** The two linked rings of [HandoffGlyph], cropped to the rings: [height] is the visible height, stroke included. */
@Composable
internal fun HandoffRingsGlyph(color: Color, height: Dp = LimitIconInk) {
    val stroke = LimitIconStroke
    // The rings span x 2.5..21.5 and y 6..18 of the 24-unit grid: 19 by 12.
    Canvas(Modifier.height(height).width((height - stroke) * (19f / 12f) + stroke)) {
        val sw = stroke.toPx()
        val s = (this.size.height - sw) / 12f
        withTransform({
            translate(sw / 2f - 2.5f * s, sw / 2f - 6f * s)
            scale(s, s, pivot = Offset.Zero)
        }) {
            val left = Offset(8.5f, 12f)
            val right = Offset(15.5f, 12f)
            drawCircle(color.copy(alpha = 0.28f), radius = 6f, center = left)
            drawCircle(color, radius = 6f, center = left, style = Stroke(sw / s))
            drawCircle(color, radius = 6f, center = right, style = Stroke(sw / s))
        }
    }
}

internal val UndoParts = listOf("M9 14l-4 -4l4 -4", "M5 10h11a4 4 0 1 1 0 8h-1")
internal val CheckParts = listOf("M5 12l5 5l10 -10")
internal val WarnParts = listOf(
    "M12 9v4",
    "M10.363 3.591l-8.106 13.534a1.914 1.914 0 0 0 1.636 2.871h16.214a1.914 1.914 0 0 0 1.636 -2.87l-8.106 -13.536a1.914 1.914 0 0 0 -3.274 0z",
    "M12 16h.01"
)

/**
 * The secondary row (Limit hit / Cancel limit + Hand off) only makes sense while a window is open: Running or
 * Cooling. On a Ready account both would just say "Check in first", so the row is not shown at all.
 */
internal fun Account.showsLimitActions(now: Long): Boolean = active && (isRunning(now) || isCooling(now))
