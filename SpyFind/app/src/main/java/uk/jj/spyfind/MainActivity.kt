// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.MutableStateFlow
import uk.jj.spyfind.data.Prefs
import uk.jj.spyfind.data.ThemeMode
import uk.jj.spyfind.ui.components.ScreenBackground
import uk.jj.spyfind.ui.screens.AlertScreen
import uk.jj.spyfind.ui.screens.DeviceScreen
import uk.jj.spyfind.ui.screens.FinderScreen
import uk.jj.spyfind.ui.screens.HelpScreen
import uk.jj.spyfind.ui.screens.HelpTopicScreen
import uk.jj.spyfind.ui.screens.HistoryDetailScreen
import uk.jj.spyfind.ui.screens.HistoryScreen
import uk.jj.spyfind.ui.screens.HomeScreen
import uk.jj.spyfind.ui.screens.IntroScreen
import uk.jj.spyfind.ui.screens.OpeningScreen
import uk.jj.spyfind.ui.screens.ScanScreen
import uk.jj.spyfind.ui.screens.SettingsScreen
import uk.jj.spyfind.ui.screens.TrustedScreen
import uk.jj.spyfind.ui.screens.WatchScreen
import uk.jj.spyfind.ui.theme.SF
import uk.jj.spyfind.ui.theme.SpyFindTheme
import uk.jj.spyfind.watch.TrackerWatchService

class MainActivity : FragmentActivity() {

    companion object { const val EXTRA_TURN_ON_WATCH = "turn_on_watch" }

    /** Set when the quick-settings tile asks for Tracker Watch to be switched on. */
    private val turnOnWatch = MutableStateFlow(false)
    private val relock = MutableStateFlow(0)

