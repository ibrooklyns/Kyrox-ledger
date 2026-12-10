package com.kyrox.ledger

import android.os.Bundle
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** The opening splash plays once per app process: not again on rotation or when the activity is recreated. */
object LaunchSplashGate {
    private var played = false

    /** True the first time it is asked on a fresh start. */
    fun shouldPlay(savedInstanceState: Bundle?): Boolean {
        if (savedInstanceState != null || played) return false
        played = true
        return true
    }
}

/**
 * Opening splash (mockup B): pure black, the white logo, a short hairline, then the app name in small,
 * widely spaced capitals, slightly dimmer than white. Fades in, holds, fades out over the app, which is
 * already loading underneath. Taps are blocked for its short run. With reduced motion it simply shows
 * and disappears, with no fades.
 */
@Composable
fun LaunchSplash(onDone: () -> Unit) {
    val context = LocalContext.current
    val reduced = remember { motionReduced(context) }
    val content = remember { Animatable(0f) }
    val cover = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        if (reduced) {
            content.snapTo(1f)
            delay(600)
            cover.snapTo(0f)
        } else {
            content.animateTo(1f, tween(350))
            delay(650)
            cover.animateTo(0f, tween(350))
        }
        onDone()
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = cover.value }
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .padding(bottom = 40.dp)
                .graphicsLayer { alpha = content.value },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.prism_mark_color),
                contentDescription = null,
                modifier = Modifier.width(60.dp).aspectRatio(PRISM_MARK_RATIO)
            )
            Spacer(Modifier.height(36.dp))
            Box(Modifier.width(28.dp).height(1.dp).background(Color.White.copy(alpha = 0.35f)))
            Spacer(Modifier.height(36.dp))
            // Letter spacing also trails the last letter, so a matching start padding keeps the name centred.
            Text(
                stringResource(R.string.app_name).uppercase(),
                color = Color(0xFFA3A3A3),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.36.em,
                modifier = Modifier.padding(start = 4.7.dp)
            )
        }
    }
}
