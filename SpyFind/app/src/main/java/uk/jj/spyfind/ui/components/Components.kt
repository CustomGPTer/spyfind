// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.components

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.ui.theme.SF

/** Deep background with a soft glow and a faint engineering grid. */
@Composable
fun ScreenBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val p = SF.c
    Box(modifier.fillMaxSize().background(p.bg)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.radialGradient(listOf(p.accent.copy(alpha = if (p.dark) 0.13f else 0.10f), Color.Transparent),
                center = Offset(size.width * 0.85f, -size.height * 0.02f), radius = size.width * 1.1f))
            drawRect(Brush.radialGradient(listOf(p.accent2.copy(alpha = if (p.dark) 0.07f else 0.05f), Color.Transparent),
                center = Offset(0f, size.height * 0.75f), radius = size.width * 0.9f))
            val step = 30.dp.toPx()
            var x = 0f
            while (x < size.width) { drawLine(p.grid, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
            var y = 0f
            while (y < size.height) { drawLine(p.grid, Offset(0f, y), Offset(size.width, y), 1f); y += step }
        }
        content()
    }
}

@Composable
fun SfCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: Dp = 18.dp,
    highlight: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = SF.c
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.975f else 1f, spring(stiffness = 600f), label = "press")
    val shape = RoundedCornerShape(22.dp)
    val border = highlight?.let { BorderStroke(1.dp, Brush.linearGradient(listOf(it.copy(alpha = 0.7f), it.copy(alpha = 0.15f)))) }
        ?: BorderStroke(1.dp, Brush.linearGradient(listOf(p.outline, p.outline.copy(alpha = 0.35f))))
    Column(
        modifier
            .scale(s)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(p.surfaceHi.copy(alpha = if (p.dark) 0.92f else 1f), p.surface.copy(alpha = if (p.dark) 0.92f else 1f))))
            .border(border, shape)
            .then(if (onClick != null) Modifier.clickable(interactionSource = src, indication = null, onClick = onClick) else Modifier)
            .padding(padding),
        content = content
    )
}

@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val p = SF.c
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.96f else 1f, spring(stiffness = 700f), label = "btn")
    // Filled colours are chosen so the label always reaches at least 4.5 : 1 contrast.
    val colors = if (p.dark) (if (danger) listOf(p.danger, Color(0xFFFB7185)) else listOf(p.accent, p.accent2))
        else (if (danger) listOf(Color(0xFFBE123C), Color(0xFFE11D48)) else listOf(Color(0xFF0E7490), Color(0xFF0F766E)))
    Row(
        modifier
            .scale(s)
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (enabled) Brush.horizontalGradient(colors) else Brush.horizontalGradient(listOf(p.outline, p.outline)))
            .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        val fg = if (p.dark) Color(0xFF03141C) else Color.White
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color? = null, onClick: () -> Unit) {
    val p = SF.c
    val c = color ?: p.accent
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.96f else 1f, spring(stiffness = 700f), label = "ghost")
    // Grows to fit: long labels (helpline names, larger text sizes) wrap instead of being cut off.
    Row(
        modifier
            .scale(s)
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(c.copy(alpha = 0.08f))
            .border(1.dp, c.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) { Icon(icon, null, tint = c, modifier = Modifier.size(19.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = c, textAlign = TextAlign.Center)
    }
}

@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val p = SF.c
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 4.dp).height(52.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(p.surfaceHi).border(1.dp, p.outline, RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = p.text, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(4.dp))
        } else Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = SF.c.muted, modifier = modifier.padding(start = 4.dp, top = 18.dp, bottom = 10.dp))
}

@Composable
fun RiskBadge(risk: Risk, trusted: Boolean = false, modifier: Modifier = Modifier) {
    val p = SF.c
    val c = if (trusted) p.ok else p.risk(risk)
    val label = if (trusted) "Trusted" else when (risk) {
        Risk.HIGH -> "High risk"
        Risk.MEDIUM -> "Check it"
        Risk.LOW -> "Low"
        Risk.NONE -> "Clear"
    }
    Row(
        modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f)).border(1.dp, c.copy(alpha = 0.4f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = c)
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelMedium, color = color,
        modifier = modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
fun IconTile(icon: ImageVector, tint: Color, size: Dp = 46.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.32f))
            .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.24f), tint.copy(alpha = 0.08f))))
            .border(1.dp, tint.copy(alpha = 0.3f), RoundedCornerShape(size * 0.32f)),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f)) }
}

@Composable
fun SettingRow(title: String, subtitle: String?, icon: ImageVector, checked: Boolean? = null, onClick: () -> Unit) {
    val p = SF.c
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(icon, p.accent, 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        if (checked != null) {
            Switch(checked = checked, onCheckedChange = { onClick() }, colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = p.accent, uncheckedTrackColor = p.surfaceHi, uncheckedBorderColor = p.outline,
                uncheckedThumbColor = p.muted))
        }
    }
}

@Composable
fun Segmented(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val p = SF.c
    val fill = if (p.dark) listOf(p.accent, p.accent2) else listOf(Color(0xFF0E7490), Color(0xFF0F766E))
    // One choice of several: screen readers announce each option and which one is selected.
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.surfaceHi).border(1.dp, p.outline, RoundedCornerShape(14.dp)).padding(4.dp)
        .selectableGroup()) {
        options.forEachIndexed { i, o ->
            val sel = i == selected
            Box(
                Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(11.dp))
                    .background(if (sel) Brush.horizontalGradient(fill) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)))
                    .selectable(selected = sel, role = Role.Tab) { onSelect(i) }
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(o, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                    color = if (sel) (if (p.dark) Color(0xFF03141C) else Color.White) else p.muted, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun StatLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = SF.c.muted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
    }
}
