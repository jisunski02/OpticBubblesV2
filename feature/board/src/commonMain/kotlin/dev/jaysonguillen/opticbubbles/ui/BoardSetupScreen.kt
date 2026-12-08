package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.BoardPreset
import dev.jaysonguillen.opticbubbles.ui.theme.BoardGradient
import dev.jaysonguillen.opticbubbles.data.BoardRule
import dev.jaysonguillen.opticbubbles.data.Repository

/**
 * Sets up a board exam: its name, the rule to pass and its parts. It can start from one of the saved presets (which can be
 * edited, added to and deleted under "Manage presets"), and what is typed here can be saved as a new preset.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoardSetupScreen(repo: Repository, onCreated: (subjectId: Long, name: String) -> Unit, onManagePresets: () -> Unit, onBack: () -> Unit) {
    val presets by remember { repo.boardPresets() }.collectAsState(emptyList())
    var name by remember { mutableStateOf("") }
    // The preset the form was last filled from; null while it is the plain custom starting point.
    var chosen by remember { mutableStateOf<Long?>(null) }
    var average by remember { mutableStateOf("75") }
    var minimum by remember { mutableStateOf("50") }
    var everyPart by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf("100") }
    var savingPreset by remember { mutableStateOf(false) }
    val parts = remember { mutableStateListOf(PartDraft("Part 1", "100")) }

    fun fill(p: BoardPreset) {
        chosen = p.id
        average = p.rule.generalAverage.toString(); minimum = p.rule.partMinimum.toString(); everyPart = false
        val pcts = dev.jaysonguillen.opticbubbles.data.BoardGrading.shares(p.parts.map { it.second })
        parts.clear(); p.parts.forEachIndexed { i, part -> parts += PartDraft(part.first, pcts[i].toString()) }
        if (parts.isEmpty()) parts += PartDraft("Part 1", "100")
    }

    fun clear() {
        chosen = null
        average = "75"; minimum = "50"; everyPart = false
        parts.clear(); parts += PartDraft("Part 1", "100")
    }

    val avg = average.toIntOrNull()?.takeIf { it in 1..100 }
    val min = if (everyPart) avg else minimum.toIntOrNull()?.takeIf { it in 1..100 }
    val itemCount = items.toIntOrNull()?.takeIf { it in 20..150 }
    val validParts = parts.isValid
    val canCreate = name.isNotBlank() && avg != null && min != null && itemCount != null && validParts

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("New board exam", subtitle = "Parts and the rule to pass", onBack = onBack, brush = BoardGradient) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        enabled = canCreate,
                        onClick = {
                            val id = repo.createBoardExam(name, BoardRule(avg!!, min!!), parts.map { it.name.trim() to it.weight.toInt() }, itemCount!!)
                            onCreated(id, name.trim())
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Create board exam")
                    }
                    if (!validParts) Text("Each part needs a different name, and the parts must add up to 100%.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AppCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Board exam name") }, placeholder = { Text("LET Mock Board, Aptitude Test…") },
                        shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    )
                    Text("Start from", style = MaterialTheme.typography.titleSmall)
                    androidx.compose.foundation.lazy.LazyRow(
                        Modifier.fillMaxWidth().padding(horizontal = 0.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.dp, horizontal = 4.dp),
                    ) {
                        item(key = "blank") { BlankPresetCard(chosen == null, ::clear) }
                        items(presets, key = { it.id }) { p -> PresetCard(p, chosen == p.id, { fill(p) }) }
                    }
                    val note = presets.firstOrNull { it.id == chosen }?.note?.takeIf { it.isNotBlank() }
                    Text(
                        note ?: if (presets.isEmpty()) "No presets saved. Set your own rule and parts below, then save them as a preset to reuse." else "Pick a preset to fill in its rule and parts, or set your own below.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = onManagePresets) { Text("Manage presets") }
                        TextButton(onClick = { savingPreset = true }, enabled = avg != null && min != null && validParts) { Text("Save as a preset") }
                    }
                }
            }

            BoardRuleCard(average, { average = it }, minimum, { minimum = it }, everyPart, { everyPart = it })

            BoardPartsCard(parts) {
                OutlinedTextField(
                    items, { items = it.filter(Char::isDigit).take(3) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Items per part to start with") }, isError = itemCount == null, shape = MaterialTheme.shapes.medium,
                    supportingText = { Text("From 20 to 150. You can change each part's size later.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        }
    }

    if (savingPreset) {
        NameDialog(
            "Save as a preset", name.trim(), label = "Preset name",
            onConfirm = { presetName ->
                val id = repo.saveBoardPreset(null, presetName, "", BoardRule(avg!!, min!!), parts.map { it.name.trim() to it.weight.toInt() })
                chosen = id
                savingPreset = false
            },
            onDismiss = { savingPreset = false },
        )
    }
}
