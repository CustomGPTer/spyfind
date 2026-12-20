// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ble

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.pow
import kotlin.random.Random

/**
 * Geiger-counter style feedback: clicks and haptic ticks that speed up as the
 * signal gets stronger. Closeness is 0 (far) .. 1 (touching).
 */
class Geiger(ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    @Volatile var closeness: Float = 0f
    @Volatile var sound = true
    @Volatile var haptics = true

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31)
        (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    else @Suppress("DEPRECATION") ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    private val track: AudioTrack? = runCatching {
        val rate = 44_100
        val n = rate * 6 / 1000
        val pcm = ShortArray(n) { i ->
            val env = exp(-i / (n / 5.0))
            ((Random.nextDouble(-1.0, 1.0) * 0.55 + kotlin.math.sin(i * 0.9) * 0.45) * env * 14_000).toInt().toShort()
        }
        AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(n * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build().also { it.write(pcm, 0, n) }
    }.getOrNull()

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                val c = closeness.coerceIn(0f, 1f)
                val interval = (1100 - 1040 * c.toDouble().pow(1.4)).toLong().coerceAtLeast(55)
                tick(c)
                // natural Geiger jitter
                delay((interval * Random.nextDouble(0.75, 1.25)).toLong())
            }
        }
    }

    private fun tick(c: Float) {
        if (sound) track?.let { t -> runCatching { t.stop(); t.reloadStaticData(); t.play() } }
        if (haptics) vibrator?.let { v ->
            runCatching {
                if (c > 0.75f) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
                else v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            }
        }
    }

    fun stop() { job?.cancel(); job = null }

    fun release() { stop(); runCatching { track?.release() } }
}
