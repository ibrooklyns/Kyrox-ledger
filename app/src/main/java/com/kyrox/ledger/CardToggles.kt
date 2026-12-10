package com.kyrox.ledger

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One switch per card part, used by the group menu dialog. (Settings > Appearance uses chips, see CardPartChips.) */
@Composable
internal fun CardToggleRows(
    toggles: CardToggles,
    inset: androidx.compose.ui.unit.Dp = 14.dp,
    onChange: (CardPart, Boolean) -> Unit
) {
    val haptic = rememberHaptic()
    CardPart.entries.forEachIndexed { i, part ->
        if (i > 0) Hairline(inset)
        SwitchRow(
            title = part.label,
            subtitle = part.hint,
            checked = toggles.shows(part),
            inset = inset,
            onChange = { haptic(Haptic.SELECT); onChange(part, it) }
        )
    }
}

/**
 * "Card details" for one group, or for every group when [global] is set: switches for what the account
 * cards display. A group follows the global setting until one of its switches is touched; "Use global"
 * hands it back.
 */
@Composable
internal fun GroupTogglesDialog(
    group: String,
    toggles: CardToggles,
    hasOwn: Boolean,
    onChange: (CardPart, Boolean) -> Unit,
    onUseGlobal: () -> Unit,
    onDismiss: () -> Unit,
    global: Boolean = false
) {
    val p = LocalPalette.current
    GlassDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Card details", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                // A group shows its own name here; the All pill's global dialog has no group name to show.
                if (!global) Text(group, color = p.sub, fontSize = 13.sp, maxLines = 1)
            }
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                CardToggleRows(toggles, inset = 0.dp, onChange = onChange)
                Spacer(Modifier.height(10.dp))
                Text(
                    if (global) "Global settings. Applies to every group that has no card details of its own. Also in Settings › Appearance."
                    else "Applies to this group only. For all groups, use the menu on the All pill or go to Settings › Appearance.",
                    color = p.faint, fontSize = 11.sp, lineHeight = 14.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = p.text, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            if (hasOwn) TextButton(onClick = onUseGlobal) { Text("Use global", color = p.sub) }
        }
    )
}
