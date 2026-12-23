// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Language
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import uk.jj.spyfind.BuildConfig
import uk.jj.spyfind.core.Sensitivity
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.Prefs
import uk.jj.spyfind.data.ThemeMode
import uk.jj.spyfind.ui.Fmt
import uk.jj.spyfind.ui.components.IconTile
import uk.jj.spyfind.ui.components.LensMark
import uk.jj.spyfind.ui.components.SectionLabel
import uk.jj.spyfind.ui.components.Segmented
import uk.jj.spyfind.ui.components.SettingRow
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.components.TopBar
import uk.jj.spyfind.ui.kindFromName
import uk.jj.spyfind.ui.kindIcon
import uk.jj.spyfind.ui.theme.SF

const val SITE_URL = uk.jj.spyfind.TorusLinks.PAGE
const val MORE_APPS_URL = uk.jj.spyfind.TorusLinks.HOME

@Composable
fun SettingsScreen(onBack: (() -> Unit)?, nav: (String) -> Unit, replayIntro: () -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val prefs = Prefs.get(ctx)
    val s by prefs.state.collectAsState()
    val trusted by Db.get(ctx).trusted.collectAsState()
    var confirmLoc by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun open(url: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    Column(Modifier.fillMaxSize()) {
        TopBar("Settings", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            SectionLabel("Appearance")
            Segmented(ThemeMode.entries.map { it.label }, s.theme.ordinal) { i -> prefs.update { it.copy(theme = ThemeMode.entries[i]) } }

            SectionLabel("Finder feedback")
            SfCard(Modifier.fillMaxWidth(), padding = 8.dp) {
                SettingRow("Geiger clicks", "Clicks speed up as you get closer", Icons.AutoMirrored.Rounded.VolumeUp, s.sound) { prefs.update { it.copy(sound = !it.sound) } }
                SettingRow("Vibration", "A tick with every click", Icons.Rounded.Vibration, s.haptics) { prefs.update { it.copy(haptics = !it.haptics) } }
            }

            SectionLabel("Tracker Watch sensitivity")
            Segmented(Sensitivity.entries.map { it.label }, s.sensitivity.ordinal) { i -> prefs.update { it.copy(sensitivity = Sensitivity.entries[i]) } }
            Text(s.sensitivity.blurb, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp, start = 4.dp))

            SectionLabel("Privacy")
            SfCard(Modifier.fillMaxWidth(), padding = 8.dp) {
                SettingRow("Trusted devices", if (trusted.isEmpty()) "None yet" else "${trusted.size} device${if (trusted.size == 1) "" else "s"} you've marked as yours",
                    Icons.Rounded.VerifiedUser) { nav("trusted") }
                SettingRow("Delete location history now", "Tracker Watch keeps it 24 hours at most", Icons.Rounded.LocationOff) { confirmLoc = true }
            }

            SectionLabel("Security")
            val act = ctx as? androidx.fragment.app.FragmentActivity
            SfCard(Modifier.fillMaxWidth(), padding = 8.dp) {
                SettingRow("App lock", if (s.lockOn) "SpyFind asks for your PIN when it opens" else "Keep SpyFind private with a PIN", androidx.compose.material.icons.Icons.Rounded.Lock, s.lockOn) {
                    if (s.lockOn) uk.jj.spyfind.data.LockManager.disable(ctx) else nav("setpin")
                }
                if (s.lockOn) {
                    if (act != null && biometricAvailable(act)) SettingRow("Unlock with fingerprint", "Or face, if your phone supports it", androidx.compose.material.icons.Icons.Rounded.Fingerprint, s.lockBiometric) {
                        prefs.update { it.copy(lockBiometric = !it.lockBiometric) }
                    }
                    SettingRow("Change PIN", null, androidx.compose.material.icons.Icons.Rounded.Pin) { nav("setpin") }
                }
                SettingRow("Camera & mic alert", if (s.guardOn) "On – you'll be told when they switch on" else "Off", androidx.compose.material.icons.Icons.Rounded.Mic) { nav("guard") }
                SettingRow("Stalkerware list", "Check for a newer list of known spyware", androidx.compose.material.icons.Icons.Rounded.BugReport) { nav("spyware") }
            }

            SectionLabel("Help and app")
            SfCard(Modifier.fillMaxWidth(), padding = 8.dp) {
                SettingRow("Help and tutorials", "How each tool works", Icons.AutoMirrored.Rounded.HelpOutline) { nav("help") }
                SettingRow("Replay the intro", null, Icons.Rounded.Replay) { replayIntro() }
                // The update check runs only when tapped, so SpyFind still sends nothing unless you ask.
                val newer = update?.takeIf { isNewerVersion(it, BuildConfig.VERSION_NAME) }
                SettingRow(
                    if (newer != null) "Update available" else "Check for updates",
                    when {
                        checking -> "Checking torusapps.com..."
                        newer != null -> "SpyFind $newer is ready. Tap to open its page and download it."
                        update != null -> "You have the latest version (${BuildConfig.VERSION_NAME})"
                        else -> "Looks at torusapps.com only when you tap here"
                    },
                    Icons.Rounded.SystemUpdate,
                ) {
                    if (newer != null) open(SITE_URL)
                    else if (!checking) {
                        checking = true
                        scope.launch {
                            val v = uk.jj.spyfind.TorusLinks.latestVersion()
                            checking = false
                            if (v == null) Toast.makeText(ctx, "Couldn't reach torusapps.com. Try again later.", Toast.LENGTH_SHORT).show()
                            update = v
                        }
                    }
                }
                SettingRow("Website", SITE_URL.removePrefix("https://"), Icons.Rounded.Language) { open(SITE_URL) }
                SettingRow("More apps", "All Jonathan Jackson's apps on torusapps.com", Icons.Rounded.Apps) { open(MORE_APPS_URL) }
                SettingRow("Privacy policy", uk.jj.spyfind.TorusLinks.PRIVACY.removePrefix("https://"), Icons.Rounded.PrivacyTip) { open(uk.jj.spyfind.TorusLinks.PRIVACY) }
                SettingRow("Email", uk.jj.spyfind.TorusLinks.EMAIL, Icons.Rounded.Email) { open("mailto:" + uk.jj.spyfind.TorusLinks.EMAIL) }
                SettingRow("Open source (GPL-3.0)", "View source and licence", Icons.Rounded.Code) { open(uk.jj.spyfind.TorusLinks.SOURCE) }
            }

            Spacer(Modifier.height(26.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                LensMark(Modifier.size(54.dp))
                Spacer(Modifier.height(8.dp))
                Text("SpyFind ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall)
                Text(uk.jj.spyfind.TorusLinks.DEVELOPER, style = MaterialTheme.typography.bodySmall)
                Text(uk.jj.spyfind.TorusLinks.CREDIT, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                Text("No ads. No account. No tracking.\nOnly talks to devices on your own network, plus torusapps.com when you ask it to check for updates or a newer stalkerware list – nothing about you is sent.\n\nStalkerware indicators: Echap stalkerware-indicators, CC BY 4.0.\nFonts: Space Grotesk and Inter, SIL Open Font Licence.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(30.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }
    if (confirmLoc) AlertDialog(
        onDismissRequest = { confirmLoc = false },
        title = { Text("Delete location history?") },
        text = { Text("Tracker Watch will forget where it heard trackers. Any tracker following you will need to be seen at new places before it can warn you again.") },
        confirmButton = { TextButton(onClick = {
            Db.get(ctx).clearSightings(); confirmLoc = false
            Toast.makeText(ctx, "Location history deleted.", Toast.LENGTH_SHORT).show()
        }) { Text("Delete", color = p.danger) } },
        dismissButton = { TextButton(onClick = { confirmLoc = false }) { Text("Cancel") } },
        containerColor = p.surface
    )
}

@Composable
fun TrustedScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val db = Db.get(ctx)
    val trusted by db.trusted.collectAsState()
    Column(Modifier.fillMaxSize()) {
        TopBar("Trusted devices", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text("Devices you've marked as yours are never flagged and Tracker Watch ignores them. Trackers change their Bluetooth address about once a day, so you may need to trust your own tracker again.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(4.dp, 4.dp, 4.dp, 14.dp))
            if (trusted.isEmpty()) {
                SfCard(Modifier.fillMaxWidth()) {
                    Text("Nothing trusted yet. Open any device from a scan and tap \"It's mine – trust it\".", style = MaterialTheme.typography.bodyMedium, color = p.muted)
                }
            }
            trusted.values.forEach { t ->
                SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(kindIcon(kindFromName(t.kind)), p.ok, 42.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.label, style = MaterialTheme.typography.titleSmall)
                            val legacy = t.address.startsWith("net:")
                            val where = when {
                                t.address.startsWith("net2|") -> t.address.split('|').let { parts -> "Wi-Fi ${parts.getOrNull(1)?.substringBefore('@') ?: ""} · ${parts.getOrNull(2) ?: ""}" }
                                legacy -> "Wi-Fi address ${t.address.removePrefix("net:")}"
                                t.address.startsWith("app:") -> t.address.removePrefix("app:")
                                else -> t.address
                            }
                            Text("$where · added ${Fmt.dayLabel(t.added)}", style = MaterialTheme.typography.bodySmall)
                            if (legacy) Text("Older trust tied only to an address, so it no longer hides anything. Remove it and trust the device again from a Wi-Fi scan.",
                                style = MaterialTheme.typography.bodySmall, color = p.warn)
                        }
                        IconButton(onClick = { db.untrust(t.address) }) { Icon(Icons.Rounded.DeleteOutline, "Remove", tint = p.muted) }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

// ---------------- Help ----------------

data class HelpTopic(val id: String, val title: String, val intro: String, val steps: List<Pair<String, String>>)

val helpTopics = listOf(
    HelpTopic("bluetooth", "How to use Bluetooth scan", "Bluetooth scan listens for every device around you and explains what each one is.", listOf(
        "Start the scan" to "Tap Full Sweep on the home screen, or open Scan and tap Start scan. Stay still for the 16 seconds it listens.",
        "Read the summary" to "Anything that needs a look – cameras, trackers away from their owner, unidentified chips – goes to the top with the reason it was flagged.",
        "Check the reason" to "Tap a device to see why it was flagged, how close it is and how sure SpyFind is. Nothing is flagged without a reason.",
        "Find it" to "Tap Find it to open the hot/cold finder and walk towards the strongest signal.",
        "Trust your own kit" to "If it's yours, tap It's mine – trust it. It won't be flagged again."
    )),
    HelpTopic("watch", "How Tracker Watch works", "Tracker Watch answers one question: is a tracker travelling with me?", listOf(
        "Turn it on" to "Open Watch and tap Turn on. A small notification shows it's running.",
        "It listens every 5 minutes" to "For 12 seconds it listens for AirTags, Galaxy SmartTags, Tile, Chipolo and Google Find Hub tags, and notes where you are.",
        "It looks for a pattern" to "A tracker that turns up at several different places as you move (3 places over 30 minutes on Balanced) is treated as following you.",
        "You get an alert" to "The alert shows where it was with you, how long for, and lets you play its sound or find it with the hot/cold finder.",
        "Your location stays private" to "Locations are only used on this phone and deleted after 24 hours. Nothing is sent anywhere."
    )),
    HelpTopic("finder", "Using the hot/cold finder", "The finder turns Bluetooth signal strength into a live gauge, clicks and vibration.", listOf(
        "Walk slowly" to "Signal readings jump around, so move slowly and give the gauge a second to settle.",
        "Turn on the spot" to "Your body blocks Bluetooth. Turn slowly in a full circle – the strongest reading is the way you're facing.",
        "Follow the clicks" to "The clicks and ticks speed up as you get closer. Very hot means it's within arm's reach.",
        "Search the hot spot" to "Look inside and behind objects near the strongest point – bags, pockets, cushions, vents and car seats."
    )),
    HelpTopic("hiding", "Where hidden cameras are found", "Cameras need a view of the room and usually power, so they hide in the same places.", listOf(
        "Smoke alarms and clocks" to "Ceiling smoke alarms and bedside clocks have a clear view of the bed and often a power supply.",
        "USB chargers and plugs" to "Plug-in chargers, adaptors and extension leads have constant power – a classic hiding place.",
        "Mirrors, frames and shelves" to "Look at anything facing the bed, shower or toilet: picture frames, ornaments, shelves and air vents.",
        "Use more than one check" to "Bluetooth and Wi-Fi only hear cameras that transmit. The lens and infrared finders catch cameras that record silently to a memory card."
    )),
    HelpTopic("wifi", "How to use Wi-Fi camera scan", "Most hidden cameras stream over Wi-Fi. This scan checks every device on the network you're connected to.", listOf(
        "Join the Wi-Fi" to "Connect to the Wi-Fi of the place you're checking – the hotel, Airbnb or office network.",
        "Scan the network" to "Tap Scan this network. SpyFind asks every device to identify itself (Bonjour, UPnP and the ONVIF camera standard), then checks each one for video-stream and camera ports.",
        "Read the results" to "Cameras and anything that streams video go to the top, with the evidence: the ports it has open, what it called itself and who made it.",
        "Camera hotspots" to "SpyFind also looks for Wi-Fi hotspots that cameras broadcast while being set up. A strong signal means the camera is close.",
        "Know the limits" to "A camera on a separate hidden network, or one that only records to a memory card, won't show. Use the lens, infrared and magnetic tools as well."
    )),
    HelpTopic("lens", "How to use the lens finder", "A camera lens reflects light straight back at its source, so a torch makes it sparkle.", listOf(
        "Dim the room" to "Turn the lights down or draw the curtains – the darker the room, the brighter a lens glint looks.",
        "Use the strobe" to "With the strobe on, the torch flashes. A lens glint flashes with it, while lamps and LEDs don't – so only real glints get the red ring.",
        "Sweep slowly" to "Hold the phone at eye level and move slowly across the room. Check smoke alarms, clocks, chargers, vents, frames and anything facing the bed or shower.",
        "Check by eye" to "When a spot is marked, walk up to it and look closely. A pin-sized dark hole with a shiny centre is a lens.",
        "Save the evidence" to "Tap the shutter to save a photo with the marked spots to Pictures/SpyFind."
    )),
    HelpTopic("infrared", "How to use the infrared finder", "Night-vision cameras light the room with infrared you can't see – but many phone cameras can.", listOf(
        "Switch the lights off" to "Infrared glows are easiest to spot in the dark.",
        "Use the front camera" to "Front cameras usually don't filter infrared, so SpyFind starts with it. Test it: point a TV remote at it and press a button – you should see a flash.",
        "Look for glowing dots" to "Infrared LEDs show as small purple or white dots. SpyFind rings any small bright spot it finds.",
        "Try the colour filters" to "The red, green, blue and grey tints can make a faint glow stand out against the room."
    )),
    HelpTopic("magnetic", "How to use the magnetic scanner", "Electronics contain magnets and coils that disturb the magnetic field around them.", listOf(
        "Zero it" to "Tap Start away from anything electrical. SpyFind takes a baseline of the room's normal field.",
        "Sweep close" to "Move the top of the phone slowly over suspect objects, a few centimetres away.",
        "Watch for jumps" to "The gauge, clicks and vibration rise as the field gets stronger. Raised means electronics nearby, strong means very close.",
        "Judge the object" to "Speakers and chargers are expected to read high. A jump at a clock, smoke alarm, toy or ornament is the thing to check."
    )),
    HelpTopic("spyware", "How to use the spyware app scan", "Spyware has to be installed on your phone, and it needs powerful permissions to work. The scan looks for both.", listOf(
        "Run the scan" to "Tap Scan my apps. Every app is checked against a public list of known stalkerware, by name and by its signing certificate.",
        "Read the reasons" to "Apps are also scored on the powers spyware needs: Accessibility access, device administrator, reading notifications, a hidden icon, installed outside an app store, background location, texts and call history.",
        "Think before removing" to "Removing spyware can alert whoever installed it. If that could put you at risk, plan first with the National Domestic Abuse Helpline (0808 2000 247).",
        "Remove it" to "Open its settings and tap Uninstall. If it's a device administrator, remove its admin rights first.",
        "Keep the list current" to "Tap Check for a newer list to download the latest stalkerware list from torusapps.com."
    )),
    HelpTopic("rooms", "How to use Room Sweep", "Room Sweep turns a search into a checklist, so nothing gets missed.", listOf(
        "Pick the space" to "Bedroom, bathroom, hotel room, Airbnb, living room, changing room, office or car.",
        "Run the tools" to "Start with Full Sweep, then dim the lights and use the lens and infrared finders.",
        "Tick each place" to "Mark each hiding place Clear or Suspicious. Add a note and a photo to anything suspicious.",
        "Share the report" to "Tap Finish to make a PDF with the checklist, photos and scan results – ready for a host, landlord or the police."
    )),
    HelpTopic("guard", "Camera & mic alert", "Know when anything switches on your camera or microphone.", listOf(
        "Turn it on" to "Open Camera & mic alert and tap Turn on. A small notification shows it's running.",
        "Get told straight away" to "Whenever any app starts using the camera or microphone you get an alert, and it's logged with the time and how long it lasted.",
        "Spot the odd one" to "If the camera or mic switches on while your phone is sitting untouched, run a spyware app scan."
    )),
    HelpTopic("trusted", "Trusted devices", "Mark your own devices as trusted so they stop being flagged.", listOf(
        "Trust a device" to "Open any device from a scan and tap It's mine – trust it.",
        "Trackers rotate" to "Trackers change their Bluetooth address about once a day, so you may need to trust your own tracker again.",
        "Remove trust" to "Settings > Trusted devices lists everything you've trusted. Tap the bin to remove one."
    ))
)

@Composable
fun HelpScreen(onBack: () -> Unit, nav: (String) -> Unit) {
    val p = SF.c
    Column(Modifier.fillMaxSize()) {
        TopBar("Help and tutorials", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            SectionLabel("Instructions")
            helpTopics.forEach { t ->
                SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = { nav("help/${t.id}") }, padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Rounded.HelpOutline, null, tint = p.accent)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(t.title, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            SectionLabel("Useful tips")
            listOf("bedroom" to "Bedroom", "living" to "Living room", "common" to "Common hiding places", "diy" to "No-tech checks").chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    pair.forEachIndexed { i, (id, t) ->
                        if (i > 0) Spacer(Modifier.width(10.dp))
                        SfCard(Modifier.weight(1f), onClick = { nav("guide/$id") }, padding = 16.dp) { Text(t, style = MaterialTheme.typography.titleSmall) }
                    }
                }
            }
            SectionLabel("Your safety")
            listOf("found" to "If you find something", "law" to "Your rights (UK law)", "help" to "Get help – free UK helplines").forEach { (id, t) ->
                SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = { nav("guide/$id") }, padding = 16.dp) { Text(t, style = MaterialTheme.typography.titleSmall) }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
fun HelpTopicScreen(id: String, onBack: () -> Unit) {
    val p = SF.c
    val t = helpTopics.firstOrNull { it.id == id } ?: helpTopics.first()
    Column(Modifier.fillMaxSize()) {
        TopBar(t.title, onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text(t.intro, style = MaterialTheme.typography.bodyLarge, color = p.muted, modifier = Modifier.padding(4.dp, 4.dp, 4.dp, 16.dp))
            t.steps.forEachIndexed { i, (h, b) ->
                SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", style = MaterialTheme.typography.titleLarge, color = p.accent)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(h, style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(4.dp))
                            Text(b, style = MaterialTheme.typography.bodyMedium, color = p.muted)
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** True when [latest] is a higher version than [current] (1.0.10 > 1.0.9). */
internal fun isNewerVersion(latest: String, current: String): Boolean {
    val a = latest.split('.').map { it.toIntOrNull() ?: 0 }
    val b = current.split('.').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}
