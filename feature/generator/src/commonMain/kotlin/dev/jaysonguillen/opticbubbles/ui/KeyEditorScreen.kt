package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec

/**
 * How a key that is the school's is changed: through the school, which records who changed which answers and when (nobody approves it, and no reason is asked
 * for). [send] says what the school did: null when it made the change, otherwise why it refused. [history] lists the earlier edits for the people allowed to see
 * them, and [faculty] lets admins choose which faculty may change the key.
 */
class SchoolKeyEdit(
    val send: suspend (name: String, answers: String, alsoAccept: String, maxCorrect: Int, passingMark: Int?) -> String?,
    val history: (suspend () -> List<String>?)? = null,
    val faculty: KeyFacultyAccess? = null,
)

/** [keyId] null creates a new key; otherwise the existing one is loaded and updated. Makes the editor's store and collects it; [KeyEditorScreen] is stateless. */
@Composable
fun KeyEditorHost(
    repo: Repository,
    subjectId: Long,
    keyId: Long?,
    exporter: SheetExporter,
    /** A part of a board exam: adds the weight it carries in the general average, and calls the passing mark a minimum rating. */
    board: Boolean = false,
    /** Shows the sheet: with the key's right answers filled in (the third argument, one letter per item, `_` for unset) or blank when that is empty. */
    onPreview: (SheetSpec, String, String) -> Unit,
    onClose: () -> Unit,
    /** Called after a save with the key's id and whether it was just made, so the app can send it to the school. */
    onSaved: (keyId: Long, created: Boolean) -> Unit = { _, _ -> },
    /** Why this person can't change the key (admins only look at the school's keys, and only the faculty who own one change it), or null when they can. */
    lockedReason: String? = null,
    /** Set when the key belongs to the school: saving sends the change to the school, which records it, instead of only changing it here. */
    schoolEdit: SchoolKeyEdit? = null,
) {
    // Kept on the back stack, so the draft survives a trip to "Preview answers" and back.
    val store = rememberScreenStore("keyEditor") { scope ->
        val repository = LocalKeyEditorRepository(repo)
        KeyEditorStore(subjectId, keyId, LoadKeyForEditing(repository), ObserveKeySubjectMark(repository), SaveKeyOnDevice(repository), SaveKeyWithSchool(repository), LoadKeyEditHistory(), scope)
    }
    val state by store.state.collectAsState()
    val latestOnSaved by rememberUpdatedState(onSaved)
    val latestOnClose by rememberUpdatedState(onClose)
    LaunchedEffect(store) { store.onIntent(KeyEditorIntent.Start) }
    LaunchedEffect(store) {
        store.effects.collect { effect ->
            when (effect) {
                is KeyEditorEffect.Saved -> { latestOnSaved(effect.keyId, effect.created); latestOnClose() }
            }
        }
    }
    KeyEditorScreen(state, store::onIntent, keyId, exporter, board, onPreview, onClose, lockedReason, schoolEdit)
}

