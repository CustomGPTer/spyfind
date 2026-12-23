// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.core

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A small bright spot in a camera frame. Coordinates are 0..1 in the frame's own orientation. */
data class Blob(val x: Float, val y: Float, val r: Float, val peak: Int)

data class FrameResult(val blobs: List<Blob>, val sceneMean: Float)

/**
 * Finds tiny, intense points of light: the glint a camera lens throws back when
 * a torch shines on it, or the glow of infrared night-vision LEDs. Big bright
 * areas (lamps, windows, screens) are ignored.
 */
object GlintDetector {

    fun detect(
        y: ByteArray, width: Int, height: Int, rowStride: Int,
        minPeak: Int = 228, minContrast: Int = 70, grid: Int = 160, maxCells: Int = 10
    ): FrameResult {
        val cell = max(1, width / grid)
        val gw = width / cell
        val gh = height / cell
        if (gw < 8 || gh < 8) return FrameResult(emptyList(), 0f)
        val mx = IntArray(gw * gh)
        val avg = FloatArray(gw * gh)
        var total = 0.0
        for (gy in 0 until gh) for (gx in 0 until gw) {
            var m = 0; var sum = 0
            val y0 = gy * cell; val x0 = gx * cell
            for (yy in y0 until y0 + cell) {
                val row = yy * rowStride
                for (xx in x0 until x0 + cell) {
                    val v = y[row + xx].toInt() and 0xFF
                    if (v > m) m = v
                    sum += v
                }
            }
            val i = gy * gw + gx
            mx[i] = m; avg[i] = sum.toFloat() / (cell * cell); total += avg[i]
        }
        // Integral image of the average grid for fast local background.
        val ii = DoubleArray((gw + 1) * (gh + 1))
        for (gy in 0 until gh) {
            var rowSum = 0.0
            for (gx in 0 until gw) {
                rowSum += avg[gy * gw + gx]
                ii[(gy + 1) * (gw + 1) + gx + 1] = ii[gy * (gw + 1) + gx + 1] + rowSum
            }
        }
        fun boxMean(cx: Int, cy: Int, rad: Int): Float {
            val x0 = max(0, cx - rad); val y0 = max(0, cy - rad)
            val x1 = min(gw - 1, cx + rad); val y1 = min(gh - 1, cy + rad)
            val s = ii[(y1 + 1) * (gw + 1) + x1 + 1] - ii[y0 * (gw + 1) + x1 + 1] - ii[(y1 + 1) * (gw + 1) + x0] + ii[y0 * (gw + 1) + x0]
            return (s / ((x1 - x0 + 1) * (y1 - y0 + 1))).toFloat()
        }
        val cand = BooleanArray(gw * gh)
        for (gy in 0 until gh) for (gx in 0 until gw) {
            val i = gy * gw + gx
            if (mx[i] >= minPeak && mx[i] - boxMean(gx, gy, 5) >= minContrast) cand[i] = true
        }
        // Connected components (8-way).
        val seen = BooleanArray(gw * gh)
        val blobs = mutableListOf<Blob>()
        val stack = IntArray(gw * gh)
        for (start in cand.indices) {
            if (!cand[start] || seen[start]) continue
            var sp = 0; stack[sp++] = start; seen[start] = true
            var n = 0; var sx = 0.0; var sy = 0.0; var peak = 0
            var minX = gw; var maxX = 0; var minY = gh; var maxY = 0
            while (sp > 0) {
                val i = stack[--sp]
                val cx = i % gw; val cy = i / gw
                n++; sx += cx; sy += cy; peak = max(peak, mx[i])
                minX = min(minX, cx); maxX = max(maxX, cx); minY = min(minY, cy); maxY = max(maxY, cy)
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = cx + dx; val ny = cy + dy
                    if (nx < 0 || ny < 0 || nx >= gw || ny >= gh) continue
                    val j = ny * gw + nx
                    if (cand[j] && !seen[j]) { seen[j] = true; stack[sp++] = j }
                }
            }
            val spanX = maxX - minX + 1; val spanY = maxY - minY + 1
            if (n > maxCells || spanX > 5 || spanY > 5) continue // too big: a lamp, window or screen
            blobs += Blob(((sx / n + 0.5) / gw).toFloat(), ((sy / n + 0.5) / gh).toFloat(), (max(spanX, spanY).toFloat() / gw), peak)
        }
        return FrameResult(blobs.sortedByDescending { it.peak }.take(12), (total / (gw * gh)).toFloat())
    }
}

/** A spot being followed across frames. */
data class Tracked(val x: Float, val y: Float, val score: Float, val confirmed: Boolean)

/**
 * Lens glints only appear when the torch is on; lights glow either way. With the
 * torch strobing, a spot is only confirmed after it has been seen with the torch on
 * AND been gone with the torch off, over more than one blink. A steady light, which
 * shows in torch-off frames too, never qualifies.
 */
class GlintTracker(private val matchDist: Float = 0.035f) {
    private data class P(var x: Float, var y: Float, var score: Float, var seenThisRound: Boolean, var onHits: Int = 0, var offGaps: Int = 0)
    private val points = mutableListOf<P>()

    @Synchronized
    fun update(blobs: List<Blob>, torchOn: Boolean, strobe: Boolean): List<Tracked> {
        points.forEach { it.seenThisRound = false }
        val onFrame = !strobe || torchOn
        for (b in blobs) {
            // Each tracked spot can match at most one blob per frame, so a cluster can't add up points.
            val p = points.filter { !it.seenThisRound }.minByOrNull { hypot(it.x - b.x, it.y - b.y) }
                ?.takeIf { hypot(it.x - b.x, it.y - b.y) < matchDist }
            if (p != null) {
                p.x = p.x * 0.6f + b.x * 0.4f; p.y = p.y * 0.6f + b.y * 0.4f; p.seenThisRound = true
                if (onFrame) { p.score += 1f; p.onHits++ } else { p.score -= 2.5f; p.offGaps = 0 } // visible with the torch off: a light, not a lens
            } else if (points.any { it.seenThisRound && hypot(it.x - b.x, it.y - b.y) < matchDist }) {
                continue // another blob of the same cluster this frame
            } else if (onFrame) points += P(b.x, b.y, 1f, true, onHits = 1)
        }
        points.filter { !it.seenThisRound }.forEach {
            if (onFrame) it.score -= 0.6f
            else if (it.onHits > 0) it.offGaps++ // correctly dark with the torch off
        }
        points.forEach { it.score = it.score.coerceAtMost(8f) }
        points.removeAll { it.score <= 0f }
        return points.map {
            val confirmed = if (strobe) it.score >= 3f && it.onHits >= 3 && it.offGaps >= 2 else it.score >= 3f
            Tracked(it.x, it.y, it.score, confirmed)
        }
    }

    @Synchronized
    fun clear() = points.clear()
}
