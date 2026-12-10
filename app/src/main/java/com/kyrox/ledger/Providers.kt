package com.kyrox.ledger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * Provider logo in a circular slot: the LogoKit logo of the service's domain (see LogoKit.kt) or, while
 * there is no key / no connection / no logo, the drawn mark or letter badge. The artwork is scaled
 * uniformly and cropped to the circle, so it never distorts.
 */
@Composable
fun ProviderLogo(provider: Provider, size: Dp, modifier: Modifier = Modifier) {
    DomainLogo(provider, size, modifier, CircleShape)
}

/** The same logo in the soft squircle app-icon shape (rows, tiles, chips), on the theme-adapted logo plate. */
@Composable
fun ProviderBadge(provider: Provider, size: Dp) {
    DomainLogo(provider, size, Modifier, RoundedCornerShape(size * 0.28f))
}

/** Services that have a hand-drawn mark below; every other service gets a clean letter monogram. */
private val DrawnMarks = setOf(
    Provider.CLAUDE, Provider.CHATGPT, Provider.GEMINI, Provider.DEEPSEEK, Provider.PERPLEXITY,
    Provider.GROK, Provider.COPILOT, Provider.CURSOR, Provider.MISTRAL, Provider.META,
    Provider.QWEN, Provider.OTHER
)

/** "Perplexity AI" -> "PA", "Claude" -> "C", "Kimi" -> "K". */
internal fun monogram(label: String): String {
    val words = label.split(' ', '.', '-').filter { it.isNotBlank() }
    val letters = when {
        words.size >= 2 -> "" + words[0][0] + words[1][0]
        words.size == 1 -> "" + words[0][0]
        else -> "?"
    }
    return letters.uppercase()
}

/** Letter badge: brand colour tile with the service's initials. */
@Composable
private fun MonogramBadge(provider: Provider, size: Dp) {
    val text = monogram(provider.label)
    val fontSize = with(LocalDensity.current) { (size * (if (text.length > 1) 0.36f else 0.46f)).toSp() }
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.25f))
            .background(provider.brand),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontSize = fontSize, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/**
 * What is shown whenever no remote logo is available (no key, switch off, offline, 404, still loading):
 * the stylised drawn mark for the best-known services, a letter monogram for all the others.
 */
