package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.ui.theme.BoardPartColors
import dev.jaysonguillen.opticbubbles.ui.theme.status

/** Makes the board exam rules store and collects it; the screen itself is stateless. */
@Composable
fun AdminBoardRulesHost(api: SchoolApi, onBack: () -> Unit) {
    val store = rememberScreenStore("adminBoardRules") { scope ->
        val repository = AdminBoardRulesServerRepository(api)
        AdminBoardRulesStore(AdminBoardRulesLoad(repository), AdminBoardRulesChangeRate(repository), AdminBoardRulesSavePreset(repository), AdminBoardRulesDeletePreset(repository), AdminBoardRulesRestorePresets(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(AdminBoardRulesIntent.Start) }
    AdminBoardRulesScreen(state, store::onIntent, onBack)
}

/** The school's rule to pass a board exam (two gauges with steppers) and the presets a teacher starts from. */
@Composable
fun AdminBoardRulesScreen(state: AdminBoardRulesState, onIntent: (AdminBoardRulesIntent) -> Unit, onBack: () -> Unit) {
    ScreenColumn("Board exam rules", "The rule to pass and the presets teachers start from", onBack) {
        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("board:problem")) }
        state.notice?.let { Text(it, color = MaterialTheme.status.good, modifier = Modifier.testTag("board:notice")) }
        val config = state.config
        if (config == null && state.problem == null) Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (config != null) {
            RulesHeaderCard(config.settings, state.working, onIntent)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Presets", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { onIntent(AdminBoardRulesIntent.RestoreStandard) }, enabled = !state.working, modifier = Modifier.testTag("preset:restore")) { Text("Restore standard presets") }
                Button(onClick = { onIntent(AdminBoardRulesIntent.OpenNew) }, enabled = !state.working, modifier = Modifier.testTag("preset:new")) { Text("New preset") }
            }
            if (config.presets.isEmpty()) Text("There are no presets yet. Make one, or restore the standard ones.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (preset in config.presets) PresetCard(preset, preset.id in state.expanded, !state.working, onIntent)
        }
    }
    state.draft?.let { draft -> PresetDialog(draft, state.draftProblem, state.working, onIntent) }
    state.deleting?.let { preset ->
        AlertDialog(
            onDismissRequest = { onIntent(AdminBoardRulesIntent.CancelDelete) },
            title = { Text("Delete \"${preset.name}\"?") },
            text = { Text("Teachers will no longer see this preset. Board exams already made from it are not changed.") },
            confirmButton = { Button(onClick = { onIntent(AdminBoardRulesIntent.ConfirmDelete) }, modifier = Modifier.testTag("preset:confirm-delete")) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { onIntent(AdminBoardRulesIntent.CancelDelete) }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun RulesHeaderCard(settings: AdminBoardRulesSettings, working: Boolean, onIntent: (AdminBoardRulesIntent) -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(ADMIN_BOARD_RULES_EXPLANATION, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
                RateGauge("General average", settings.generalAverage, MaterialTheme.colorScheme.primary, "average", !working) { delta -> onIntent(AdminBoardRulesIntent.Step(AdminBoardRulesRate.Average, delta)) }
                RateGauge("Part minimum", settings.partMinimum, MaterialTheme.colorScheme.secondary, "minimum", !working) { delta -> onIntent(AdminBoardRulesIntent.Step(AdminBoardRulesRate.Minimum, delta)) }
            }
            Text(adminBoardRulesRuleLine(settings.generalAverage, settings.partMinimum), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("board:ruleLine"))
        }
    }
}

/** A ring that fills to the rate, with its number in the middle and a minus and a plus under it. */
@Composable
private fun RateGauge(label: String, percent: Int, color: Color, tagName: String, enabled: Boolean, onStep: (Int) -> Unit) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(128.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(128.dp)) {
                val stroke = 14.dp.toPx()
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                // Three quarters of a circle opening at the bottom, so the gauge reads like a dial.
                drawArc(track, 135f, 270f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                drawArc(color, 135f, 270f * percent.coerceIn(0, 100) / 100f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Text("$percent%", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("board:$tagName:value"))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalIconButton(onClick = { onStep(-1) }, enabled = enabled, modifier = Modifier.testTag("board:$tagName:minus")) { Text("−", style = MaterialTheme.typography.titleLarge) }
            FilledTonalIconButton(onClick = { onStep(1) }, enabled = enabled, modifier = Modifier.testTag("board:$tagName:plus")) { Text("+", style = MaterialTheme.typography.titleLarge) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetCard(preset: AdminBoardRulesPreset, expanded: Boolean, enabled: Boolean, onIntent: (AdminBoardRulesIntent) -> Unit) {
    AppCard(Modifier.fillMaxWidth().testTag("preset:${preset.id}"), onClick = { onIntent(AdminBoardRulesIntent.ToggleCard(preset.id)) }) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(preset.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (preset.note.isNotBlank()) Text(preset.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (expanded) Int.MAX_VALUE else 2)
            Chip(adminBoardRulesRuleLine(preset.generalAverage, preset.partMinimum), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
            WeightBar(preset.parts)
            if (expanded) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val shares = adminBoardRulesShares(preset.parts.map { it.weight })
                    preset.parts.forEachIndexed { index, part ->
                        LegendChip("${part.name} · ${shares[index]}%", BoardPartColors[index % BoardPartColors.size])
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onIntent(AdminBoardRulesIntent.OpenEdit(preset)) }, enabled = enabled, modifier = Modifier.testTag("preset:${preset.id}:edit")) { Text("Edit") }
                    TextButton(onClick = { onIntent(AdminBoardRulesIntent.AskDelete(preset)) }, enabled = enabled, modifier = Modifier.testTag("preset:${preset.id}:delete")) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            } else {
                Text("${preset.parts.size} ${if (preset.parts.size == 1) "part" else "parts"} · tap to see them", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The parts' weights as coloured segments of one bar, each as wide as its share of the total. */
@Composable
private fun WeightBar(parts: List<AdminBoardRulesPart>) {
    val shares = adminBoardRulesShares(parts.map { it.weight })
    val emptyColor = MaterialTheme.colorScheme.surfaceVariant
    Canvas(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
        drawRect(emptyColor)
        var left = 0f
        val gap = 2.dp.toPx()
        shares.forEachIndexed { index, share ->
            val width = size.width * share / 100f
            if (width > 0f) drawRect(BoardPartColors[index % BoardPartColors.size], Offset(left, 0f), Size((width - if (index < shares.lastIndex) gap else 0f).coerceAtLeast(0f), size.height))
            left += width
        }
    }
}

@Composable
private fun Chip(text: String, container: Color, content: Color) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(container).padding(horizontal = 10.dp, vertical = 4.dp)) { Text(text, style = MaterialTheme.typography.labelMedium, color = content) }
}

@Composable
private fun LegendChip(text: String, color: Color) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(text, style = MaterialTheme.typography.labelMedium)
    }
}

/** The dialog to make or change a preset. Save waits until the draft has no problem; the first problem is shown. */
@Composable
private fun PresetDialog(draft: AdminBoardRulesDraft, serverProblem: String?, working: Boolean, onIntent: (AdminBoardRulesIntent) -> Unit) {
    val problem = adminBoardRulesProblem(draft)
    val numbers = KeyboardOptions(keyboardType = KeyboardType.Number)
    AlertDialog(
        onDismissRequest = { onIntent(AdminBoardRulesIntent.CancelDraft) },
        title = { Text(if (draft.id == null) "New preset" else "Edit preset") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(draft.name, { onIntent(AdminBoardRulesIntent.ChangeDraft(draft.copy(name = it))) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("preset:field:name"))
                OutlinedTextField(draft.note, { onIntent(AdminBoardRulesIntent.ChangeDraft(draft.copy(note = it))) }, label = { Text("Note") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth().testTag("preset:field:note"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(draft.averageText, { onIntent(AdminBoardRulesIntent.ChangeDraft(draft.copy(averageText = it))) }, label = { Text("General average %") }, singleLine = true, keyboardOptions = numbers, modifier = Modifier.weight(1f).testTag("preset:field:average"))
                    OutlinedTextField(draft.minimumText, { onIntent(AdminBoardRulesIntent.ChangeDraft(draft.copy(minimumText = it))) }, label = { Text("Part minimum %") }, singleLine = true, keyboardOptions = numbers, modifier = Modifier.weight(1f).testTag("preset:field:minimum"))
                }
                Text("Parts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                draft.parts.forEachIndexed { index, part ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(part.name, { name -> onIntent(AdminBoardRulesIntent.ChangeDraft(draft.copy(parts = draft.parts.replaced(index, part.copy(name = name))))) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.weight(2f).testTag("preset:part:$index:name"))
                        OutlinedTextField(part.weightText, { weight -> onIntent(AdminBoardRulesIntent.ChangeDraft(draft.copy(parts = draft.parts.replaced(index, part.copy(weightText = weight))))) }, label = { Text("Weight") }, singleLine = true, keyboardOptions = numbers, modifier = Modifier.weight(1f).testTag("preset:part:$index:weight"))
                        TextButton(onClick = { onIntent(AdminBoardRulesIntent.ChangeDraft(draft.copy(parts = draft.parts.filterIndexed { partIndex, _ -> partIndex != index }))) }, modifier = Modifier.testTag("preset:part:$index:remove")) { Text("Remove") }
                    }
                }
                OutlinedButton(
                    onClick = { onIntent(AdminBoardRulesIntent.ChangeDraft(draft.copy(parts = draft.parts + AdminBoardRulesDraftPart()))) },
                    enabled = draft.parts.size < ADMIN_BOARD_RULES_MAX_PARTS, modifier = Modifier.testTag("preset:part:add"),
                ) { Text("Add part") }
                (serverProblem ?: problem)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("preset:problem")) }
            }
        },
        confirmButton = { Button(onClick = { onIntent(AdminBoardRulesIntent.SaveDraft) }, enabled = problem == null && !working, modifier = Modifier.testTag("preset:save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = { onIntent(AdminBoardRulesIntent.CancelDraft) }) { Text("Cancel") } },
    )
}

/** The list with the item at [index] swapped for [item]. */
private fun <Item> List<Item>.replaced(index: Int, item: Item): List<Item> = mapIndexed { itemIndex, existing -> if (itemIndex == index) item else existing }
