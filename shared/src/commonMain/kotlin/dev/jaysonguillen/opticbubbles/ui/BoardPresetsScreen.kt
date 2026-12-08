package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.BoardPreset
import dev.jaysonguillen.opticbubbles.ui.theme.BoardGradient
import dev.jaysonguillen.opticbubbles.data.BoardRule
import dev.jaysonguillen.opticbubbles.data.Repository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The saved board exam presets: edit one, add your own, delete what you don't use, or bring back the built-in ones. */
@Composable
fun BoardPresetsScreen(repo: Repository, onEdit: (presetId: Long?) -> Unit, onBack: () -> Unit) {
    val presets by remember { repo.boardPresets() }.collectAsState(emptyList())
    var deleting by remember { mutableStateOf<BoardPreset?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OpticTopBar(
                "Board exam presets", subtitle = "Starting points for new board exams", onBack = onBack, brush = BoardGradient,
                actions = {
                    IconButton(onClick = {
                        val n = repo.restoreBuiltInBoardPresets()
                        scope.launch { snackbar.showSnackbar(if (n == 0) "All the built-in presets are already here" else "Brought back $n built-in preset${if (n == 1) "" else "s"}") }
                    }) { Icon(Icons.Rounded.Restore, contentDescription = "Bring back the built-in presets", tint = androidx.compose.ui.graphics.Color.White) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = { PrimaryFab("New preset", Icons.Rounded.Add, true) { onEdit(null) } },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 20.dp, bottom = padding.calculateBottomPadding() + 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (presets.isEmpty()) item {
                EmptyState(
                    Icons.Rounded.WorkspacePremium, "No presets",
                    "Add your own, or use the restore button at the top to bring back the built-in ones (Teachers, Nursing, Accountancy, Criminology and the general rule).",
                )
            }
            items(presets, key = { it.id }) { p ->
                AppCard(Modifier.fillMaxWidth().animateItem(fadeInSpec = null, fadeOutSpec = null), onClick = { onEdit(p.id) }) {
                    Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        PresetSummary(p, Modifier.weight(1f))
                        RowMenu(onRename = { onEdit(p.id) }, onDelete = { deleting = p })
                    }
                }
            }
        }
    }

    deleting?.let { p ->
        ConfirmDialog(
            "Exams already made from it are not affected. You can bring back a built-in preset any time.",
            title = "Delete \"${p.name}\"?", onConfirm = { repo.deleteBoardPreset(p.id); deleting = null }, onDismiss = { deleting = null },
        )
    }
}

/** Add or edit one preset: its name, a note, the rule to pass and its parts with their weights. */
@Composable
fun BoardPresetEditorScreen(repo: Repository, presetId: Long?, onBack: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var average by remember { mutableStateOf("75") }
    var minimum by remember { mutableStateOf("50") }
    var everyPart by remember { mutableStateOf(false) }
    val parts = remember { mutableStateListOf(PartDraft("Part 1", "100")) }
    var loaded by remember { mutableStateOf(presetId == null) }
    LaunchedEffect(presetId) {
        if (presetId != null) {
            repo.boardPresets().first().firstOrNull { it.id == presetId }?.let { p ->
                name = p.name; note = p.note; average = p.rule.generalAverage.toString(); minimum = p.rule.partMinimum.toString()
                everyPart = p.rule.partMinimum >= p.rule.generalAverage
                val pcts = dev.jaysonguillen.opticbubbles.data.BoardGrading.shares(p.parts.map { it.second })
                parts.clear(); p.parts.forEachIndexed { i, part -> parts += PartDraft(part.first, pcts[i].toString()) }
                if (parts.isEmpty()) parts += PartDraft("Part 1", "100")
            }
            loaded = true
        }
    }
    val avg = average.toIntOrNull()?.takeIf { it in 1..100 }
    val min = if (everyPart) avg else minimum.toIntOrNull()?.takeIf { it in 1..100 }
    val canSave = loaded && name.isNotBlank() && avg != null && min != null && parts.isValid

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar(if (presetId == null) "New preset" else "Edit preset", subtitle = "Rule and parts to start a board exam from", onBack = onBack, brush = BoardGradient) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                    Button(
                        enabled = canSave,
                        onClick = { repo.saveBoardPreset(presetId, name, note, BoardRule(avg!!, min!!), parts.map { it.name.trim() to it.weight.toInt() }); onBack() },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save preset")
                    }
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
                        name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Preset name") },
                        shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    )
                    OutlinedTextField(
                        note, { note = it }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 4, label = { Text("Note (optional)") },
                        placeholder = { Text("Where the weights and minimums come from") }, shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                }
            }
            BoardRuleCard(average, { average = it }, minimum, { minimum = it }, everyPart, { everyPart = it })
            BoardPartsCard(parts)
        }
    }
}
