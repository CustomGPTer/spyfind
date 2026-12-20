// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.spyfind.ui.components.drawLens
import uk.jj.spyfind.ui.theme.Display
import uk.jj.spyfind.ui.theme.SF
import kotlin.math.min

private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * Opening screen (~2.3 s): sonar rings ripple out, a radar sweep circles once and
 * draws in the lens mark, the record dot lights, the wordmark rises letter by
 * letter, then everything lifts away.
 */
private const val TOTAL_MS = 2430f

/** 0..1 progress of a segment of the timeline, eased. */
private fun seg(t: Float, from: Float, to: Float, easing: Easing = FastOutSlowInEasing): Float =
    easing.transform(((t - from) / (to - from)).coerceIn(0f, 1f))

@Composable
fun OpeningScreen(onDone: () -> Unit) {
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        time.animateTo(TOTAL_MS, tween(TOTAL_MS.toInt(), easing = LinearEasing))
        onDone()
    }
    OpeningFrame(time.value)
}

/**
 * Opening screen (~2.4 s): sonar rings ripple out, a radar sweep circles once and
 * draws in the lens mark, the record dot lights, the wordmark rises letter by
 * letter, then everything lifts away. [t] is milliseconds into the sequence.
 */
@Composable
fun OpeningFrame(t: Float) {
    val p = SF.c
    val glow = seg(t, 0f, 900f)
    val sonar = seg(t, 0f, 1500f, LinearEasing)
    val sweepAlpha = if (t < 1350f) seg(t, 0f, 200f) else 1f - seg(t, 1350f, 1600f)
    val sweep = -90f + 360f * seg(t, 200f, 1350f)
    val reveal = seg(t, 120f, 1270f, Emphasized)
    val dot = if (t < 1310f) seg(t, 1050f, 1310f) else 1f - 0.55f * seg(t, 1310f, 1730f)
    val word = seg(t, 700f, 1420f, Emphasized)
    val tag = seg(t, 1250f, 1750f)
    val exit = seg(t, 2050f, TOTAL_MS)

    Box(
        Modifier.fillMaxSize().background(p.bg).graphicsLayer { alpha = 1f - exit },
        contentAlignment = Alignment.Center
    ) {
        // Background glow + sonar
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height * 0.43f)
            drawCircle(
                Brush.radialGradient(listOf(p.accent.copy(alpha = 0.22f * glow), p.accent2.copy(alpha = 0.06f * glow), Color.Transparent), c, size.width * 0.9f),
                size.width * 0.9f, c
            )
            for (i in 0 until 3) {
                val f = ((sonar * 1.4f) - i * 0.2f).coerceIn(0f, 1f)
                if (f > 0f && f < 1f) drawCircle(p.accent.copy(alpha = 0.35f * (1f - f)), size.width * (0.18f + 0.7f * f), c, style = Stroke(2.5f))
            }
        }
        Column(
            Modifier.graphicsLayer {
                val s = 1f + 0.06f * exit
                scaleX = s; scaleY = s; translationY = -40f * exit
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(176.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val r = min(size.width, size.height) / 2f
                    rotate(sweep, center) {
                        drawCircle(
                            Brush.sweepGradient(0f to Color.Transparent, 0.72f to Color.Transparent, 0.995f to p.accent.copy(alpha = 0.5f * sweepAlpha), 1f to Color.Transparent, center = center),
                            r, center
                        )
                        drawLine(p.accent.copy(alpha = sweepAlpha), center, Offset(center.x + r, center.y), 3f, StrokeCap.Round)
                    }
                    drawLens(p, reveal, dot, 1f - reveal)
                }
            }
            Spacer(Modifier.height(30.dp))
            Wordmark(word)
            Spacer(Modifier.height(12.dp))
            Text(
                "Find what's watching you.",
                style = MaterialTheme.typography.bodyLarge, color = p.muted,
                modifier = Modifier.alpha(tag).graphicsLayer { translationY = 10f * (1f - tag) }
            )
        }
        Row(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 36.dp).alpha(tag * 0.9f),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("PRIVATE", "OFFLINE", "NO ADS").forEachIndexed { i, s ->
                if (i > 0) Box(Modifier.size(4.dp).background(p.accent.copy(alpha = 0.6f), MaterialTheme.shapes.extraSmall))
                Text(s, style = MaterialTheme.typography.labelSmall, color = p.faint)
            }
        }
    }
}

@Composable
private fun Wordmark(progress: Float) {
    val p = SF.c
    val letters = "SpyFind"
    Row {
        letters.forEachIndexed { i, ch ->
            val local = ((progress * (letters.length + 4)) - i).div(4f).coerceIn(0f, 1f)
            val color = if (i < 3) p.text else lerp(p.accent, p.accent2, (i - 3) / 3f)
            Text(
                ch.toString(),
                fontFamily = Display, fontSize = 46.sp, color = color,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                letterSpacing = (-1).sp,
                modifier = Modifier.graphicsLayer {
                    alpha = local
                    translationY = (1f - local) * 34f
                    val s = 0.85f + 0.15f * local
                    scaleX = s; scaleY = s
                }
            )
        }
    }
}
