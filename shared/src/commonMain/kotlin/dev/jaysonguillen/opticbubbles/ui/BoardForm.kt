package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** One part being typed in: its name and weight as text, so a half-typed number doesn't get rejected. */
class PartDraft(name: String, weight: String) {
    var name by mutableStateOf(name)
    var weight by mutableStateOf(weight)
}

/** What the weights of the parts add up to; a board exam needs exactly 100 (each weight is that part's percent of the general average). */
val List<PartDraft>.weightTotal: Int get() = sumOf { it.weight.toIntOrNull() ?: 0 }

val List<PartDraft>.isValid: Boolean
    get() = isNotEmpty() && weightTotal == 100 && all { it.name.isNotBlank() && (it.weight.toIntOrNull() ?: 0) >= 1 } && map { it.name.trim().lowercase() }.toSet().size == size

/** The "To pass" card: the general average, and either a minimum for each part or "every part must reach the average". */
@Composable
fun BoardRuleCard(
    average: String, onAverage: (String) -> Unit,
    minimum: String, onMinimum: (String) -> Unit,
    everyPart: Boolean, onEveryPart: (Boolean) -> Unit,
) {
    val avg = average.toIntOrNull()?.takeIf { it in 1..100 }
    val min = if (everyPart) avg else minimum.toIntOrNull()?.takeIf { it in 1..100 }
    AppCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("To pass", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                average, { onAverage(it.filter(Char::isDigit).take(3)) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("General average needed (%)") }, isError = avg == null, shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Every part must reach the general average", style = MaterialTheme.typography.bodyLarge)
                    Text("Turn on to pass every part, not just the average.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(everyPart, onEveryPart)
            }
            if (!everyPart) OutlinedTextField(
                minimum, { onMinimum(it.filter(Char::isDigit).take(3)) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Lowest rating allowed in any part (%)") }, isError = min == null, shape = MaterialTheme.shapes.medium,
                supportingText = { Text("A part can have its own minimum later.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Text(
                if (avg != null && min != null) "Passes with a general average of at least $avg% and no part below $min%." else "Enter both percents, from 1 to 100.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** The "Parts" card: each part is its own coloured card with an inline name, a weight slider and the share it carries. [extra] adds more fields at the bottom. */
@Composable
fun BoardPartsCard(parts: SnapshotStateList<PartDraft>, extra: (@Composable () -> Unit)? = null) {
    val total = parts.weightTotal
    val haptic = LocalHapticFeedback.current
    AppCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Parts", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Each part is a subject with its own answer sheet. Set how much of the general average each part counts for. Parts are adjusted one at a time and together must add up to 100%.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // How the weights split the general average, live as they change; tap a segment to point at its card.
            var pointed by remember { mutableStateOf<Int?>(null) }
            WeightBar(parts.map { it.name.ifBlank { "Part" } to (it.weight.toIntOrNull() ?: 1).coerceAtLeast(1) }, pointed, { pointed = if (pointed == it) null else it })
            parts.forEachIndexed { i, part ->
                val color = partColor(i)
                val share = (part.weight.toIntOrNull() ?: 1).coerceIn(1, 100)
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(color.copy(alpha = if (pointed == i) 0.16f else 0.08f))
                        .border(if (pointed == i) 2.dp else 1.dp, color.copy(alpha = if (pointed == i) 1f else 0.35f), RoundedCornerShape(18.dp))
                        .padding(start = 12.dp, top = 8.dp, end = 4.dp, bottom = 6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(color), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", color = Color.White, fontWeight = FontWeight.ExtraBold)
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            part.name, { part.name = it.replace("\n", "") }, Modifier.weight(1f), maxLines = 2,
                            textStyle = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(color),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            decorationBox = { field ->
                                Column {
                                    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                        if (part.name.isEmpty()) Text("Part ${i + 1} name", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.outline)
                                        field()
                                    }
                                    Box(Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)).background(color.copy(alpha = 0.35f)))
                                }
                            },
                        )
                        Column {
                            IconButton(onClick = { parts.add(i - 1, parts.removeAt(i)) }, enabled = i > 0, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.KeyboardArrowUp, "Move up") }
                            IconButton(onClick = { parts.add(i + 1, parts.removeAt(i)) }, enabled = i < parts.lastIndex, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.KeyboardArrowDown, "Move down") }
                        }
                        IconButton(onClick = { parts.removeAt(i) }, enabled = parts.size > 1) { Icon(Icons.Rounded.Close, "Remove part") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 8.dp)) {
                        Text("Counts for", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Slider(
                            share.toFloat(),
                            { v -> val pct = v.toInt(); if (pct != share) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); part.weight = pct.toString() } },
                            Modifier.weight(1f).padding(horizontal = 8.dp), valueRange = 1f..100f,
                            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color, inactiveTrackColor = color.copy(alpha = 0.2f)),
                        )
                        Text("$share%", Modifier.width(48.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = color, textAlign = TextAlign.End)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { parts += PartDraft("", (100 - total).coerceIn(1, 100).toString()) }) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add a part")
                }
                androidx.compose.material3.TextButton(onClick = { parts.splitEqually() }, enabled = parts.size > 1) { Text("Split equally") }
            }
            val bad = total != 100
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background((if (bad) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer).copy(alpha = 0.6f)).padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Total $total%", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    Text(
                        if (!bad) "The parts add up to 100%." else if (total < 100) "${100 - total}% still to give to a part." else "${total - 100}% too much. Lower a part.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (bad) androidx.compose.material3.TextButton(onClick = { parts.scaleTo100() }) { Text("Fix to 100%") }
            }
            extra?.invoke()
        }
    }
}

/** Gives every part the same share, the leftover points going to the first ones so the total is exactly 100. */
fun SnapshotStateList<PartDraft>.splitEqually() {
    val n = size.coerceAtLeast(1)
    forEachIndexed { i, p -> p.weight = (100 / n + if (i < 100 % n) 1 else 0).toString() }
}

/** Scales the weights the way they stand to add up to exactly 100, keeping their proportions. */
fun SnapshotStateList<PartDraft>.scaleTo100() {
    val scaled = dev.jaysonguillen.opticbubbles.data.BoardGrading.shares(map { it.weight.toIntOrNull() ?: 1 })
    forEachIndexed { i, p -> p.weight = scaled[i].toString() }
}
