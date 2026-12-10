package com.kyrox.ledger

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * The app lock cover, the topmost layer of the activity. It is invisible while the app is unlocked and
 * takes no touches then; once locked it fades in (instantly on a cold start) and fades out with a small
 * zoom when the phone confirms it is you.
 */
@Composable
fun AppLockLayer() {
    AnimatedVisibility(
        visible = AppLock.locked,
        enter = fadeIn(pTween(140)),
        exit = fadeOut(pTween(300)) + scaleOut(pTween(300), targetScale = 1.05f)
    ) {
        LockScreen()
    }
}

@Composable
private fun LockScreen() {
    val p = LocalPalette.current
    val context = LocalContext.current
    val activity = remember(context) { context.hostActivity() }
    val haptic = rememberHaptic()
    val message = AppLock.message

    // Back goes to the home screen. It never reveals the app underneath.
    BackHandler { activity?.moveTaskToBack(true) }

    // Ask as soon as the lock appears, and again each time the app is brought back to the front.
    val tick = AppLock.resumeTick
    LaunchedEffect(tick) {
        delay(350)
        if (activity != null) AppLock.requestUnlock(activity, auto = true)
    }

    val glow = p.accent.copy(alpha = if (p.dark) 0.18f else 0.10f)
    Box(
        Modifier
            .fillMaxSize()
            .background(p.bg)
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(glow, Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.30f),
                        radius = size.width * 0.95f
                    )
                )
            }
            // Swallow every touch so nothing underneath can be reached.
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        Column(
            Modifier
                .align(Alignment.Center)
                .padding(bottom = 96.dp, start = 32.dp, end = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // The app tile.
            Box(
                Modifier
                    .size(96.dp)
                    .clip(AppCardShape)
                    .background(p.elev1)
                    .hairlineBorder(AppCardShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(if (p.dark) R.drawable.prism_mark_color else R.drawable.prism_mark_color_light),
                    contentDescription = null,
                    modifier = Modifier.height(48.dp).aspectRatio(PRISM_MARK_RATIO)
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                stringResource(R.string.app_name),
                color = p.text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SettingsIcon(SettingsIconKind.Lock, p.sub, 15.dp)
                Spacer(Modifier.width(6.dp))
                Text("Locked", color = p.sub, fontSize = 15.sp)
            }
            if (message != null) {
                Spacer(Modifier.height(18.dp))
                Text(
                    message, color = p.red, fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { contentDescription = "Unlock failed. $message" }
                )
            }
        }

        // The one action, at the thumb.
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 44.dp, start = 32.dp, end = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .width(220.dp)
                    .height(52.dp)
                    .clip(AppCardShape)
                    .background(p.accent)
                    .pressable(Role.Button) {
                        haptic(Haptic.SELECT)
                        if (activity != null) AppLock.requestUnlock(activity, auto = false)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("Unlock", color = p.onAccent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Use your fingerprint, face or screen lock",
                color = p.faint, fontSize = 12.sp, textAlign = TextAlign.Center
            )
        }
    }
}
