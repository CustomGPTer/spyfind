// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveModerator
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.launch
import uk.jj.spyfind.ble.ScanPhase
import uk.jj.spyfind.core.AppVerdict
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.TrustedDevice
import uk.jj.spyfind.scan.SpywareScanner
import uk.jj.spyfind.ui.Fmt
import uk.jj.spyfind.ui.components.GhostButton
import uk.jj.spyfind.ui.components.IconTile
import uk.jj.spyfind.ui.components.PrimaryButton
import uk.jj.spyfind.ui.components.RiskBadge
import uk.jj.spyfind.ui.components.SectionLabel
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.components.StatLine
import uk.jj.spyfind.ui.components.TopBar
import uk.jj.spyfind.ui.theme.SF

private fun appKey(pkg: String) = "app:$pkg"
private fun AppVerdict.riskWith(t: Map<String, TrustedDevice>) = SpywareScanner.effectiveRisk(this, t)

@Composable
fun AppIcon(pkg: String, size: Dp) {
    val ctx = LocalContext.current
    val bmp = remember(pkg) { runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull() }
    if (bmp != null) Image(bmp, null, Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)))
    else IconTile(Icons.Rounded.Apps, SF.c.muted, size)
}

@Composable
fun SpywareScreen(autoStart: Boolean, onBack: () -> Unit, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val phase by SpywareScanner.phase.collectAsState()
    val progress by SpywareScanner.progress.collectAsState()
    val current by SpywareScanner.current.collectAsState()
    val results by SpywareScanner.results.collectAsState()
    val trusted by Db.get(ctx).trusted.collectAsState()
    val scanError by SpywareScanner.error.collectAsState()
    var autoDone by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var updating by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (autoStart && !autoDone && phase != ScanPhase.SCANNING) { autoDone = true; SpywareScanner.start(ctx) } }

    val flagged = results.filter { it.riskWith(trusted).rank >= Risk.MEDIUM.rank }
    val low = results.filter { it.riskWith(trusted) == Risk.LOW }
    // Counts only the families SpyFind can actually match (some entries list no identifiers).
    val listVersion = remember(updating) { SpywareScanner.indicators(ctx).let { "${it.matchableCount} families it can match · ${it.version}" } }

    Column(Modifier.fillMaxSize()) {
        TopBar("Spyware app scan", onBack) {
            IconButton(onClick = { nav("help/spyware") }) { Icon(Icons.AutoMirrored.Rounded.HelpOutline, "Help", tint = p.muted) }
        }
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    AppScanRing(Modifier.size(220.dp), if (phase == ScanPhase.SCANNING) progress else if (phase == ScanPhase.DONE) 1f else 0f,
                        phase == ScanPhase.SCANNING, if (flagged.isNotEmpty()) p.danger else if (phase == ScanPhase.DONE) p.ok else p.accent)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.BugReport, null, tint = if (flagged.isNotEmpty()) p.danger else p.accent, modifier = Modifier.size(42.dp))
                        Text(if (phase == ScanPhase.SCANNING) "${(progress * 100).toInt()}%" else if (phase == ScanPhase.DONE) "${SpywareScanner.checked} apps" else "Ready",
                            style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
            item {
                scanError?.let { err ->
                    SfCard(Modifier.fillMaxWidth().padding(bottom = 12.dp), highlight = p.warn) {
                        Text("The scan didn't run", style = MaterialTheme.typography.titleSmall, color = p.warn)
                        Text(err, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(10.dp))
                        GhostButton("Try again", Modifier.fillMaxWidth(), Icons.Rounded.Refresh) { SpywareScanner.start(ctx) }
                    }
                }
                when (phase) {
                    ScanPhase.SCANNING -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Checking your apps...", style = MaterialTheme.typography.titleLarge)
                        Text(current, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                            color = p.accent, trackColor = p.surfaceHi, strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
                    }
                    ScanPhase.DONE -> SfCard(Modifier.fillMaxWidth(), highlight = if (flagged.isNotEmpty()) p.danger else p.ok) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTile(if (flagged.isNotEmpty()) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle, if (flagged.isNotEmpty()) p.danger else p.ok, 52.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Apps checked", style = MaterialTheme.typography.titleLarge)
                                Text(when (flagged.size) { 0 -> "No spyware found"; 1 -> "1 app needs a look"; else -> "${flagged.size} apps need a look" },
                                    style = MaterialTheme.typography.bodyMedium, color = if (flagged.isNotEmpty()) p.danger else p.ok)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(if (flagged.isNotEmpty()) "Read the safety note on each app before removing anything." else
                            "None of your ${SpywareScanner.checked} apps match known stalkerware or hold the mix of hidden powers spyware needs.",
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(14.dp))
                        GhostButton("Scan again", Modifier.fillMaxWidth(), Icons.Rounded.Refresh) { SpywareScanner.start(ctx) }
                    }
                    else -> Column {
                        Text("Checks every app on this phone against a public list of known stalkerware, and for the hidden powers spyware needs – reading your screen, messages and location, or hiding its icon.",
                            style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton("Scan my apps", Modifier.fillMaxWidth(), Icons.Rounded.BugReport) { SpywareScanner.start(ctx) }
                    }
                }
            }
            if (flagged.isNotEmpty()) {
                item { SectionLabel("Needs a look (${flagged.size})") }
                items(flagged, key = { "f" + it.facts.pkg }) { v -> AppRow(v, trusted) { nav("app/${v.facts.pkg}") } }
            }
            if (low.isNotEmpty()) {
                item { SectionLabel("Powerful but probably fine (${low.size})") }
                items(low, key = { "l" + it.facts.pkg }) { v -> AppRow(v, trusted) { nav("app/${v.facts.pkg}") } }
            }
            item {
                SectionLabel("Stalkerware list")
                SfCard(Modifier.fillMaxWidth()) {
                    Text(listVersion, style = MaterialTheme.typography.titleSmall)
                    Text("From the Echap stalkerware-indicators project (CC BY 4.0). Updating downloads the latest list from the SpyFind page on torusapps.com – nothing about your phone is sent.",
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    GhostButton(if (updating) "Checking..." else "Check for a newer list", Modifier.fillMaxWidth(), Icons.Rounded.CloudDownload) {
                        if (updating) return@GhostButton
                        updating = true
                        scope.launch { val msg = SpywareScanner.updateIndicators(ctx); updating = false; Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show() }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppScanRing(modifier: Modifier, progress: Float, active: Boolean, color: androidx.compose.ui.graphics.Color) {
    val p = SF.c
    val t = rememberInfiniteTransition(label = "ring")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "spin")
    Canvas(modifier) {
        val sw = 10.dp.toPx()
        val inset = sw / 2
        val sz = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
        val tl = androidx.compose.ui.geometry.Offset(inset, inset)
        drawArc(p.surfaceHi, 0f, 360f, false, tl, sz, style = Stroke(sw))
        drawArc(color, -90f, 360f * progress, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        if (active) drawArc(color.copy(alpha = 0.35f), spin, 50f, false, androidx.compose.ui.geometry.Offset(inset + sw * 1.6f, inset + sw * 1.6f),
            androidx.compose.ui.geometry.Size(sz.width - sw * 3.2f, sz.height - sw * 3.2f), style = Stroke(sw * 0.5f, cap = StrokeCap.Round))
    }
}

@Composable
private fun AppRow(v: AppVerdict, trusted: Map<String, TrustedDevice>, onClick: () -> Unit) {
    val p = SF.c
    val r = v.riskWith(trusted)
    val isTrusted = appKey(v.facts.pkg) in trusted && v.knownAs == null
    SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = onClick, padding = 14.dp, highlight = if (r.rank >= 2) p.risk(r) else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(v.facts.pkg, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(v.facts.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(v.knownAs?.let { "Known stalkerware: $it" } ?: v.reasons.firstOrNull() ?: v.facts.pkg,
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            RiskBadge(r, isTrusted)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = p.faint)
        }
    }
}

@Composable
fun AppDetailScreen(pkg: String, onBack: () -> Unit, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val results by SpywareScanner.results.collectAsState()
    val trusted by Db.get(ctx).trusted.collectAsState()
    val v = results.firstOrNull { it.facts.pkg == pkg }
    Column(Modifier.fillMaxSize()) {
        TopBar("App details", onBack)
        if (v == null) { Text("Run the scan again to see this app.", modifier = Modifier.padding(24.dp), color = p.muted); return@Column }
        val r = v.riskWith(trusted)
        val isTrusted = appKey(pkg) in trusted && v.knownAs == null
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                AppIcon(pkg, 64.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(v.facts.label, style = MaterialTheme.typography.headlineSmall)
                    Text(pkg, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    RiskBadge(r, isTrusted)
                }
            }
            if (r.rank >= 2) {
                Spacer(Modifier.height(16.dp))
                SfCard(Modifier.fillMaxWidth(), highlight = p.warn) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.SupportAgent, null, tint = p.warn, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Before you remove it", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(4.dp))
                            Text("Removing spyware can alert the person who installed it. If you think someone close to you put it there, make a safety plan first – call the 24-hour National Domestic Abuse Helpline on 0808 2000 247 from a phone they can't see. Take screenshots of this screen as evidence before removing anything.",
                                style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            Text("Get help and advice", style = MaterialTheme.typography.labelLarge, color = p.accent,
                                modifier = Modifier.padding(vertical = 4.dp).clickableNoRipple { nav("guide/help") })
                        }
                    }
                }
            }
            SectionLabel("Why")
            SfCard(Modifier.fillMaxWidth(), highlight = if (r.rank >= 2) p.risk(r) else null) {
                if (v.reasons.isEmpty()) Text("Nothing unusual – an ordinary app.", style = MaterialTheme.typography.bodyMedium)
                v.reasons.forEach { Row(Modifier.padding(vertical = 4.dp)) { Text("•", color = p.risk(r), modifier = Modifier.width(16.dp)); Text(it, style = MaterialTheme.typography.bodyMedium) } }
            }
            SectionLabel("Details")
            SfCard(Modifier.fillMaxWidth()) {
                StatLine("Installed from", when (v.facts.installer) {
                    null -> "Unknown – not an app store"; "com.android.vending" -> "Google Play"; "com.sec.android.app.samsungapps" -> "Galaxy Store"
                    else -> v.facts.installer
                })
                StatLine("Installed", Fmt.whenText(v.facts.installedAt))
                StatLine("Icon in app drawer", if (v.facts.hasLauncher) "Yes" else "No – hidden")
                StatLine("Accessibility access", if (v.facts.accessibility) "On" else "Off")
                StatLine("Device administrator", if (v.facts.deviceAdmin) "Yes" else "No")
                StatLine("Reads notifications", if (v.facts.notificationAccess) "Yes" else "No")
            }
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Open its settings", Modifier.fillMaxWidth(), Icons.Rounded.Settings) {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            if (v.facts.deviceAdmin) {
                Spacer(Modifier.height(10.dp))
                GhostButton("Remove device-admin rights", Modifier.fillMaxWidth(), Icons.Rounded.RemoveModerator, p.warn) {
                    runCatching { ctx.startActivity(Intent().setClassName("com.android.settings", "com.android.settings.DeviceAdminSettings").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { ctx.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (v.knownAs == null) {
                if (isTrusted) GhostButton("Remove from trusted", Modifier.fillMaxWidth(), Icons.Rounded.RemoveModerator, p.muted) { Db.get(ctx).untrust(appKey(pkg)) }
                else GhostButton("I know this app – trust it", Modifier.fillMaxWidth(), Icons.Rounded.VerifiedUser, p.ok) {
                    Db.get(ctx).trust(appKey(pkg), v.facts.label, "APP")
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** Click without the ripple, for inline text links. */
fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = this.then(
    Modifier.clickable(interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(), indication = null, onClick = onClick)
)
