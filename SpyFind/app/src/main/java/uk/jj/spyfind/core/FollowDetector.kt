// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.core

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class Sighting(val ts: Long, val lat: Double?, val lon: Double?, val rssi: Int)

enum class Sensitivity(val label: String, val minPlaces: Int, val minMinutes: Int, val placeRadiusM: Double, val blurb: String) {
    RELAXED("Relaxed", 4, 60, 300.0, "Seen at 4 places over an hour. Fewest false alarms."),
    BALANCED("Balanced", 3, 30, 200.0, "Seen at 3 places over 30 minutes. Recommended."),
    SENSITIVE("Sensitive", 2, 15, 150.0, "Seen at 2 places over 15 minutes. Earliest warning, more false alarms.")
}

data class FollowResult(
    val places: Int,
    val minutes: Int,
    val travelledM: Double,
    val sightings: Int,
    val flagged: Boolean,
    val path: List<Pair<Double, Double>>
)

/**
 * Decides whether a tracker is travelling with the user: it must be seen at enough
 * separate places (each at least placeRadius apart) across a long enough time span.
 */
object FollowDetector {

    fun evaluate(all: List<Sighting>, s: Sensitivity): FollowResult {
        val sorted = all.sortedBy { it.ts }
        val located = sorted.filter { it.lat != null && it.lon != null }
        val places = mutableListOf<Pair<Double, Double>>()
        val path = mutableListOf<Pair<Double, Double>>()
        var travelled = 0.0
        for (p in located) {
            val pt = p.lat!! to p.lon!!
            if (path.isNotEmpty()) travelled += metres(path.last(), pt)
            path += pt
            if (places.none { metres(it, pt) < s.placeRadiusM }) places += pt
        }
        val minutes = if (located.size >= 2) ((located.last().ts - located.first().ts) / 60_000L).toInt() else 0
        val flagged = places.size >= s.minPlaces && minutes >= s.minMinutes
        return FollowResult(places.size, minutes, travelled, sorted.size, flagged, path)
    }

    fun metres(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(b.first - a.first)
        val dLon = Math.toRadians(b.second - a.second)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.first)) * cos(Math.toRadians(b.first)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }
}