    /** Route requested by a notification tap ("watch" or "alert/<id>"). */
    private val pendingRoute = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        readRoute(intent)
        setContent {
            val settings by Prefs.get(this).state.collectAsState()
            val dark = when (settings.theme) { ThemeMode.DARK -> true; ThemeMode.LIGHT -> false; ThemeMode.SYSTEM -> isSystemInDarkTheme() }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            SpyFindTheme(settings.theme) {
                AppRoot(skipOpening = savedInstanceState != null, pendingRoute = pendingRoute, turnOnWatch = turnOnWatch, relock = relock)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readRoute(intent)
    }

    override fun onResume() {
        super.onResume()
        TrackerWatchService.ensureRunning(this)
        uk.jj.spyfind.watch.GuardService.ensureRunning(this)
    }

    override fun onStart() {
        super.onStart()
        val lm = uk.jj.spyfind.data.LockManager
        if (Prefs.get(this).now.lockOn) {
            if (lm.unlocked && lm.backgroundAt > 0 && System.currentTimeMillis() - lm.backgroundAt > lm.RELOCK_MS) lm.unlocked = false
            // Also covers a fresh process, where the unlock flag starts false.
            if (!lm.unlocked) relock.value++
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) uk.jj.spyfind.data.LockManager.backgroundAt = System.currentTimeMillis()
    }

    private fun readRoute(i: Intent?) {
        if (i?.getBooleanExtra(EXTRA_TURN_ON_WATCH, false) == true) { turnOnWatch.value = true; i.removeExtra(EXTRA_TURN_ON_WATCH) }
        val r = i?.getStringExtra(TrackerWatchService.EXTRA_ROUTE) ?: return
        val id = i.getLongExtra(TrackerWatchService.EXTRA_ALERT_ID, -1L)
        pendingRoute.value = if (r == "alert" && id >= 0) "alert/$id" else r
        i.removeExtra(TrackerWatchService.EXTRA_ROUTE)
    }
}

private enum class Stage { OPENING, INTRO, LOCK, MAIN }

@Composable
private fun AppRoot(skipOpening: Boolean, pendingRoute: MutableStateFlow<String?>, turnOnWatch: MutableStateFlow<Boolean>, relock: MutableStateFlow<Int>) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = Prefs.get(ctx)
    val lm = uk.jj.spyfind.data.LockManager
    // A restored screen never skips the lock: after Android recreates the process the
    // in-memory unlock is gone, so a saved MAIN comes back as LOCK until the PIN is entered.
    val stageSaver = remember {
        androidx.compose.runtime.saveable.Saver<androidx.compose.runtime.MutableState<Stage>, String>(
            save = { it.value.name },
            restore = { saved ->
                val st = runCatching { Stage.valueOf(saved) }.getOrDefault(Stage.MAIN)
                mutableStateOf(if (st == Stage.MAIN && lm.needsUnlock(ctx)) Stage.LOCK else st)
            }
        )
    }
    var stage by rememberSaveable(saver = stageSaver) { mutableStateOf(if (skipOpening) (if (lm.needsUnlock(ctx)) Stage.LOCK else Stage.MAIN) else Stage.OPENING) }
    // Every return to the foreground re-checks the live lock state as well.
    LaunchedEffect(stage) { if (stage == Stage.MAIN && lm.needsUnlock(ctx)) stage = Stage.LOCK }
    val relockTick by relock.collectAsState()
    LaunchedEffect(relockTick) { if (relockTick > 0 && stage == Stage.MAIN && lm.needsUnlock(ctx)) stage = Stage.LOCK }
    val wantWatch by turnOnWatch.collectAsState()
    LaunchedEffect(wantWatch, stage) {
        if (wantWatch && stage == Stage.MAIN) {
            turnOnWatch.value = false
            if (uk.jj.spyfind.ble.Perms.hasScan(ctx)) TrackerWatchService.start(ctx)
        }
    }
    ScreenBackground {
        AnimatedContent(stage, transitionSpec = { fadeIn(tween(420)) togetherWith fadeOut(tween(300)) }, label = "stage") { s ->
            when (s) {
                Stage.OPENING -> OpeningScreen {
                    stage = when { !prefs.now.introDone -> Stage.INTRO; lm.needsUnlock(ctx) -> Stage.LOCK; else -> Stage.MAIN }
                }
                Stage.INTRO -> IntroScreen { prefs.update { it.copy(introDone = true) }; stage = if (lm.needsUnlock(ctx)) Stage.LOCK else Stage.MAIN }
                Stage.LOCK -> uk.jj.spyfind.ui.screens.LockScreen { stage = Stage.MAIN }
                Stage.MAIN -> MainShell(pendingRoute) { stage = Stage.INTRO }
            }
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Rounded.SpaceDashboard),
    Tab("scan", "Scan", Icons.Rounded.Radar),
    Tab("watch", "Watch", Icons.Rounded.Shield),
    Tab("history", "History", Icons.Rounded.History),
    Tab("settings", "Settings", Icons.Rounded.Settings)
)

@Composable
private fun MainShell(pendingRoute: MutableStateFlow<String?>, replayIntro: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: "home"
    val tabRoute = tabs.firstOrNull { route == it.route || route.startsWith(it.route + "?") }?.route
    val pending by pendingRoute.collectAsState()
    LaunchedEffect(pending) {
        pending?.let { r -> pendingRoute.value = null; if (r == "watch" || r == "home") goTab(nav, r) else runCatching { nav.navigate(r) } }
    }
    val go: (String) -> Unit = { r ->
        val tab = tabs.firstOrNull { r == it.route || r.startsWith(it.route + "?") }
        if (tab != null && r == tab.route) goTab(nav, r) else if (tab != null) {
            nav.navigate(r) { popUpTo("home") { saveState = false }; launchSingleTop = true }
        } else nav.navigate(r)
    }
    val back: () -> Unit = { nav.popBackStack() }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            NavHost(
                nav, startDestination = "home",
                enterTransition = { fadeIn(tween(260)) + slideInHorizontally(tween(320)) { it / 10 } },
                exitTransition = { fadeOut(tween(180)) },
                popEnterTransition = { fadeIn(tween(260)) + slideInHorizontally(tween(320)) { -it / 10 } },
                popExitTransition = { fadeOut(tween(180)) + slideOutHorizontally(tween(320)) { it / 10 } }
            ) {
                composable("home") { HomeScreen(go) }
                composable(
                    "scan?auto={auto}&trackers={trackers}",
                    arguments = listOf(
                        navArgument("auto") { type = NavType.BoolType; defaultValue = false },
                        navArgument("trackers") { type = NavType.BoolType; defaultValue = false }
                    )
                ) { e ->
                    ScanScreen(e.arguments?.getBoolean("auto") ?: false, e.arguments?.getBoolean("trackers") ?: false, null, go)
                }
                composable("watch") { WatchScreen(null, go) }
                composable("history") { HistoryScreen(null, go) }
                composable("settings") { SettingsScreen(null, go, replayIntro) }
                composable("device/{address}") { e -> DeviceScreen(e.arguments?.getString("address") ?: "", back, go) }
                composable("finder/{address}") { e -> FinderScreen(e.arguments?.getString("address") ?: "", back) }
                composable("alert/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    AlertScreen(e.arguments?.getLong("id") ?: -1L, back, go)
                }
                composable("history/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    HistoryDetailScreen(e.arguments?.getLong("id") ?: -1L, back)
                }
                composable("wifi?auto={auto}", arguments = listOf(navArgument("auto") { type = NavType.BoolType; defaultValue = false })) { e ->
                    uk.jj.spyfind.ui.screens.WifiScanScreen(e.arguments?.getBoolean("auto") ?: false, back, go)
                }
                composable("netdevice/{ip}") { e -> uk.jj.spyfind.ui.screens.NetDeviceScreen(e.arguments?.getString("ip") ?: "", back) }
                composable("camera/{mode}") { e ->
                    val m = if (e.arguments?.getString("mode") == "ir") uk.jj.spyfind.ui.screens.CamMode.INFRARED else uk.jj.spyfind.ui.screens.CamMode.LENS
                    uk.jj.spyfind.ui.screens.CameraFinderScreen(m, back, go)
                }
                composable("magnet") { uk.jj.spyfind.ui.screens.MagnetScreen(back, go) }
                composable("sweep") { uk.jj.spyfind.ui.screens.SweepScreen(back, go) }
                composable("spyware?auto={auto}", arguments = listOf(navArgument("auto") { type = NavType.BoolType; defaultValue = false })) { e ->
                    uk.jj.spyfind.ui.screens.SpywareScreen(e.arguments?.getBoolean("auto") ?: false, back, go)
                }
                composable("app/{pkg}") { e -> uk.jj.spyfind.ui.screens.AppDetailScreen(e.arguments?.getString("pkg") ?: "", back, go) }
                composable("rooms") { uk.jj.spyfind.ui.screens.RoomsScreen(back, go) }
                composable("room/{room}?id={id}", arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = 0L })) { e ->
                    uk.jj.spyfind.ui.screens.RoomSweepScreen(e.arguments?.getString("room") ?: "bedroom", e.arguments?.getLong("id") ?: 0L, back, go)
                }
                composable("guard") { uk.jj.spyfind.ui.screens.GuardScreen(back) }
                composable("guide/{id}") { e -> uk.jj.spyfind.ui.screens.GuideScreen(e.arguments?.getString("id") ?: "found", back) }
                composable("setpin") { uk.jj.spyfind.ui.screens.SetPinScreen(back) }
                composable("trusted") { TrustedScreen(back) }
                composable("help") { HelpScreen(back, go) }
                composable("help/{id}") { e -> HelpTopicScreen(e.arguments?.getString("id") ?: "", back) }
            }
        }
        if (tabRoute != null) BottomBar(tabRoute) { goTab(nav, it) }
    }
}

