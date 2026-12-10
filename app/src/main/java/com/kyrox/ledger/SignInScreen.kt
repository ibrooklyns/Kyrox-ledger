package com.kyrox.ledger

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Front page shown on first launch. Signing in with Google is optional: the Google button is the
 * highlighted action, and "Continue without an account" below it lets the user straight into the app.
 *
 * Everything is drawn from the app's own pieces (palette, fonts, hairlines, buttons, status pills,
 * logo badges, the splash mark), so it follows Light / Dark / True black and the user's accent.
 *
 * @param loading true while the Google account picker / token exchange is running (buttons lock).
 * @param error   a short message to show above the buttons when the last attempt failed, or null.
 * @param onContinueWithGoogle starts the Google sign-in. Called at most once per 700 ms.
 * @param onSkip  enters the app without an account.
 */
@Composable
fun SignInScreen(
    loading: Boolean,
    error: String?,
    onContinueWithGoogle: () -> Unit,
    onSkip: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val reduced = remember { motionReduced(context) }
    val haptic = rememberHaptic()
    val accentText = if (p.dark) lerp(p.accent, Color.White, 0.35f) else p.accent

    LaunchedEffect(error) { if (error != null) haptic(Haptic.ERROR) }

    Box(
        Modifier
            .fillMaxSize()
            .background(p.bg)
            // One soft pool of the user's accent at the top edge: the only decoration on the page.
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(
                            p.accent.copy(alpha = if (p.dark) 0.20f else 0.13f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, 0f),
                        radius = size.width * 1.05f
                    )
                )
            }
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {

            // ---- Top: brand, headline, preview. Scrolls on small screens; the button never does. ----
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
            ) {
                Spacer(Modifier.height(20.dp))

                Row(Modifier.reveal(0, reduced), verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.prism_app_icon),
                        contentDescription = null,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.app_name).uppercase(),
                        color = p.sub,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.3.em
                    )
                }

                Spacer(Modifier.height(44.dp))

                Text(
                    text = buildAnnotatedString {
                        append("Every AI account,\n")
                        withStyle(SpanStyle(color = accentText)) { append("one calm ledger.") }
                    },
                    color = p.text,
                    fontSize = 36.sp,
                    lineHeight = 42.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp,
                    modifier = Modifier.reveal(1, reduced)
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "See which account is ready next, track every reset window, and hand work " +
                        "over without losing the thread.",
                    color = p.sub,
                    fontSize = 16.sp,
                    lineHeight = 23.sp,
                    modifier = Modifier.reveal(2, reduced)
                )

                Spacer(Modifier.height(32.dp))

                // Faded preview of the app: a taste of what is inside.
                Box(Modifier.fillMaxWidth().reveal(3, reduced)) { PreviewCard() }

                Spacer(Modifier.height(24.dp))
            }

            // ---- Bottom: actions, pinned. ----
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 18.dp)
                    .animateContentSize()
                    .reveal(4, reduced),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (error != null) {
                    Text(
                        error,
                        color = p.red,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                GoogleButton(loading = loading, onClick = onContinueWithGoogle)

                Spacer(Modifier.height(10.dp))

                TintButton(
                    text = "Continue without an account",
                    onClick = { if (!loading) onSkip() },
                    modifier = Modifier.fillMaxWidth(),
                    height = 52.dp
                )

                Spacer(Modifier.height(14.dp))

                Text(
                    "A Google account is optional. You can use ${stringResource(R.string.app_name)} without one.",
                    color = p.sub,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Preview of the app
// ---------------------------------------------------------------------------------------------

private data class PreviewRow(
    val provider: Provider,
    val task: String,
    val label: String,
    val color: Color,
    val blink: Boolean = false
)

/** Three sample cards in the app's own card style; the bottom fades out under the lock. */
@Composable
private fun PreviewCard() {
    val p = LocalPalette.current
    val shape = AppCardShape
    val rows = listOf(
        PreviewRow(Provider.CLAUDE, "Refactor billing flow", "READY", p.green),
        PreviewRow(Provider.CHATGPT, "Draft launch email", "RUNNING", p.running),
        PreviewRow(Provider.GEMINI, "Research competitors", "COOLING", p.orange, blink = true)
    )
    Column(
        Modifier
            .fillMaxWidth()
            // Fade is applied BEFORE the surface so the fill, border and rows all dissolve together.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black, 0.5f to Color.Black, 1f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
            .cardSurface(shape)
            .padding(vertical = 6.dp)
    ) {
        rows.forEachIndexed { i, r ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProviderBadge(r.provider, 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        r.provider.label, color = p.text, fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        r.task, color = p.task, fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(r.label, r.color, r.blink)
            }
            if (i < rows.lastIndex) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 68.dp)
                        .height(HairlineWidth)
                        .background(p.hairline)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Google button
// ---------------------------------------------------------------------------------------------

/**
 * The standard white Google button: it is the one bright element on the page, so it reads as THE
 * action in every theme. Same press-shrink, haptic and double-tap guard as the app's own buttons.
 */
@Composable
private fun GoogleButton(loading: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val shape = AppCardShape
    val ink = Color(0xFF1F1F1F)
    val source = remember { MutableInteractionSource() }
    val lastTap = remember { longArrayOf(-10_000L) }

    Box(
        Modifier
            .fillMaxWidth()
            .pressShrink(source)
            .height(58.dp)
            .then(
                if (p.dark) {
                    // Soft white halo, drawn from plain outlines like the app's FilledButton glow.
                    Modifier.drawBehind {
                        listOf(2.dp to 0.10f, 6.dp to 0.06f, 12.dp to 0.03f).forEach { (grow, a) ->
                            val g = grow.toPx()
                            drawRoundRect(
                                color = Color.White.copy(alpha = a),
                                topLeft = Offset(-g, -g),
                                size = Size(size.width + 2f * g, size.height + 2f * g),
                                cornerRadius = CornerRadius(24.dp.toPx() + g)
                            )
                        }
                    }
                } else {
                    Modifier.shadow(
                        elevation = 8.dp, shape = shape, clip = false,
                        ambientColor = Color(0x22000000), spotColor = Color(0x33000000)
                    )
                }
            )
            .clip(shape)
            .background(if (p.dark) WhiteButtonFill else Color.White)
            .hairlineBorder(shape)
            .buttonRim(shape, if (p.dark) Color.White else Color(0xFFCFCFD4))
            .clickable(interactionSource = source, indication = null, role = Role.Button) {
                if (loading) return@clickable
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastTap[0] >= 700L) {
                    lastTap[0] = now
                    haptic(Haptic.CONFIRM)
                    onClick()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (loading) {
                CircularProgressIndicator(Modifier.size(20.dp), color = ink, strokeWidth = 2.dp)
            } else {
                GoogleG(22.dp)
            }
            Spacer(Modifier.width(12.dp))
            Text(
                if (loading) "Signing in…" else "Continue with Google",
                color = ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1
            )
        }
    }
}

/**
 * The four-colour Google "G", drawn with arcs so no image asset is needed. For store review you may
 * prefer to swap this for Google's official SVG/PNG from developers.google.com/identity/branding-guidelines.
 */
@Composable
private fun GoogleG(size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val stroke = s * 0.20f
        val r = (s - stroke) / 2f
        val topLeft = Offset(stroke / 2f, stroke / 2f)
        val arcSize = Size(2f * r, 2f * r)
        fun arc(color: Color, start: Float, sweep: Float) = drawArc(
            color = color, startAngle = start, sweepAngle = sweep, useCenter = false,
            topLeft = topLeft, size = arcSize, style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )
        arc(Color(0xFFEA4335), 215f, 100f) // top
        arc(Color(0xFFFBBC05), 135f, 80f)  // left
        arc(Color(0xFF34A853), 45f, 90f)   // bottom
        arc(Color(0xFF4285F4), 0f, 45f)    // lower right
        drawRect(                           // the bar of the G
            Color(0xFF4285F4),
            topLeft = Offset(s / 2f, s / 2f - stroke / 2f),
            size = Size(s / 2f, stroke)
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Entrance
// ---------------------------------------------------------------------------------------------

/** Fade + 18dp rise, staggered by [index]. With reduced motion / power save it just shows. */
@Composable
private fun Modifier.reveal(index: Int, reduced: Boolean): Modifier {
    val a = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            delay(70L * index)
            a.animateTo(1f, pTween(480))
        }
    }
    return this.graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * 18.dp.toPx()
    }
}
