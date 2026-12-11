package com.kyrox.ledger

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import android.view.WindowManager
import androidx.compose.ui.viewinterop.AndroidView
import android.os.Build
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// =============================================================================================
// Dialogs.
//
// EVERY dialog in the app goes through [GlassDialogShell] (or [GlassDialog], which adds the usual
// title / text / buttons layout), so they all share one look and one size rule:
//   * material: the nav bar's live blur and tint (BlurPanel, tinted), so the Transparency setting
//     and Power save apply to dialogs exactly as they do to the nav bar;
//   * size: as narrow as the content allows (never below [DialogMinWidth], never above
//     [DialogMaxWidth] or the screen less margins) and as tall as the content needs.
// Content that cannot report its natural width (text fields, canvases, wrapping grids) passes a
// fixed `width` instead.
// =============================================================================================

// Big, soft corners (iOS-style alert card). Every dialog and floating card follows this one value.
private val DialogCorner = AppCardCorner
private val DialogMinWidth = 260.dp
private val DialogMaxWidth = 340.dp
private val DialogScreenMargin = 24.dp

/**
 * The glass card of a dialog, with no padding or layout of its own: [content] fills it.
 * [width] = null hugs the content; a value fixes the width (still capped to fit the screen).
 */
@Composable
fun GlassDialogShell(
    onDismissRequest: () -> Unit,
    width: Dp? = null,
    /** Applied to the whole card (blur and content together), e.g. a graphicsLayer for open/close motion. */
    cardModifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(DialogCorner)
    // Tells MainScreen to blur the screen behind this dialog, like it does for sheets.
    DisposableEffect(Unit) { OpenDialogs.count++; onDispose { OpenDialogs.count-- } }
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // Same dim as the bottom sheets' scrim (GlassScrim), instead of the system's own dialog dim.
        val dialogView = LocalView.current
        val scrim = glassScrim()
        SideEffect {
            (dialogView.parent as? DialogWindowProvider)?.window?.let { w ->
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                w.setDimAmount(scrim)
            }
        }
        Box(Modifier.padding(horizontal = DialogScreenMargin).then(cardModifier).clip(shape)) {
            BlurPanel(Modifier.matchParentSize(), topCorner = DialogCorner, tinted = true, allCorners = true)
            // Same refraction lens as the nav bar's pill (dark themes, Android 13+, not in Power save): the page
            // behind the card is bent at the rim and lightly blurred, so the card reads as thick glass.
            // Everywhere else the card is exactly the blurred panel above.
            val pal = LocalPalette.current
            if (pal.dark && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !PowerSave.on) {
                val cornerPx = with(LocalDensity.current) { DialogCorner.toPx() }
                // Exactly the tint of the blurred panel under it (BlurPanel), so the card looks the same with or
                // without the lens. (It used to be 20% thinner here, which made lens cards the most see-through.)
                val lensTint = pal.navPanel.cardSolid().toArgb()
                val buf = remember { FloatArray(7) }
                AndroidView(
                    factory = { ctx -> GlassLensView(ctx) },
                    modifier = Modifier.matchParentSize(),
                    update = { v ->
                        v.tint = lensTint
                        // The whole card is the lens: left, top, width, height, radius, alpha, bulge.
                        v.geom = {
                            buf[0] = 0f; buf[1] = 0f
                            buf[2] = v.width.toFloat(); buf[3] = v.height.toFloat()
                            buf[4] = cornerPx; buf[5] = 1f; buf[6] = 0.2f
                            buf
                        }
                    }
                )
                // The lens covers the panel's own hairline, so frame the card again.
                Box(Modifier.matchParentSize().hairlineBorder(shape))
            }
            // Top-lit glass rim (same as the nav bar): bright along the top edge, faint down the sides.
            val darkRim = LocalPalette.current.dark
            Box(
                Modifier.matchParentSize().drawBehind {
                    val sw = 0.75.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = if (darkRim) 0.30f else 0.70f),
                            0.5f to Color.White.copy(alpha = 0.04f),
                            1f to Color.White.copy(alpha = if (darkRim) 0.12f else 0.30f)
                        ),
                        topLeft = Offset(sw / 2f, sw / 2f),
                        size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
                        cornerRadius = CornerRadius(DialogCorner.toPx() - sw / 2f),
                        style = Stroke(width = sw)
                    )
                }
            )
            Column(
                Modifier.then(
                    if (width != null) Modifier.width(width)
                    else Modifier.widthIn(min = DialogMinWidth, max = DialogMaxWidth).width(IntrinsicSize.Max)
                ),
                content = content
            )
        }
    }
}

/**
 * A floating glass card for forms and lists that used to be bottom sheets: same material and corner as
 * every dialog, centred, [width] wide, and never taller than 86% of the screen (content scrolls inside it).
 * [content] receives [close], which just dismisses.
 */
@Composable
fun GlassFloatingCard(
    onDismiss: () -> Unit,
    width: Dp = 340.dp,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit
) {
    val maxHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.86f
    GlassDialogShell(onDismiss, width) {
        Column(
            Modifier
                .heightIn(max = maxHeight)
                .imePadding()
                .padding(top = 24.dp)
        ) { content(onDismiss) }
    }
}

/**
 * Title, body and buttons in one glass card. Drop-in for the Material AlertDialog the app used before:
 * same slots, same button order (dismiss on the left of confirm), no Material surface.
 */
@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
    width: Dp? = null
) {
    val p = LocalPalette.current
    GlassDialogShell(onDismissRequest, width) {
        Column(Modifier.padding(start = 26.dp, end = 26.dp, top = 26.dp, bottom = 14.dp)) {
            if (title != null) {
                CompositionLocalProvider(LocalContentColor provides p.text) {
                    ProvideTextStyle(TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold)) { title() }
                }
            }
            if (text != null) {
                if (title != null) Spacer(Modifier.height(12.dp))
                CompositionLocalProvider(LocalContentColor provides p.sub) {
                    ProvideTextStyle(TextStyle(fontSize = 14.sp, lineHeight = 19.sp)) { text() }
                }
            }
            Row(
                Modifier.align(Alignment.End).padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}

/** How many glass dialogs are on screen; MainScreen blurs the background while this is above zero. */
object OpenDialogs { var count by mutableStateOf(0) }
