// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.Prefs
import uk.jj.spyfind.ui.Fmt
import uk.jj.spyfind.ui.components.GhostButton
import uk.jj.spyfind.ui.components.IconTile
import uk.jj.spyfind.ui.components.PrimaryButton
import uk.jj.spyfind.ui.components.SectionLabel
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.components.TopBar
import uk.jj.spyfind.ui.theme.SF
import uk.jj.spyfind.watch.GuardService

data class GuideAction(val label: String, val dial: String? = null, val url: String? = null)
data class GuideSection(val heading: String, val body: String, val actions: List<GuideAction> = emptyList())
data class Guide(val id: String, val title: String, val intro: String, val sections: List<GuideSection>)

val guides = listOf(
    Guide("found", "If you find something", "Stay calm. What you do next decides whether there's evidence to act on.", listOf(
        GuideSection("1. Don't touch it yet", "Photograph it where it is, from a few angles, and note the time. Use the lens finder's shutter button to save a marked photo."),
        GuideSection("2. Get somewhere safe", "If you're in a rental, hotel or changing room, leave the room. Cover the device if you have to stay."),
        GuideSection("3. Report it", "In a hotel, tell the manager. For an Airbnb or Vrbo, report it to the platform – they ban all indoor cameras. Report it to the police on 101, or 999 if you're in danger.",
            listOf(GuideAction("Call 101", dial = "101"), GuideAction("Call 999", dial = "999"))),
        GuideSection("4. Trackers", "If you find a tracker, photograph it, then take its battery out to stop it reporting where you are. Keep it – the police can trace who owns it."),
        GuideSection("5. Spyware on your phone", "Removing spyware can alert whoever installed it. If it might be someone close to you, plan first with a support service, using a phone they can't see. Screenshot SpyFind's findings as evidence.",
            listOf(GuideAction("National Domestic Abuse Helpline", dial = "08082000247")))
    )),
    Guide("law", "Your rights (UK law)", "The main laws that protect you. This is general information, not legal advice.", listOf(
        GuideSection("Voyeurism – Sexual Offences Act 2003, section 67", "It's a crime to install equipment, or record someone, to watch them doing a private act – for example in a bedroom, bathroom or changing room – without their consent."),
        GuideSection("Stalking and harassment – Protection from Harassment Act 1997", "Stalking is a crime. Repeatedly monitoring someone – including tracking where they go, or watching their phone – can be stalking."),
        GuideSection("Spyware – Computer Misuse Act 1990", "Getting into someone's phone or accounts without permission, or installing software to do it, is a crime."),
        GuideSection("Rentals and hotels", "Airbnb and Vrbo ban all indoor cameras in their listings, and outdoor cameras must be declared. Keep your evidence and report it to the platform and the police.")
    )),
    Guide("help", "Get help", "Free, confidential support in the UK. If you are in immediate danger, call 999. If you can't speak, call 999 and press 55 when asked.", listOf(
        GuideSection("National Stalking Helpline", "Run by the Suzy Lamplugh Trust. Advice on stalking, gathering evidence and staying safe. Weekdays, daytime.",
            listOf(GuideAction("Call 0808 802 0300", dial = "08088020300"), GuideAction("Website", url = "https://www.suzylamplugh.org"))),
        GuideSection("National Domestic Abuse Helpline", "Run by Refuge. Free, 24 hours a day, every day. They can help make a safety plan, including for removing spyware.",
            listOf(GuideAction("Call 0808 2000 247", dial = "08082000247"), GuideAction("Website", url = "https://www.nationaldahelpline.org.uk"))),
        GuideSection("Refuge Tech Safety", "Step-by-step guides to securing your phone and accounts. Use a device you know is safe.",
            listOf(GuideAction("Open refugetechsafety.org", url = "https://refugetechsafety.org"))),
        GuideSection("Police", "Report stalking, hidden cameras or spyware.", listOf(GuideAction("Call 101", dial = "101"), GuideAction("Call 999", dial = "999")))
    )),
    Guide("bedroom", "Bedroom tips", "Bedrooms are where hidden cameras are most often found.", listOf(
        GuideSection("Look at what faces the bed", "Clocks, TVs, smoke alarms, pictures and ornaments on shelves opposite the bed."),
        GuideSection("Check anything with power", "USB chargers, plugs, lamps and alarm clocks can run a camera for ever."),
        GuideSection("Use the dark", "Turn the lights off and use the lens and infrared finders – glints and night-vision LEDs stand out.")
    )),
    Guide("living", "Living room tips", "Shared spaces have lots of gadgets, so take your time.", listOf(
        GuideSection("Smart devices", "Smart speakers and TV cameras are normal at home, but in an Airbnb or Vrbo indoor cameras aren't allowed at all."),
        GuideSection("Shelves and plants", "Books, plants and ornaments that look carefully angled at the sofa are worth a close look."),
        GuideSection("Run a Full Sweep", "The Wi-Fi part lists every device on the network, with the evidence for each.")
    )),
    Guide("common", "Common hiding places", "Hidden cameras are built into everyday objects.", listOf(
        GuideSection("Things that plug in", "USB chargers, adaptors, extension leads, lamps and alarm clocks."),
        GuideSection("Things on the ceiling", "Smoke alarms, air vents, light fittings and sprinkler covers."),
        GuideSection("Things that look out of place", "A tissue box, soft toy, pen, power bank or photo frame pointing at the bed or shower."),
        GuideSection("Mirrors", "With the light off, press the phone torch flat against the mirror. If you can see a space behind, it's a two-way mirror.")
    )),
    Guide("diy", "No-tech checks", "Simple tricks that work even without your phone.", listOf(
        GuideSection("The tube trick", "Look through a toilet-roll tube with a torch beside your eye, slowly scanning the room. Lenses glint back sharply."),
        GuideSection("Lights off", "In total darkness, look for tiny red or green lights – many cameras have status LEDs."),
        GuideSection("The fingernail test", "Touch a fingernail to a mirror. A gap between nail and reflection is a normal mirror; no gap means look closer."),
        GuideSection("Unplug the unknown", "If you're staying somewhere, unplugging a device you don't recognise stops it recording.")
    ))
)

