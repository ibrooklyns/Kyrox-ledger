package com.kyrox.ledger

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.format.DateTimeFormatter
import androidx.compose.material3.Text

/** Small padlock used on every locked Pro control. */
@Composable
fun LockGlyph(tint: Color, size: Dp = 12.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.13f
        // Shackle
        drawArc(
            tint, 180f, 180f, false,
            topLeft = Offset(w * 0.25f, h * 0.06f), size = Size(w * 0.5f, h * 0.56f),
            style = Stroke(stroke)
        )
        // Body
        drawRoundRect(
            tint, topLeft = Offset(w * 0.12f, h * 0.42f), size = Size(w * 0.76f, h * 0.54f),
            cornerRadius = CornerRadius(w * 0.14f)
        )
    }
}

/** The "PRO" pill shown next to the Settings title once Pro is active. */
@Composable
fun ProBadge(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val start = p.accent
    val end = lerp(p.accent, Color(0xFFBF5AF2), 0.55f)
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(listOf(start, end)))
            .semantics { contentDescription = "Pro active" }
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text("PRO", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
    }
}

private val ProPerks = listOf(
    "All accent colours, plus your own",
    "More than ${ProLimits.FREE_PER_PROVIDER} accounts per AI service",
    "More than ${ProLimits.FREE_PROVIDERS} AI services",
    "Account power rating"
)

private fun copyPlain(context: Context, label: String, text: String) {
    runCatching {
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

private fun pastePlain(context: Context): String = runCatching {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
        .primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
}.getOrDefault("")

/** Upgrade sheet: what Pro unlocks, this device's code and the key field. Shows the license when already Pro. */
@Composable
fun ProSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    GlassSheet(onDismiss = onDismiss) { close ->
        val p = LocalPalette.current
        val context = LocalContext.current
        val haptic = rememberHaptic()
        val license by vm.license.collectAsState()
        val code = remember { vm.deviceCode }
        var key by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }

        SheetHeader("Pro", onCancel = close)
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            val lic = license
            if (lic != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProBadge()
                    Spacer(Modifier.width(8.dp))
                    Text("Pro is active", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Licensed to ${lic.name.ifBlank { "this device" }} · since ${lic.issued.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}",
                    color = p.sub, fontSize = 13.sp
                )
                Spacer(Modifier.height(16.dp))
                FilledButton("Done", { close() }, Modifier.fillMaxWidth())
            } else {

            Text("Unlock everything", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(24.dp)).padding(14.dp)) {
                ProPerks.forEach { perk ->
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(p.accent))
                        Spacer(Modifier.width(10.dp))
                        Text(perk, color = p.text, fontSize = 14.sp)
                    }
                }
            }

            Text("1. Send this code to the developer", color = p.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(AppCardShape)
                    .background(p.insetSurface)
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    code, color = p.text, fontSize = 15.sp, fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)
                )
                TintButton("Copy", {
                    copyPlain(context, "Device code", code)
                    haptic(Haptic.CONFIRM)
                    vm.showToast("Device code copied")
                }, Modifier.width(80.dp), height = 36.dp, fontSize = 14.sp)
            }

            Text("2. Paste the key you get back", color = p.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
            IosField(
                value = key,
                onChange = { key = it; error = null },
                placeholder = "KLP-…",
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                minLines = 2,
                capitalization = KeyboardCapitalization.Characters,
                showDone = false
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TintButton("Paste", {
                    key = pastePlain(context).trim()
                    error = null
                }, Modifier.weight(1f), height = 40.dp, fontSize = 14.sp)
            }
            val err = error
            if (err != null) {
                Text(err, color = p.red, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(14.dp))
            FilledButton(
                "Activate",
                {
                    val result = vm.activatePro(key)
                    if (result == null) {
                        haptic(Haptic.CONFIRM)
                        vm.showToast("Pro unlocked")
                        close()
                    } else {
                        haptic(Haptic.ERROR)
                        error = result
                    }
                },
                Modifier.fillMaxWidth(),
                enabled = key.isNotBlank()
            )
            }
        }
    }
}
