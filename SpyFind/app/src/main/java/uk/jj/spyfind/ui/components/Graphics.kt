// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import uk.jj.spyfind.ui.theme.Palette
import uk.jj.spyfind.ui.theme.SF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * The SpyFind mark: a camera lens inside scanning brackets with a red record dot.
 * [reveal] 0..1 draws it in (brackets, rings, iris, dot); [dotPulse] 0..1 glows the dot.
 */
@Composable
fun LensMark(modifier: Modifier, reveal: Float = 1f, dotPulse: Float = 0f, bracketSpread: Float = 0f) {
    val p = SF.c
    Canvas(modifier) { drawLens(p, reveal, dotPulse, bracketSpread) }
}

fun DrawScope.drawLens(p: Palette, reveal: Float, dotPulse: Float, bracketSpread: Float) {
    val s = min(size.width, size.height)
    val c = center
    fun seg(a: Float, b: Float) = ((reveal - a) / (b - a)).coerceIn(0f, 1f)

    // Brackets
    val br = seg(0f, 0.35f)
    if (br > 0f) {
        val half = s * (0.46f + bracketSpread * 0.04f)
        val len = s * 0.17f * br
        val w = s * 0.035f
        val col = p.accent.copy(alpha = br)
        for ((dx, dy) in listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f)) {
            val corner = Offset(c.x + dx * half, c.y + dy * half)
            drawLine(col, corner, Offset(corner.x - dx * len, corner.y), w, StrokeCap.Round)
            drawLine(col, corner, Offset(corner.x, corner.y - dy * len), w, StrokeCap.Round)
        }
    }
    // Outer ring
    val ring = seg(0.15f, 0.55f)
    if (ring > 0f) {
        drawArc(
            Brush.sweepGradient(listOf(p.accent, p.accent2, p.accent), c),
            -90f, 360f * ring, false, topLeft = Offset(c.x - s * 0.3f, c.y - s * 0.3f), size = Size(s * 0.6f, s * 0.6f),
            style = Stroke(s * 0.045f, cap = StrokeCap.Round)
        )
    }
    // Iris
    val iris = seg(0.4f, 0.75f)
    if (iris > 0f) {
        val r = s * 0.22f * (0.6f + 0.4f * iris)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF1B3A63), Color(0xFF0A1830), Color(0xFF04101F)), c, r), r, c, alpha = iris)
        drawCircle(p.accent.copy(alpha = 0.55f * iris), r, c, style = Stroke(s * 0.012f))
        drawCircle(Color(0xFF020812).copy(alpha = iris), r * 0.52f, c)
        // glints
        drawCircle(Color.White.copy(alpha = 0.85f * iris), r * 0.16f, Offset(c.x - r * 0.42f, c.y - r * 0.42f))
        drawCircle(Color.White.copy(alpha = 0.6f * iris), r * 0.07f, Offset(c.x + r * 0.3f, c.y + r * 0.34f))
    }
    // Record dot
    val dot = seg(0.7f, 1f)
    if (dot > 0f) {
        val r = s * 0.052f * dot
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFF4D67).copy(alpha = 0.55f * dotPulse), Color.Transparent), c, r * 4f), r * 4f, c)
        drawCircle(Color(0xFFFF3B55), r, c)
    }
}

/** Animated radar scope. Blips light up as the sweep passes them. */
data class Blip(val angleDeg: Float, val radius: Float, val color: Color, val size: Float = 1f)

@Composable
fun RadarScope(modifier: Modifier, blips: List<Blip>, active: Boolean, periodMs: Int = 2600) {
    val p = SF.c
    val t = rememberInfiniteTransition(label = "radar")
    val sweep by t.animateFloat(0f, 360f, infiniteRepeatable(tween(periodMs, easing = LinearEasing)), label = "sweep")
    val ripple by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "ripple")
    Canvas(modifier) {
        val r = min(size.width, size.height) / 2f
        val c = center
        drawCircle(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.16f), p.accent.copy(alpha = 0.03f), Color.Transparent), c, r), r, c)
        for (i in 1..4) drawCircle(p.accent.copy(alpha = 0.10f + i * 0.03f), r * i / 4f, c, style = Stroke(1.2f))
        drawLine(p.accent.copy(alpha = 0.10f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1f)
        drawLine(p.accent.copy(alpha = 0.10f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1f)
        for (k in 0 until 72) {
            val a = k * 5f * PI.toFloat() / 180f
            val inner = if (k % 6 == 0) r * 0.93f else r * 0.965f
            drawLine(p.accent.copy(alpha = 0.22f), Offset(c.x + cos(a) * inner, c.y + sin(a) * inner), Offset(c.x + cos(a) * r, c.y + sin(a) * r), 1.2f)
        }
        if (active) {
            // expanding ripple
            drawCircle(p.accent.copy(alpha = 0.25f * (1f - ripple)), r * ripple, c, style = Stroke(2f))
            rotate(sweep, c) {
                drawCircle(
                    Brush.sweepGradient(0f to Color.Transparent, 0.78f to Color.Transparent, 0.995f to p.accent.copy(alpha = 0.42f), 1f to Color.Transparent, center = c),
                    r, c
                )
                drawLine(Brush.linearGradient(listOf(p.accent.copy(alpha = 0.05f), p.accent), c, Offset(c.x + r, c.y)), c, Offset(c.x + r, c.y), 3f, StrokeCap.Round)
            }
        }
        for (b in blips) {
            val a = b.angleDeg * PI.toFloat() / 180f
            val pos = Offset(c.x + cos(a) * r * b.radius, c.y + sin(a) * r * b.radius)
            var since = (sweep - b.angleDeg) % 360f
            if (since < 0) since += 360f
            val glow = if (active) exp(-since / 70f) else 0.6f
            val base = 5.5f * b.size * density / 2.6f
            drawCircle(b.color.copy(alpha = 0.18f + 0.35f * glow), base * (2.6f + 1.6f * glow), pos)
            drawCircle(b.color.copy(alpha = 0.55f + 0.45f * glow), base, pos)
        }
        drawCircle(p.accent, 4.5f * density / 2.6f + 3f, c)
    }
}

