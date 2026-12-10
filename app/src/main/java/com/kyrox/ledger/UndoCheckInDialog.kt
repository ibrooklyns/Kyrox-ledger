package com.kyrox.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Asked before "Undo" cancels a check-in: undoing drops the running timer and can't be reversed, so one
 * stray tap must not do it. A slim floating glass card (same shell as every dialog) with two stacked
 * buttons: Keep checked in (the safe, filled one on top) and Undo check-in (plain red text below).
 * Tapping outside, or Keep checked in, changes nothing.
 */
@Composable
fun UndoCheckInDialog(
    a: Account,
    now: Long,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val buzz = rememberHaptic()
    val shape = RoundedCornerShape(50)
    val keepFill = if (p.dark) WhiteButtonFill else p.text
    val keepInk = if (p.dark) Color(0xFF191919) else Color.White
    val left = a.resetAt - now
    val info = if (left > 0L) "This clears the timer, ${fmtRemaining(left)} left. It can't be brought back."
    else "This cancels the check-in. It can't be brought back."

    GlassDialogShell(onDismissRequest = onDismiss, width = 300.dp) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UndoGlyph(p.orange, 20.dp)
                Text("Undo check-in?", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(4.dp))
            Text(info, color = p.sub, fontSize = 13.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(12.dp))
            val keepSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .pressShrink(keepSource)
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(shape)
                    .background(keepFill)
                    .buttonRim(shape, whiteButtonRim(p))
                    .clickable(interactionSource = keepSource, indication = null, role = Role.Button, onClick = onDismiss)
                    .semantics { contentDescription = "Keep checked in" },
                contentAlignment = Alignment.Center
            ) {
                Text("Keep checked in", color = keepInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(6.dp))
            val undoSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .pressShrink(undoSource)
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(shape)
                    .clickable(interactionSource = undoSource, indication = null, role = Role.Button) {
                        buzz(Haptic.CONFIRM)
                        onConfirm()
                    }
                    .semantics { contentDescription = "Undo check-in" },
                contentAlignment = Alignment.Center
            ) {
                Text("Undo check-in", color = p.red, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Asked before "Disconnect" removes an account from a shared task, so one stray tap can't do it. */
@Composable
fun DisconnectTaskDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val buzz = rememberHaptic()
    val shape = RoundedCornerShape(50)
    val keepFill = if (p.dark) WhiteButtonFill else p.text
    val keepInk = if (p.dark) Color(0xFF191919) else Color.White

    GlassDialogShell(onDismissRequest = onDismiss, width = 300.dp) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Disconnect from task?", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(4.dp))
            Text("$name will be removed from this shared task.", color = p.sub, fontSize = 13.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(12.dp))
            val keepSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .pressShrink(keepSource)
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(shape)
                    .background(keepFill)
                    .buttonRim(shape, whiteButtonRim(p))
                    .clickable(interactionSource = keepSource, indication = null, role = Role.Button, onClick = onDismiss)
                    .semantics { contentDescription = "Keep connected" },
                contentAlignment = Alignment.Center
            ) {
                Text("Keep connected", color = keepInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(6.dp))
            val dropSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .pressShrink(dropSource)
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(shape)
                    .clickable(interactionSource = dropSource, indication = null, role = Role.Button) {
                        buzz(Haptic.CONFIRM)
                        onConfirm()
                    }
                    .semantics { contentDescription = "Disconnect" },
                contentAlignment = Alignment.Center
            ) {
                Text("Disconnect", color = p.red, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
