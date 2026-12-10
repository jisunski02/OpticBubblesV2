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

/** Makes the presets store and collects it; the screen itself is stateless. */
@Composable
fun BoardPresetsHost(repo: Repository, onEdit: (presetId: Long?) -> Unit, onBack: () -> Unit) {
    val store = rememberScreenStore("boardPresets") { scope ->
        val repository = BoardPresetsDatabaseRepository(repo)
        BoardPresetsStore(ObserveBoardPresets(repository), DeleteBoardPreset(repository), RestoreBuiltInBoardPresets(repository), scope)
    }
    val state by store.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) { store.onIntent(BoardPresetsIntent.Start) }
    LaunchedEffect(store) {
        store.effects.collect { effect ->
            when (effect) {
                // A new coroutine per message, so a message still showing doesn't hold the next one up.
                is BoardPresetsEffect.Message -> scope.launch { snackbar.showSnackbar(effect.text) }
            }
        }
    }
    BoardPresetsScreen(state, store::onIntent, snackbar, onEdit, onBack)
}

/** The saved board exam presets: edit one, add your own, delete what you don't use, or bring back the built-in ones. */
@Composable
fun BoardPresetsScreen(state: BoardPresetsState, onIntent: (BoardPresetsIntent) -> Unit, snackbar: SnackbarHostState, onEdit: (presetId: Long?) -> Unit, onBack: () -> Unit) {
    val presets = state.presets

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OpticTopBar(
                "Board exam presets", subtitle = "Starting points for new board exams", onBack = onBack, brush = BoardGradient,
                actions = {
                    IconButton(onClick = { onIntent(BoardPresetsIntent.RestoreBuiltIn) }) {
                        Icon(Icons.Rounded.Restore, contentDescription = "Bring back the built-in presets", tint = androidx.compose.ui.graphics.Color.White)
                    }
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
            items(presets, key = { it.id }) { preset ->
                AppCard(Modifier.fillMaxWidth().animateItem(fadeInSpec = null, fadeOutSpec = null), onClick = { onEdit(preset.id) }) {
                    Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        PresetSummary(preset, Modifier.weight(1f))
                        RowMenu(onRename = { onEdit(preset.id) }, onDelete = { onIntent(BoardPresetsIntent.AskDelete(preset)) })
                    }
                }
            }
        }
    }

    state.deleting?.let { preset ->
        ConfirmDialog(
            "Exams already made from it are not affected. You can bring back a built-in preset any time.",
            title = "Delete \"${preset.name}\"?", onConfirm = { onIntent(BoardPresetsIntent.ConfirmDelete) }, onDismiss = { onIntent(BoardPresetsIntent.Dismiss) },
        )
    }
}

/** Makes the preset editor's store and collects it; [presetId] is null for a new preset. */
@Composable
fun BoardPresetEditorHost(repo: Repository, presetId: Long?, onBack: () -> Unit) {
    val store = rememberScreenStore("boardPresetEditor") { scope ->
        val repository = BoardPresetsDatabaseRepository(repo)
        BoardPresetEditorStore(presetId, LoadBoardPreset(repository), SaveBoardPreset(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(BoardPresetEditorIntent.Start) }
    LaunchedEffect(store) {
        store.effects.collect { effect ->
            when (effect) {
                BoardPresetEditorEffect.Saved -> onBack()
            }
        }
    }
    BoardPresetEditorScreen(state, store::onIntent, isNew = presetId == null, onBack = onBack)
}

/** Add or edit one preset: its name, a note, the rule to pass and its parts with their weights. */
@Composable
fun BoardPresetEditorScreen(state: BoardPresetEditorState, onIntent: (BoardPresetEditorIntent) -> Unit, isNew: Boolean, onBack: () -> Unit) {
    val onEdit = { edit: BoardFormEdit -> onIntent(BoardPresetEditorIntent.Edit(edit)) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar(if (isNew) "New preset" else "Edit preset", subtitle = "Rule and parts to start a board exam from", onBack = onBack, brush = BoardGradient) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                    Button(
                        enabled = state.canSave,
                        onClick = { onIntent(BoardPresetEditorIntent.Save) },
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
                        state.name, { onIntent(BoardPresetEditorIntent.SetName(it)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Preset name") },
                        shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    )
                    OutlinedTextField(
                        state.note, { onIntent(BoardPresetEditorIntent.SetNote(it)) }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 4, label = { Text("Note (optional)") },
                        placeholder = { Text("Where the weights and minimums come from") }, shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                }
            }
            BoardRuleCard(state.form, onEdit)
            BoardPartsCard(state.form.parts, onEdit)
        }
    }
}
