// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import uk.jj.spyfind.core.Sensitivity

enum class ThemeMode(val label: String) { DARK("Dark"), LIGHT("Light"), SYSTEM("Match phone") }

data class Settings(
    val theme: ThemeMode = ThemeMode.DARK,
    val sound: Boolean = true,
    val haptics: Boolean = true,
    val sensitivity: Sensitivity = Sensitivity.BALANCED,
    val introDone: Boolean = false,
    val watchOn: Boolean = false,
    val lastWatchCheck: Long = 0L,
    val lastWatchNear: Int = 0,
    /** Why the last Tracker Watch check couldn't listen ("" when it could). */
    val watchProblem: String = "",
    val lastSweep: Long = 0L,
    val lastSweepFlagged: Int = -1,
    val lockOn: Boolean = false,
    val lockHash: String = "",
    val lockSalt: String = "",
    val lockBiometric: Boolean = false,
    val guardOn: Boolean = false,
    val indicatorsVersion: String = ""
)

class Prefs private constructor(ctx: Context) {
    private val sp = ctx.getSharedPreferences("spyfind", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<Settings> = _state
    val now: Settings get() = _state.value

    private fun read() = Settings(
        theme = runCatching { ThemeMode.valueOf(sp.getString("theme", ThemeMode.DARK.name)!!) }.getOrDefault(ThemeMode.DARK),
        sound = sp.getBoolean("sound", true),
        haptics = sp.getBoolean("haptics", true),
        sensitivity = runCatching { Sensitivity.valueOf(sp.getString("sensitivity", Sensitivity.BALANCED.name)!!) }.getOrDefault(Sensitivity.BALANCED),
        introDone = sp.getBoolean("introDone", false),
        watchOn = sp.getBoolean("watchOn", false),
        lastWatchCheck = sp.getLong("lastWatchCheck", 0L),
        lastWatchNear = sp.getInt("lastWatchNear", 0),
        watchProblem = sp.getString("watchProblem", "") ?: "",
        lastSweep = sp.getLong("lastSweep", 0L),
        lastSweepFlagged = sp.getInt("lastSweepFlagged", -1),
        lockOn = sp.getBoolean("lockOn", false),
        lockHash = sp.getString("lockHash", "") ?: "",
        lockSalt = sp.getString("lockSalt", "") ?: "",
        lockBiometric = sp.getBoolean("lockBiometric", false),
        guardOn = sp.getBoolean("guardOn", false),
        indicatorsVersion = sp.getString("indicatorsVersion", "") ?: ""
    )

    /** Called when Tracker Watch is switched on or off (keeps the widget and tile in step). */
    @Volatile var onWatchChange: (() -> Unit)? = null

    @Synchronized
    fun update(f: (Settings) -> Settings) {
        val old = _state.value
        val s = f(old)
        sp.edit()
            .putString("theme", s.theme.name)
            .putBoolean("sound", s.sound)
            .putBoolean("haptics", s.haptics)
            .putString("sensitivity", s.sensitivity.name)
            .putBoolean("introDone", s.introDone)
            .putBoolean("watchOn", s.watchOn)
            .putLong("lastWatchCheck", s.lastWatchCheck)
            .putInt("lastWatchNear", s.lastWatchNear)
            .putString("watchProblem", s.watchProblem)
            .putLong("lastSweep", s.lastSweep)
            .putInt("lastSweepFlagged", s.lastSweepFlagged)
            .putBoolean("lockOn", s.lockOn)
            .putString("lockHash", s.lockHash)
            .putString("lockSalt", s.lockSalt)
            .putBoolean("lockBiometric", s.lockBiometric)
            .putBoolean("guardOn", s.guardOn)
            .putString("indicatorsVersion", s.indicatorsVersion)
            .apply()
        _state.value = s
        if (old.watchOn != s.watchOn) runCatching { onWatchChange?.invoke() }
    }

    companion object {
        @Volatile private var inst: Prefs? = null
        fun get(ctx: Context): Prefs = inst ?: synchronized(this) { inst ?: Prefs(ctx.applicationContext).also { inst = it } }
    }
}