@Composable
fun GuideScreen(id: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val g = guides.firstOrNull { it.id == id } ?: guides.first()
    Column(Modifier.fillMaxSize()) {
        TopBar(g.title, onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text(g.intro, style = MaterialTheme.typography.bodyLarge, color = p.muted, modifier = Modifier.padding(4.dp, 4.dp, 4.dp, 16.dp))
            g.sections.forEach { s ->
                SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    Text(s.heading, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(s.body, style = MaterialTheme.typography.bodyMedium, color = p.muted)
                    s.actions.forEach { a ->
                        Spacer(Modifier.height(10.dp))
                        GhostButton(a.label, Modifier.fillMaxWidth(), if (a.dial != null) Icons.Rounded.Call else Icons.Rounded.OpenInBrowser) {
                            runCatching {
                                val i = if (a.dial != null) Intent(Intent.ACTION_DIAL, Uri.parse("tel:${a.dial}")) else Intent(Intent.ACTION_VIEW, Uri.parse(a.url))
                                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
fun GuardScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val s by Prefs.get(ctx).state.collectAsState()
    val db = Db.get(ctx)
    val changes by db.changes.collectAsState()
    val events by produceState(emptyList<Db.GuardEvent>(), changes) {
        val loaded = withContext(Dispatchers.IO) { db.guardEvents() }
        value = loaded
    }
    val tick = rememberResumeTick()
    val canNotify = remember(tick, s.guardOn) { uk.jj.spyfind.ble.Perms.canAlert(ctx, GuardService.CH_ALERT) }
    // Monitoring still starts if notifications are refused, but the screen then says plainly that it only logs.
    val perm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {
        GuardService.start(ctx)
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Camera & mic alert", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            SfCard(Modifier.fillMaxWidth(), highlight = if (s.guardOn) p.ok else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Rounded.ReportProblem, if (s.guardOn) p.ok else p.muted, 52.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(when { !s.guardOn -> "Alerts are off"; canNotify -> "Alerts are on"; else -> "Logging only" },
                            style = MaterialTheme.typography.titleLarge, color = if (s.guardOn && canNotify) p.ok else if (s.guardOn) p.warn else p.text)
                        Text("Get a notification whenever any app switches on the camera or microphone, with a log of when.", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(14.dp))
                if (s.guardOn) GhostButton("Turn off", Modifier.fillMaxWidth(), color = p.muted) { GuardService.stop(ctx) }
                else PrimaryButton("Turn on", Modifier.fillMaxWidth()) {
                    if (uk.jj.spyfind.ble.Perms.hasNotifications(ctx)) GuardService.start(ctx) else perm.launch(uk.jj.spyfind.ble.Perms.notifications)
                }
            }
            if (s.guardOn && !canNotify) {
                Spacer(Modifier.height(10.dp))
                SfCard(Modifier.fillMaxWidth(), highlight = p.warn, onClick = { uk.jj.spyfind.ble.Perms.openNotificationSettings(ctx, GuardService.CH_ALERT) }) {
                    Text("Notifications are blocked", style = MaterialTheme.typography.titleSmall, color = p.warn)
                    Text("SpyFind is still watching the camera and microphone and logs every use below, but it can't tell you when it happens. Tap to turn notifications back on.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Android hides which app is using them, so check what you had open. A camera or mic turning on while your phone sat untouched is the warning sign – run a spyware app scan.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp))
            SectionLabel("Last 30 days")
            if (events.isEmpty()) SfCard(Modifier.fillMaxWidth()) { Text(if (s.guardOn) "Nothing yet." else "Turn alerts on to start the log.", style = MaterialTheme.typography.bodyMedium, color = p.muted) }
            events.forEach { e ->
                SfCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(e.what, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text(Fmt.whenText(e.ts) + when {
                            e.ended > 0 -> " · ${((e.ended - e.ts) / 1000).coerceAtLeast(1)}s"
                            e.ended < 0 || !GuardService.running -> " · end not recorded (alerts were off)"
                            else -> " · on now"
                        },
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (events.isNotEmpty()) GhostButton("Clear the log", Modifier.fillMaxWidth().padding(top = 6.dp), color = p.muted) { db.clearGuardEvents() }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Suppress("unused") private val keepSize = Modifier.size(1.dp)
