package com.kyrox.ledger

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Compact wheel date picker in the app's glass dialog (same material as every other dialog, so the
 * Transparency setting and Power save apply). Returns the date as epoch millis at 12:00 local time,
 * exactly what the old system date picker produced, so callers keep their `Long?` due date unchanged.
 *
 * [initialMillis] null opens on today. Cancel, tapping outside and Back dismiss without changes.
 */
@Composable
fun GlassDatePickerDialog(
    title: String = "Due date",
    initialMillis: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    minYear: Int = 2000,
    maxYear: Int = 2100
) {
    val p = LocalPalette.current
    val zone = remember { ZoneId.systemDefault() }
    var ymd by remember {
        val start = initialMillis?.let { millisToYmd(it, zone) }
            ?: LocalDate.now(zone).let { WheelYmd(it.year, it.monthValue, it.dayOfMonth) }
        mutableStateOf(WheelYmd(start.year.coerceIn(minYear, maxYear), start.month, clampDay(start.year.coerceIn(minYear, maxYear), start.month, start.day)))
    }
    val readout = remember(ymd) {
        LocalDate.of(ymd.year, ymd.month, ymd.day)
            .format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.getDefault()))
    }
    // Screen readers hear the date only after the wheels have been still for ~500 ms.
    var spoken by remember { mutableStateOf(readout) }
    LaunchedEffect(readout) {
        delay(500)
        spoken = readout
    }

    GlassDialogShell(onDismissRequest = onDismiss, width = 300.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(title, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(
                readout, color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, maxLines = 1,
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = spoken
                }
            )
            Spacer(Modifier.height(6.dp))
            WheelDatePicker(
                year = ymd.year, month = ymd.month, day = ymd.day,
                onChange = { y, m, d -> ymd = WheelYmd(y, m, d) },
                minYear = minYear, maxYear = maxYear
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TintButton("Cancel", onDismiss, Modifier.weight(1f))
                FilledButton("OK", { onConfirm(dateToMillis(ymd.year, ymd.month, ymd.day, zone)) }, Modifier.weight(1f))
            }
        }
    }
}