@Composable
fun ProviderFallback(provider: Provider, size: Dp) {
    if (provider !in DrawnMarks) {
        MonogramBadge(provider, size)
        return
    }
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val c = Offset(s / 2f, s / 2f)
        val w = Color.White
        drawRoundRect(
            provider.brand,
            size = Size(s, s),
            cornerRadius = CornerRadius(s * 0.25f, s * 0.25f)
        )
        when (provider) {
            Provider.CLAUDE -> {
                for (i in 0 until 12) {
                    val a = Math.toRadians(i * 30.0)
                    val dx = cos(a).toFloat()
                    val dy = sin(a).toFloat()
                    val outer = if (i % 2 == 0) 0.37f else 0.29f
                    drawLine(
                        w,
                        c + Offset(dx * s * 0.09f, dy * s * 0.09f),
                        c + Offset(dx * s * outer, dy * s * outer),
                        strokeWidth = s * 0.075f,
                        cap = StrokeCap.Round
                    )
                }
            }
            Provider.CHATGPT -> {
                for (deg in listOf(0f, 60f, 120f)) {
                    rotate(deg, c) {
                        drawOval(
                            w,
                            topLeft = Offset(s * 0.35f, s * 0.15f),
                            size = Size(s * 0.30f, s * 0.70f),
                            style = Stroke(width = s * 0.065f)
                        )
                    }
                }
            }
            Provider.GEMINI -> {
                val star = Path().apply {
                    moveTo(c.x, s * 0.13f)
                    quadraticBezierTo(c.x, c.y, s * 0.87f, c.y)
                    quadraticBezierTo(c.x, c.y, c.x, s * 0.87f)
                    quadraticBezierTo(c.x, c.y, s * 0.13f, c.y)
                    quadraticBezierTo(c.x, c.y, c.x, s * 0.13f)
                    close()
                }
                drawPath(star, w)
            }
            Provider.DEEPSEEK -> {
                drawOval(w, Offset(s * 0.16f, s * 0.36f), Size(s * 0.58f, s * 0.34f))
                val tail = Path().apply {
                    moveTo(s * 0.70f, s * 0.52f)
                    lineTo(s * 0.88f, s * 0.34f)
                    lineTo(s * 0.86f, s * 0.64f)
                    close()
                }
                drawPath(tail, w)
                drawCircle(provider.brand, radius = s * 0.035f, center = Offset(s * 0.30f, s * 0.48f))
            }
            Provider.PERPLEXITY -> {
                val sw = s * 0.07f
                drawLine(w, Offset(c.x, s * 0.17f), Offset(c.x, s * 0.83f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(w, Offset(s * 0.22f, s * 0.33f), Offset(s * 0.78f, s * 0.67f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(w, Offset(s * 0.78f, s * 0.33f), Offset(s * 0.22f, s * 0.67f), strokeWidth = sw, cap = StrokeCap.Round)
            }
            Provider.GROK -> {
                drawCircle(w, radius = s * 0.24f, center = c, style = Stroke(width = s * 0.075f))
                drawLine(
                    w, Offset(s * 0.22f, s * 0.78f), Offset(s * 0.78f, s * 0.22f),
                    strokeWidth = s * 0.075f, cap = StrokeCap.Round
                )
            }
            Provider.COPILOT -> {
                rotate(-18f, c) {
                    drawRoundRect(
                        w, Offset(s * 0.27f, s * 0.2f), Size(s * 0.26f, s * 0.6f),
                        CornerRadius(s * 0.13f, s * 0.13f)
                    )
                    drawRoundRect(
                        w.copy(alpha = 0.72f), Offset(s * 0.5f, s * 0.2f), Size(s * 0.24f, s * 0.6f),
                        CornerRadius(s * 0.12f, s * 0.12f)
                    )
                }
            }
            Provider.CURSOR -> {
                val tri = Path().apply {
                    moveTo(s * 0.28f, s * 0.20f)
                    lineTo(s * 0.80f, s * 0.50f)
                    lineTo(s * 0.28f, s * 0.80f)
                    close()
                }
                drawPath(tri, w)
            }
            Provider.MISTRAL -> {
                val cell = s * 0.12f
                val ox = s * 0.2f
                val oy = s * 0.2f
                val cells = ArrayList<Pair<Int, Int>>()
                for (r in 0 until 5) {
                    cells.add(0 to r)
                    cells.add(4 to r)
                }
                cells.add(1 to 1)
                cells.add(3 to 1)
                cells.add(2 to 2)
                for ((col, row) in cells) {
                    drawRect(
                        w,
                        topLeft = Offset(ox + col * cell, oy + row * cell),
                        size = Size(cell * 0.92f, cell * 0.92f)
                    )
                }
            }
            Provider.META -> {
                val st = Stroke(width = s * 0.07f)
                drawOval(w, Offset(s * 0.13f, s * 0.32f), Size(s * 0.42f, s * 0.36f), style = st)
                drawOval(w, Offset(s * 0.45f, s * 0.32f), Size(s * 0.42f, s * 0.36f), style = st)
            }
            Provider.QWEN -> {
                drawCircle(w, radius = s * 0.23f, center = Offset(s * 0.48f, s * 0.47f), style = Stroke(width = s * 0.08f))
                drawLine(
                    w, Offset(s * 0.58f, s * 0.58f), Offset(s * 0.78f, s * 0.78f),
                    strokeWidth = s * 0.08f, cap = StrokeCap.Round
                )
            }
            Provider.OTHER -> {
                for (i in -1..1) {
                    drawCircle(w, radius = s * 0.06f, center = Offset(c.x + i * s * 0.2f, c.y))
                }
            }
            else -> Unit
        }
    }
}
