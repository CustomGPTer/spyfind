// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.core

import kotlin.math.pow

/** Simple 1-D Kalman filter that smooths noisy Bluetooth signal readings. */
class SignalFilter(private val processNoise: Double = 0.6, private val measurementNoise: Double = 6.0) {
    private var estimate = Double.NaN
    private var error = 1.0

    fun update(rssi: Int): Double {
        if (estimate.isNaN()) {
            estimate = rssi.toDouble(); error = measurementNoise; return estimate
        }
        error += processNoise
        val gain = error / (error + measurementNoise)
        estimate += gain * (rssi - estimate)
        error *= (1 - gain)
        return estimate
    }

    fun value(): Double = estimate
}

enum class Proximity(val label: String, val short: String) {
    TOUCHING("Right next to you", "Here"),
    VERY_CLOSE("Within arm's reach", "Very close"),
    CLOSE("In this room", "Close"),
    NEARBY("Nearby", "Nearby"),
    FAR("Some distance away", "Far")
}

object Distance {
    /**
     * Rough distance in metres. txPower in adverts is measured at 0 m; the usual
     * 1 m reference is about 41 dB lower. Indoors the path-loss exponent is ~2.5.
     */
    fun metres(rssi: Double, advTxPower: Int?): Double {
        val ref1m = advTxPower?.let { it - 41 } ?: -59
        return 10.0.pow((ref1m - rssi) / 25.0).coerceIn(0.05, 80.0)
    }

    fun proximity(m: Double): Proximity = when {
        m < 0.4 -> Proximity.TOUCHING
        m < 1.2 -> Proximity.VERY_CLOSE
        m < 4.0 -> Proximity.CLOSE
        m < 10.0 -> Proximity.NEARBY
        else -> Proximity.FAR
    }

    /** 0..1 closeness for gauges and sound rate: -100 dBm = 0, -35 dBm = 1. */
    fun closeness(rssi: Double): Float = ((rssi + 100.0) / 65.0).coerceIn(0.0, 1.0).toFloat()

    /**
     * 0..1 closeness from the same distance estimate the words use (so it takes the
     * device's own transmit power into account): 0.3 m or nearer = 1, 30 m or more = 0.
     * The gauge, "very hot" and "about 3-6 m" can then never disagree.
     */
    fun closenessFor(m: Double): Float = (1.0 - kotlin.math.ln(m.coerceIn(0.3, 30.0) / 0.3) / kotlin.math.ln(100.0)).coerceIn(0.0, 1.0).toFloat()

    fun rangeText(m: Double): String = when {
        m < 1.0 -> "under 1 m"
        m < 3.0 -> "about 1-3 m"
        m < 6.0 -> "about 3-6 m"
        m < 12.0 -> "about 6-12 m"
        else -> "12 m or more"
    }
}
