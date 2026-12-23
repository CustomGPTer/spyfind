// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import uk.jj.spyfind.ui.components.Blip
import uk.jj.spyfind.ui.components.LensMark
import uk.jj.spyfind.ui.components.PrimaryButton
import uk.jj.spyfind.ui.components.PulseRings
import uk.jj.spyfind.ui.components.RadarScope
import uk.jj.spyfind.ui.components.ScreenBackground
import uk.jj.spyfind.ui.theme.SF
import kotlin.math.absoluteValue

private data class Slide(val title: String, val body: String)

private val slides = listOf(
    Slide("Find hidden cameras", "Sweep any room – a hotel, an Airbnb, a changing room – and see exactly why anything was flagged. No guesswork, no fake alarms."),
    Slide("Know if you're being tracked", "Tracker Watch spots AirTags, SmartTags, Tile and other trackers that keep turning up wherever you go, and warns you."),
    Slide("Private by design", "No ads. No account. No tracking. Your scans and locations never leave this phone.")
)

@Composable
fun IntroScreen(onFinish: () -> Unit) {
    val p = SF.c
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    ScreenBackground {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.End) {
                Text("Skip", style = MaterialTheme.typography.labelLarge, color = p.muted,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onFinish() }.padding(horizontal = 14.dp, vertical = 8.dp))
            }
            // On short windows the artwork shrinks and the page scrolls, so no text is ever cut off.
            val screenH = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
            val art = when { screenH < 560 -> 140.dp; screenH < 700 -> 200.dp; else -> 270.dp }
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                val offset = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue
                Column(
                    Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 30.dp).graphicsLayer {
                        alpha = 1f - offset.coerceIn(0f, 1f) * 0.6f
                        val s = 1f - offset.coerceIn(0f, 1f) * 0.08f
                        scaleX = s; scaleY = s
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(Modifier.size(art), contentAlignment = Alignment.Center) {
                        // The artwork is drawn at full size and scaled down to fit the space.
                        Box(Modifier.requiredSize(270.dp).graphicsLayer { val k = art.value / 270f; scaleX = k; scaleY = k }, contentAlignment = Alignment.Center) { Illustration(page) }
                    }
                    Spacer(Modifier.height(if (screenH < 560) 16.dp else 36.dp))
                    Text(slides[page].title, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    Text(slides[page].body, style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = TextAlign.Center)
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = if (screenH < 560) 8.dp else 18.dp), horizontalArrangement = Arrangement.Center) {
                repeat(slides.size) { i ->
                    val w by animateDpAsState(if (pager.currentPage == i) 28.dp else 8.dp, label = "dot")
                    Box(
                        Modifier.padding(horizontal = 4.dp).height(8.dp).width(w).clip(CircleShape)
                            .background(if (pager.currentPage == i) Brush.horizontalGradient(listOf(p.accent, p.accent2)) else Brush.horizontalGradient(listOf(p.outline, p.outline)))
                    )
                }
            }
            val last = pager.currentPage == slides.lastIndex
            PrimaryButton(
                if (last) "Get started" else "Next",
                Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 18.dp)
            ) {
                if (last) onFinish() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }
        }
    }
}

@Composable
private fun Illustration(page: Int) {
    val p = SF.c
    val t = rememberInfiniteTransition(label = "ill")
    val pulse by t.animateFloat(0.2f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "p")
    val spread by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "s")
    when (page) {
        0 -> Box(contentAlignment = Alignment.Center) {
            PulseRings(Modifier.size(270.dp), p.accent, rings = 3, maxAlpha = 0.35f)
            LensMark(Modifier.size(190.dp), 1f, pulse, spread)
        }
        1 -> RadarScope(
            Modifier.size(250.dp),
            listOf(Blip(38f, 0.62f, p.danger, 1.5f), Blip(200f, 0.4f, p.accent, 0.9f), Blip(290f, 0.78f, p.accent2, 0.8f), Blip(120f, 0.85f, p.accent, 0.7f)),
            active = true
        )
        else -> Box(contentAlignment = Alignment.Center) {
            PulseRings(Modifier.size(260.dp), p.ok, rings = 3, maxAlpha = 0.35f)
            Box(
                Modifier.size(150.dp).clip(RoundedCornerShape(44.dp))
                    .background(Brush.linearGradient(listOf(p.accent.copy(alpha = 0.28f), p.accent2.copy(alpha = 0.1f)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Shield, null, tint = p.accent, modifier = Modifier.size(84.dp).graphicsLayer {
                    val s = 0.94f + 0.06f * pulse; scaleX = s; scaleY = s
                })
            }
        }
    }
}