/** Concentric rings breathing outward - used for live/armed states. */
@Composable
fun PulseRings(modifier: Modifier, color: Color, rings: Int = 3, periodMs: Int = 2400, maxAlpha: Float = 0.5f) {
    val t = rememberInfiniteTransition(label = "pulse")
    val ph by t.animateFloat(0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing)), label = "ph")
    Canvas(modifier) {
        val r = min(size.width, size.height) / 2f
        for (i in 0 until rings) {
            val f = (ph + i.toFloat() / rings) % 1f
            drawCircle(color.copy(alpha = maxAlpha * (1f - f)), r * (0.35f + 0.65f * f), center, style = Stroke(2.2f))
        }
    }
}

/** 270-degree gauge used by the hot/cold finder. */
@Composable
fun Gauge(modifier: Modifier, value: Float, color: Color) {
    val p = SF.c
    Canvas(modifier) {
        val s = min(size.width, size.height)
        val stroke = s * 0.07f
        val tl = Offset((size.width - s) / 2f + stroke / 2, (size.height - s) / 2f + stroke / 2)
        val sz = Size(s - stroke, s - stroke)
        drawArc(p.surfaceHi, 135f, 270f, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
        drawArc(
            Brush.sweepGradient(0f to p.accent2, 0.5f to p.warn, 0.75f to p.danger, 1f to p.accent2, center = center),
            135f, 270f * value.coerceIn(0.005f, 1f), false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round)
        )
        val a = (135f + 270f * value.coerceIn(0f, 1f)) * PI.toFloat() / 180f
        val rr = (s - stroke) / 2f
        val knob = Offset(center.x + cos(a) * rr, center.y + sin(a) * rr)
        drawCircle(color.copy(alpha = 0.35f), stroke * 0.95f, knob)
        drawCircle(Color.White, stroke * 0.55f, knob)
    }
}

/** Small live line chart of recent signal readings. */
@Composable
fun Sparkline(modifier: Modifier, values: List<Int>, color: Color, min: Float = -100f, max: Float = -30f) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val path = Path()
        val fill = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            val y = size.height * (1f - ((v - min) / (max - min)).coerceIn(0f, 1f))
            if (i == 0) { path.moveTo(x, y); fill.moveTo(x, size.height); fill.lineTo(x, y) } else { path.lineTo(x, y); fill.lineTo(x, y) }
        }
        fill.lineTo(size.width, size.height); fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.3f), Color.Transparent)))
        drawPath(path, color, style = Stroke(2.5f * density / 2.6f + 1.5f, cap = StrokeCap.Round))
    }
}

/** Offline sketch of where a tracker was seen (no map tiles, nothing leaves the phone). */
@Composable
fun PathSketch(modifier: Modifier, points: List<Pair<Double, Double>>) {
    val p = SF.c
    Canvas(modifier) {
        drawRoundRect(p.surfaceHi, cornerRadius = CornerRadius(28f))
        val step = 24.dp2px(density)
        var x = 0f
        while (x < size.width) { drawLine(p.grid, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
        var y = 0f
        while (y < size.height) { drawLine(p.grid, Offset(0f, y), Offset(size.width, y), 1f); y += step }
        if (points.isEmpty()) return@Canvas
        val lats = points.map { it.first }; val lons = points.map { it.second }
        val minLat = lats.min(); val maxLat = lats.max(); val minLon = lons.min(); val maxLon = lons.max()
        val kx = cos(Math.toRadians((minLat + maxLat) / 2)).toFloat()
        val w = ((maxLon - minLon) * kx).toFloat().coerceAtLeast(1e-6f)
        val h = (maxLat - minLat).toFloat().coerceAtLeast(1e-6f)
        val pad = 28f * density / 2.6f + 14f
        val scale = min((size.width - 2 * pad) / w, (size.height - 2 * pad) / h)
        val ox = (size.width - w * scale) / 2f
        val oy = (size.height - h * scale) / 2f
        fun map(pt: Pair<Double, Double>) = Offset(ox + ((pt.second - minLon) * kx).toFloat() * scale, size.height - (oy + (pt.first - minLat).toFloat() * scale))
        val path = Path()
        points.forEachIndexed { i, pt -> val o = map(pt); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
        drawPath(path, Brush.linearGradient(listOf(p.accent, p.danger)), style = Stroke(4f, cap = StrokeCap.Round))
        points.forEachIndexed { i, pt ->
            val o = map(pt)
            val col = if (i == points.lastIndex) p.danger else p.accent
            drawCircle(col.copy(alpha = 0.25f), 12f, o); drawCircle(col, 5f, o)
        }
    }
}

private fun Int.dp2px(density: Float) = this * density