/** How a key that is the school's is changed: see [SchoolKeyEdit]. The editor's whole draft comes in as [state]. */
@Composable
fun KeyEditorScreen(
    state: KeyEditorState,
    onIntent: (KeyEditorIntent) -> Unit,
    keyId: Long?,
    exporter: SheetExporter,
    board: Boolean,
    onPreview: (SheetSpec, String, String) -> Unit,
    onClose: () -> Unit,
    lockedReason: String?,
    schoolEdit: SchoolKeyEdit?,
) {
    val name = state.name
    val choices = state.choices
    val maxCorrect = state.maxCorrect
    val passingMark = state.passingMark
    val loaded = state.loaded
    val weightText = state.weightText
    val subjectMark = state.subjectMark
    val appMark = LocalPassingMark.current
    val header = LocalSheetHeader.current
    val onSheet = state.onSheet
    val nameMissing = state.nameMissing
    val originalAnswers = state.originalAnswers
    val sending = state.sending
    val sendError = state.sendError

    if (state.showingHistory) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { onIntent(KeyEditorIntent.CloseHistory) },
            title = { Text("Edit history") },
            text = {
                val lines = state.historyLines
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        lines == null -> Text("Loading…")
                        lines.isEmpty() -> Text("Nobody has changed this key yet.")
                        else -> lines.forEach { line -> Text(line, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { onIntent(KeyEditorIntent.CloseHistory) }) { Text("Close") } },
        )
    }

    val spec = state.spec
    val shown = state.shown
    val answered = state.answered
    val canSave = state.canSave(locked = lockedReason != null, board = board)
    // The school decides: its server records the change and recalculates the sheets already scored, and only then is it changed here.
    fun save() = onIntent(KeyEditorIntent.Save(board, if (keyId != null) schoolEdit?.send else null))

    val readOnly = lockedReason != null && schoolEdit != null
    if (onSheet && spec != null && shown != null && schoolEdit != null) {
        // The school's keys are edited as a plain list of letters with Save on the same screen (or only looked at, for people who don't change them).
        KeyAnswersEditor(
            title = name.ifBlank { "Answer key" }, spec = spec, answers = shown, original = originalAnswers, maxCorrect = maxCorrect,
            onAnswers = { onIntent(KeyEditorIntent.ChangeAnswers(it)) }, onBack = { onIntent(KeyEditorIntent.CloseSheet) },
            saveEnabled = canSave, saving = sending, readOnly = readOnly,
            onSave = ::save,
            extra = {
                sendError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            },
        )
        return
    }
    if (readOnly && spec != null && shown != null && schoolEdit != null && lockedReason != null) {
        SchoolKeyView(
            name = name, spec = spec, answered = answered,
            passingMarkText = if (passingMark != null) "Passing mark ${passingMark}% (set on this key)." else "Passing mark ${subjectMark ?: appMark}% (the default).",
            note = lockedReason,
            onLookAtAnswers = { onIntent(KeyEditorIntent.OpenSheet) },
            onPreview = { onPreview(spec, name.ifBlank { "answer-sheet" }, keyAnswersText(shown)) },
            onHistory = schoolEdit.history?.let { history ->
                { onIntent(KeyEditorIntent.OpenHistory(history)) }
            },
            faculty = schoolEdit.faculty,
            onBack = onClose,
        )
        return
    }
    if (onSheet && spec != null && shown != null) {
        AnswerSheetEditor(
            spec, shown, maxCorrect = maxCorrect, onAccepted = { onIntent(KeyEditorIntent.ChangeAnswers(it)) },
            title = name.ifBlank { if (keyId == null) (if (board) "New part" else "New answer key") else (if (board) "Part" else "Answer key") },
            onBack = { onIntent(KeyEditorIntent.CloseSheet) },
            // A key needs a name; if it has none yet, the store goes back to the form where it is asked for.
            onSave = ::save,
        )
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OpticTopBar(
                if (board) (if (keyId == null) "New part" else "Edit part") else if (keyId == null) "New answer key" else "Edit answer key",
                subtitle = spec?.summary,
                onBack = onClose,
            )
        },
        // A key that is the school's is saved from the list of answers, not from this form.
        bottomBar = {
            if (schoolEdit == null) Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        enabled = canSave,
                        onClick = ::save,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save answer key")
                    }
                    if (canSave && spec != null && answered < spec.questions) {
                        Text(
                            "You can save now and finish the answers later. A key must be complete before you can scan with it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        ) {
            if (lockedReason != null) item {
                Text(lockedReason, Modifier.padding(bottom = 12.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            if (schoolEdit == null && sendError != null) item {
                Text(sendError, Modifier.padding(bottom = 12.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            item {
                AppCard {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            name, { onIntent(KeyEditorIntent.ChangeName(it)) },
                            label = { Text("Key name") },
                            placeholder = { Text("Quiz 1, Long quiz, Midterm…") },
                            singleLine = true,
                            isError = nameMissing,
                            supportingText = if (nameMissing) ({ Text("Give the key a name to save it") }) else null,
                            shape = MaterialTheme.shapes.medium,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(20.dp))
                        if (schoolEdit != null) {
                            Text("Size", style = MaterialTheme.typography.titleSmall)
                            Text("${spec?.summary ?: ""}. The size of a key can't change once it belongs to the school.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            SpecPicker(state.questionsText, { onIntent(KeyEditorIntent.ChangeQuestions(it)) }, choices, { onIntent(KeyEditorIntent.ChangeChoices(it)) })
                        }
                        Spacer(Modifier.height(20.dp))
                        Text("Correct answers per item", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (n in 1..AnswerKey.MAX_CORRECT) {
                                FilterChip(maxCorrect == n, { onIntent(KeyEditorIntent.ChangeMaxCorrect(n)) }, label = { Text(if (n == 1) "Just 1" else "Up to $n") }, colors = brandChipColors())
                            }
                        }
                        Text(
                            if (maxCorrect == 1) "Each item has one right answer." else "An item can take up to $maxCorrect right answers: tap each one on the sheet. Any of them scores.",
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(20.dp))
                        if (board) {
                            OutlinedTextField(
                                weightText, { onIntent(KeyEditorIntent.ChangeWeight(it)) }, Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("Weight in the general average") },
                                isError = (weightText.toIntOrNull() ?: 0) < 1, shape = MaterialTheme.shapes.medium,
                                supportingText = { Text("Relative to the other parts: 40 and 60, or 1 and 1 for equal weight.") },
                                keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                            )
                            Spacer(Modifier.height(20.dp))
                        }
                        // An exam's passing mark is the school's one rate, not set per key; only a board exam's part still has a minimum of its own.
                        val markIsTheSchools = !board && !allowed(Capabilities.SET_PASSING_MARKS)
                        Text(if (board) "Minimum rating for this part" else "Passing mark", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        if (markIsTheSchools) Text("${subjectMark ?: appMark}%. Set by your school: the same for every exam.", style = MaterialTheme.typography.bodyMedium)
                        // Rebuilt once the key has loaded, so it starts on this key's own setting.
                        if (!markIsTheSchools) androidx.compose.runtime.key(loaded) {
                            PassingMarkPicker(
                                passingMark, { onIntent(KeyEditorIntent.ChangePassingMark(it)) },
                                inherited = subjectMark ?: appMark,
                                inheritedNote = if (board) "the exam's minimum" else if (subjectMark != null) "the subject's default" else "the app default",
                            )
                        }
                        if (!markIsTheSchools) Text(
                            if (board) (if (passingMark != null) "This part has its own minimum, overriding the exam's." else "This part follows the exam's minimum rating. Set a custom one to make this part different.")
                            else if (passingMark != null) "Set on this answer key: it overrides the subject's. Changing it also changes which saved scores count as passed."
                            else "This exam follows ${if (subjectMark != null) "the subject's default" else "the app default"}. Set a custom mark to make this exam different.",
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { spec?.let { onPreview(it, name.ifBlank { "answer-sheet" }, shown?.let(::keyAnswersText).orEmpty()) } },
                                enabled = spec != null,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Visibility, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Preview answers", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { spec?.let { exporter.export(it, name.ifBlank { "answer-sheet" }, header) } },
                                enabled = spec != null,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Create PDF", maxLines = 1)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
            if (spec != null && shown != null) {
                item {
                    AppCard(onClick = { onIntent(KeyEditorIntent.OpenSheet) }) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Correct answers", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (answered == spec.questions) "All ${spec.questions} set — ready to scan" else "$answered of ${spec.questions} set",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (answered > 0) TextButton(onClick = { onIntent(KeyEditorIntent.ClearAnswers) }) { Text("Clear all") }
                            }
                            LinearProgressIndicator(
                                progress = { answered.toFloat() / spec.questions },
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                drawStopIndicator = {},
                            )
                            Button(onClick = { onIntent(KeyEditorIntent.OpenSheet) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                                Icon(Icons.Rounded.GridOn, null, Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (schoolEdit != null) "Edit answers and save" else if (answered == 0) "Set answers on the sheet" else "Edit answers on the sheet")
                            }
                        }
                    }
                }
            }
        }
    }
}
