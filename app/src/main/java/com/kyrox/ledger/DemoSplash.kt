package com.kyrox.ledger

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * State of the full-screen demo switching splash.
 * [entering] = going into demo (true) or back to real data (false); [done] = switch applied, showing the result.
 */
data class DemoSplashState(val entering: Boolean, val done: Boolean, val count: Int = 0, val empty: Boolean = false)

/** Full-screen, input-blocking splash shown while demo mode is switched on or off (and on launch while demo is active). */
@Composable
fun DemoSwitchSplash(state: DemoSplashState?) {
    val p = LocalPalette.current
    // Keep the last state so the text doesn't blank out during the fade-out.
    var last by remember { mutableStateOf(state) }
    if (state != null) last = state
    val s = last ?: return

    // Swallow the system back button while the splash is up.
    BackHandler(enabled = state != null) {}

    AnimatedVisibility(
        visible = state != null,
        enter = fadeIn(pTween(250)),
        exit = fadeOut(pTween(250))
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) { detectTapGestures { } },
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 32.dp)
            ) {
                // Official Prism mark with the app name right next to it.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.prism_mark_color),
                        contentDescription = null,
                        modifier = Modifier.width(40.dp).aspectRatio(PRISM_MARK_RATIO)
                    )
                    Spacer(Modifier.width(14.dp))
                    // Whole name on one line, sized to sit comfortably beside the logo.
                    Text(
                        stringResource(R.string.app_name).uppercase(),
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.04.em,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Spacer(Modifier.height(28.dp))
                Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(84.dp).border(2.dp, Color(0xFF2A2A2C), CircleShape))
                    if (s.done) {
                        Icon(Icons.Default.Check, null, tint = p.orange, modifier = Modifier.size(34.dp))
                    } else {
                        // Power save: a still arc instead of an endless spin.
                        val angle = if (PowerSave.on) 0f else {
                            val t = rememberInfiniteTransition(label = "demoSpin")
                            val spin by t.animateFloat(
                                0f, 360f,
                                infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
                                label = "angle"
                            )
                            spin
                        }
                        Canvas(Modifier.size(84.dp)) {
                            val w = 2.dp.toPx()
                            drawArc(
                                color = p.orange, startAngle = angle - 90f, sweepAngle = 90f,
                                useCenter = false, topLeft = Offset(w / 2, w / 2),
                                size = Size(size.width - w, size.height - w),
                                style = Stroke(w, cap = StrokeCap.Round)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
                if (s.entering) {
                    Text(
                        "DEMO MODE", fontSize = 11.sp, color = p.orange,
                        modifier = Modifier
                            .clip(AppPillShape)
                            .border(0.5.dp, p.orange, AppPillShape)
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                }
                Text(
                    when {
                        s.entering && !s.done -> "Switching to demo mode"
                        s.entering -> "Demo mode is on"
                        !s.done -> "Returning to your data"
                        else -> "Demo mode is off"
                    },
                    fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    when {
                        s.entering && !s.done && s.empty -> "Hiding your personal data. Nothing is deleted. You start with an empty ledger for this session, and anything you add is discarded when you exit."
                        s.entering && !s.done -> "Hiding your personal data. Nothing is deleted. Fake accounts, groups and history are generated for this session and discarded when you exit."
                        s.entering && s.empty -> "Empty demo ready. Add accounts, groups and tasks to try the app from scratch."
                        s.entering -> if (s.count > 0) "${s.count} sample accounts in 5 groups. Edit anything freely." else "Sample accounts, groups and history are ready. Edit anything freely."
                        !s.done -> "Restoring your accounts, groups and history."
                        else -> "Demo data discarded. Your real ledger is back."
                    },
                    fontSize = 13.sp, lineHeight = 17.sp, color = Color(0xFFBDBDC3),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** Height of the orange demo banner; the pages are pushed down by this much while demo mode is on. */
val DemoBannerHeight = 18.dp

/**
 * Persistent demo marker: an orange banner with a centered "DEMO MODE" label, placed right under the
 * system status bar (the app's top edge). Non-interactive; the pages make room for it ([DemoBannerHeight]).
 */
@Composable
fun DemoBadge(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    // Starts right under the system status bar (the app's top edge), not behind it.
    Box(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(DemoBannerHeight)
            .background(p.bg)
            .background(p.orange.copy(alpha = 0.16f))
    ) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(p.orange))
        Text(
            "DEMO MODE", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = p.orange,
            letterSpacing = 1.sp,
            modifier = Modifier.align(Alignment.Center).padding(top = 1.dp)
        )
    }
}
