package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.BoardPreset

/** A preset's colour, the same every time, taken from its name so each preset is easy to tell apart. */
fun presetColor(name: String): Color = partColor((name.lowercase().hashCode() and 0x7fffffff))

private fun initials(name: String): String =
    name.trim().split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }

/**
 * A preset as a card to pick from: its colour and initials, name, the rule in a line, its parts as a colour-split bar with their
 * names, and a check when chosen. The chosen card lifts slightly.
 */
@Composable
fun PresetCard(preset: BoardPreset, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = 212.dp) {
    val color = presetColor(preset.name)
    val lift by animateFloatAsState(if (selected) 1.03f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "lift")
    val haptic = LocalHapticFeedback.current
    AppCard(
        modifier.width(width).graphicsLayer { scaleX = lift; scaleY = lift },
        onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        container = if (selected) color.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = if (selected) BorderStroke(2.5.dp, color) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(color), contentAlignment = Alignment.Center) {
                    Text(initials(preset.name), color = Color.White, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.weight(1f))
                if (selected) Box(Modifier.size(24.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = Color.White)
                }
            }
            Text(preset.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
            Text(
                "${preset.rule.generalAverage}% average · min ${preset.rule.partMinimum}%",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            WeightBar(preset.parts, null, {}, height = 10.dp, interactive = false)
            Text(
                preset.parts.joinToString(" · ") { it.first },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2,
            )
        }
    }
}

/** "Start from scratch": a dashed card at the front of the gallery. */
@Composable
fun BlankPresetCard(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = 150.dp, label: String = "Start from scratch", icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.Edit) {
    val line = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val haptic = LocalHapticFeedback.current
    Box(
        modifier.width(width).height(204.dp).clip(RoundedCornerShape(22.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
            .clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawRoundRect(
                line, Offset(1.5.dp.toPx(), 1.5.dp.toPx()), Size(size.width - 3.dp.toPx(), size.height - 3.dp.toPx()), CornerRadius(22.dp.toPx()),
                style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14.dp.toPx(), 9.dp.toPx()))),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(line.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = line) }
            Text(label, style = MaterialTheme.typography.titleSmall, color = line, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** The same preset as a wider row, for the presets list: colour tile, name, rule and its parts as a bar. */
@Composable
fun PresetSummary(preset: BoardPreset, modifier: Modifier = Modifier) {
    val color = presetColor(preset.name)
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(color), contentAlignment = Alignment.Center) {
            Text(initials(preset.name), color = Color.White, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleSmall)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(preset.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${preset.rule.generalAverage}% average · min ${preset.rule.partMinimum}% · ${preset.parts.size} part${if (preset.parts.size == 1) "" else "s"}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            WeightBar(preset.parts, null, {}, height = 8.dp, interactive = false)
            Text(preset.parts.joinToString(" · ") { it.first }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
