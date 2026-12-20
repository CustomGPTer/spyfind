// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.data

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

/** PIN lock: only a salted hash of the PIN is stored. */
object LockManager {
    @Volatile var unlocked = false
    @Volatile var backgroundAt = 0L
    const val RELOCK_MS = 30_000L

    private fun hash(pin: String, salt: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + ":" + pin).toByteArray()).joinToString("") { "%02x".format(it) }

    fun setPin(ctx: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        Prefs.get(ctx).update { it.copy(lockOn = true, lockSalt = salt, lockHash = hash(pin, salt)) }
        unlocked = true
    }

    fun check(ctx: Context, pin: String): Boolean {
        val s = Prefs.get(ctx).now
        return s.lockOn && s.lockHash.isNotEmpty() && hash(pin, s.lockSalt) == s.lockHash
    }

    fun disable(ctx: Context) = Prefs.get(ctx).update { it.copy(lockOn = false, lockHash = "", lockSalt = "", lockBiometric = false) }

    fun needsUnlock(ctx: Context): Boolean = Prefs.get(ctx).now.lockOn && !unlocked
}
