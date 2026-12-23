// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.verticalScroll
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.launch
import uk.jj.spyfind.data.LockManager
import uk.jj.spyfind.data.Prefs
import uk.jj.spyfind.ui.components.LensMark
import uk.jj.spyfind.ui.components.TopBar
import uk.jj.spyfind.ui.theme.SF

fun biometricAvailable(act: FragmentActivity): Boolean =
    BiometricManager.from(act).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
        BiometricManager.BIOMETRIC_SUCCESS

fun askBiometric(act: FragmentActivity, onOk: () -> Unit) {
    val prompt = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
    })
    runCatching {
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock SpyFind").setNegativeButtonText("Use PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK).build())
    }
}

/** Number pad used by the lock screen and PIN setup. */
@Composable
private fun PinPad(entered: Int, shake: Float, title: String, sub: String, error: Boolean, showBio: Boolean, onBio: () -> Unit, onDigit: (Int) -> Unit, onBack: () -> Unit) {
    val p = SF.c
    // Keys shrink on short windows (split screen, landscape) but never below a comfortable 48 dp.
    val screenH = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val key = when { screenH < 520 -> 52.dp; screenH < 640 -> 62.dp; else -> 74.dp }
    val gap = if (screenH < 640) 5.dp else 9.dp
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text(sub, style = MaterialTheme.typography.bodyMedium, color = if (error) p.danger else p.muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(if (screenH < 640) 14.dp else 24.dp))
        Row(Modifier.graphicsLayer { translationX = shake }, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(6) { i ->
                Box(Modifier.size(14.dp).clip(CircleShape).background(if (i < entered) p.accent else p.surfaceHi).border(1.dp, p.outline, CircleShape))
            }
        }
        Spacer(Modifier.height(if (screenH < 640) 16.dp else 34.dp))
        val keys = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, -1, 0, -2)
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(26.dp), modifier = Modifier.padding(vertical = gap)) {
                row.forEach { k ->
                    Box(
                        Modifier.size(key).clip(CircleShape)
                            .background(if (k >= 0) p.surfaceHi else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable(enabled = k >= 0 || k == -2 || (k == -1 && showBio)) {
                                when (k) { -1 -> onBio(); -2 -> onBack(); else -> onDigit(k) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        when (k) {
                            -1 -> if (showBio) Icon(Icons.Rounded.Fingerprint, "Fingerprint", tint = p.accent, modifier = Modifier.size(32.dp))
                            -2 -> Icon(Icons.AutoMirrored.Rounded.Backspace, "Delete", tint = p.muted)
                            else -> Text("$k", style = MaterialTheme.typography.headlineMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    val ctx = LocalContext.current
    val act = ctx as? FragmentActivity
    val s = Prefs.get(ctx).now
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val bio = act != null && s.lockBiometric && biometricAvailable(act)
    fun ok() { LockManager.unlocked = true; onUnlocked() }
    LaunchedEffect(Unit) { if (bio) askBiometric(act!!) { ok() } }
    // Scrolls when the window is too short to show everything at once.
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        LensMark(Modifier.size(70.dp))
        Spacer(Modifier.height(18.dp))
        PinPad(pin.length, shake.value, "SpyFind is locked", if (error) "Wrong PIN – try again" else "Enter your PIN", error, bio, { askBiometric(act!!) { ok() } },
            onDigit = { d ->
                if (pin.length < 6) pin += d
                error = false
                if (pin.length >= 4 && LockManager.check(ctx, pin)) ok()
                else if (pin.length == 6) {
                    error = true; pin = ""
                    scope.launch { for (x in listOf(24f, -24f, 16f, -16f, 0f)) shake.animateTo(x, tween(50)) }
                }
            },
            onBack = { pin = pin.dropLast(1) })
        Spacer(Modifier.height(16.dp))
        Text("Forgotten it? Clear SpyFind's storage in your phone's app settings – this also deletes your history.",
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

@Composable
fun SetPinScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var first by remember { mutableStateOf<String?>(null) }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Set a PIN", onBack)
        Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            PinPad(pin.length, 0f, if (first == null) "Choose a PIN" else "Enter it again",
                if (error) "The PINs didn't match – start again" else "4 to 6 digits. Tap OK below when done.", error, false, {},
                onDigit = { d -> if (pin.length < 6) pin += d; error = false }, onBack = { pin = pin.dropLast(1) })
            Spacer(Modifier.height(16.dp))
            uk.jj.spyfind.ui.components.PrimaryButton("OK", Modifier.fillMaxWidth(), enabled = pin.length >= 4) {
                val f = first
                if (f == null) { first = pin; pin = "" }
                else if (f == pin) { LockManager.setPin(ctx, pin); onBack() }
                else { first = null; pin = ""; error = true }
            }
        }
    }
}
