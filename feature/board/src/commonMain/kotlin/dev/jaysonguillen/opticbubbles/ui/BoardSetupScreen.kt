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
import androidx.compose.runtime.LaunchedEffect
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

/** Makes the setup store and collects it; the screen itself is stateless. */
@Composable
fun BoardSetupHost(repo: Repository, onCreated: (subjectId: Long, name: String) -> Unit, onManagePresets: () -> Unit, onBack: () -> Unit) {
    val store = rememberScreenStore("boardSetup") { scope ->
        val repository = BoardSetupDatabaseRepository(repo)
        BoardSetupStore(ObserveBoardSetupPresets(repository), SaveBoardSetupAsPreset(repository), CreateBoardExam(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(BoardSetupIntent.Start) }
    LaunchedEffect(store) {
        store.effects.collect { effect ->
            when (effect) {
                is BoardSetupEffect.Created -> onCreated(effect.subjectId, effect.name)
            }
        }
    }
    BoardSetupScreen(state, store::onIntent, onManagePresets, onBack)
}

/**
 * Sets up a board exam: its name, the rule to pass and its parts. It can start from one of the saved presets (which can be
 * edited, added to and deleted under "Manage presets"), and what is typed here can be saved as a new preset.
 */
@Composable
fun BoardSetupScreen(state: BoardSetupState, onIntent: (BoardSetupIntent) -> Unit, onManagePresets: () -> Unit, onBack: () -> Unit) {
    val presets = state.presets
    val onEdit = { edit: BoardFormEdit -> onIntent(BoardSetupIntent.Edit(edit)) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("New board exam", subtitle = "Parts and the rule to pass", onBack = onBack, brush = BoardGradient) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        enabled = state.canCreate,
                        onClick = { onIntent(BoardSetupIntent.Create) },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Create board exam")
                    }
                    if (!state.form.partsValid) Text("Each part needs a different name, and the parts must add up to 100%.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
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
                        state.name, { onIntent(BoardSetupIntent.SetName(it)) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Board exam name") }, placeholder = { Text("LET Mock Board, Aptitude Test…") },
                        shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    )
                    Text("Start from", style = MaterialTheme.typography.titleSmall)
                    androidx.compose.foundation.lazy.LazyRow(
                        Modifier.fillMaxWidth().padding(horizontal = 0.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.dp, horizontal = 4.dp),
                    ) {
                        item(key = "blank") { BlankPresetCard(state.chosen == null, { onIntent(BoardSetupIntent.ChooseBlank) }) }
                        items(presets, key = { it.id }) { preset -> PresetCard(preset, state.chosen == preset.id, { onIntent(BoardSetupIntent.ChoosePreset(preset)) }) }
                    }
                    Text(boardPresetHint(presets, state.chosen), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = onManagePresets) { Text("Manage presets") }
                        TextButton(onClick = { onIntent(BoardSetupIntent.AskSavePreset) }, enabled = state.canSaveAsPreset) { Text("Save as a preset") }
                    }
                }
            }

            BoardRuleCard(state.form, onEdit)

            BoardPartsCard(state.form.parts, onEdit) {
                OutlinedTextField(
                    state.items, { onIntent(BoardSetupIntent.SetItems(it)) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Items per part to start with") }, isError = state.itemCount == null, shape = MaterialTheme.shapes.medium,
                    supportingText = { Text("From 20 to 150. You can change each part's size later.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        }
    }

    if (state.savingPreset) {
        NameDialog(
            "Save as a preset", state.name.trim(), label = "Preset name",
            onConfirm = { presetName -> onIntent(BoardSetupIntent.SavePreset(presetName)) },
            onDismiss = { onIntent(BoardSetupIntent.DismissSavePreset) },
        )
    }
}