private fun goTab(nav: NavHostController, r: String) {
    val target = if (r == "scan") "scan?auto=false&trackers=false" else r
    nav.navigate(target) {
        popUpTo("home") { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun BottomBar(selected: String, onSelect: (String) -> Unit) {
    val p = SF.c
    Box(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(p.bg.copy(alpha = 0f), p.bg.copy(alpha = 0.96f), p.bg)))
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().height(66.dp).clip(RoundedCornerShape(24.dp)).background(p.surface)
                .border(1.dp, p.outline, RoundedCornerShape(24.dp)).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { t ->
                val sel = t.route == selected
                val w by animateDpAsState(if (sel) 44.dp else 0.dp, spring(dampingRatio = 0.7f, stiffness = 500f), label = "ind")
                Column(
                    Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(18.dp))
                        .clickable(remember { MutableInteractionSource() }, null) { onSelect(t.route) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(Modifier.width(w).height(30.dp).clip(RoundedCornerShape(12.dp))
                            .background(Brush.horizontalGradient(listOf(p.accent.copy(alpha = 0.22f), p.accent2.copy(alpha = 0.18f)))))
                        Icon(t.icon, t.label, tint = if (sel) p.accent else p.muted, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(t.label, style = MaterialTheme.typography.labelMedium, color = if (sel) p.text else p.muted)
                }
            }
        }
    }
}
