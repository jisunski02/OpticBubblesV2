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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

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

/** [keyId] null creates a new key; otherwise the existing one is loaded and updated. */
@Composable
fun KeyEditorScreen(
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
    var name by remember { mutableStateOf("") }
    var questionsText by remember { mutableStateOf("20") }
    var choices by remember { mutableStateOf(4) }
    // The letters that score on each item ("" = not set yet); an item holds up to maxCorrect of them.
    var accepted by remember { mutableStateOf(List(20) { "" }) }
    var maxCorrect by remember { mutableStateOf(1) }
    // This exam's own passing mark; null means it uses the subject's, then the app-wide one.
    var passingMark by remember { mutableStateOf<Int?>(null) }
    var loaded by remember { mutableStateOf(keyId == null) }
    // A board part's weight in the general average, relative to the other parts.
    var weightText by remember { mutableStateOf("1") }
    val subjectMark by remember(subjectId) { repo.subjectPassingMark(subjectId) }.collectAsState(null)
    val appMark = LocalPassingMark.current
    val header = LocalSheetHeader.current
    var onSheet by remember { mutableStateOf(false) }
    var nameMissing by remember { mutableStateOf(false) }
    // Changing a key that is the school's: whether it is being sent, what the school said if it refused, and the earlier edits.
    // The answers the key had when it was opened, so the list can show what has been changed.
    var originalAnswers by remember { mutableStateOf<List<String>>(emptyList()) }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    var historyLines by remember { mutableStateOf<List<String>?>(null) }
    var showingHistory by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(keyId) {
        if (keyId != null) {
            repo.key(keyId).first()?.let {
                name = it.name
                questionsText = it.spec.questions.toString()
                choices = it.spec.choices
                accepted = AnswerKey.decode(it.answers, it.alsoAccept)
                originalAnswers = accepted
                maxCorrect = it.maxCorrect
                passingMark = it.passingMark
                weightText = it.weight.toString()
            }
            loaded = true
        }
    }

    if (showingHistory) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showingHistory = false },
            title = { Text("Edit history") },
            text = {
                val lines = historyLines
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        lines == null -> Text("Loading…")
                        lines.isEmpty() -> Text("Nobody has changed this key yet.")
                        else -> lines.forEach { line -> Text(line, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showingHistory = false }) { Text("Close") } },
        )
    }

    val questions = questionsText.toIntOrNull()?.takeIf { it in SheetSpec.MIN_QUESTIONS..SheetSpec.MAX_QUESTIONS }
    val spec = questions?.let { SheetSpec(it, choices) }
    // Answers shown are always fitted to the current size, choice count and limit; what was picked beyond them is kept until saved.
    val shown = spec?.let { s ->
        List(s.questions) { i -> AnswerKey.letters(accepted.getOrElse(i) { "" }.filter { it in s.choiceLetters }).take(maxCorrect) }
    }
    val answered = shown?.count { it.isNotEmpty() } ?: 0
    val canSave = lockedReason == null && !sending && spec != null && shown != null && name.isNotBlank() && (!board || (weightText.toIntOrNull() ?: 0) >= 1)
    fun save() {
        val (main, also) = AnswerKey.encode(shown!!)
        if (schoolEdit != null && keyId != null) {
            // The school decides: its server records the change and recalculates the sheets already scored, and only then is it changed here.
            sending = true
            sendError = null
            scope.launch {
                val problem = try {
                    schoolEdit.send(name.trim(), main, also, maxCorrect, passingMark)
                } finally {
                    sending = false
                }
                if (problem != null) sendError = problem else {
                    repo.updateKey(keyId, name, spec!!, main, also, maxCorrect, passingMark)
                    onSaved(keyId, false)
                    onClose()
                }
            }
            return
        }
        val id = if (keyId == null) repo.addKey(subjectId, name, spec!!, main, also, maxCorrect, passingMark)
        else { repo.updateKey(keyId, name, spec!!, main, also, maxCorrect, passingMark); keyId }
        if (board) repo.setKeyWeight(id, weightText.toIntOrNull()?.coerceAtLeast(1) ?: 1)
        onSaved(id, keyId == null)
        onClose()
    }

    val readOnly = lockedReason != null && schoolEdit != null
    if (onSheet && spec != null && shown != null && schoolEdit != null) {
        // The school's keys are edited as a plain list of letters with Save on the same screen (or only looked at, for people who don't change them).
        KeyAnswersEditor(
            title = name.ifBlank { "Answer key" }, spec = spec, answers = shown, original = originalAnswers, maxCorrect = maxCorrect,
            onAnswers = { accepted = it }, onBack = { onSheet = false },
            saveEnabled = canSave, saving = sending, readOnly = readOnly,
            onSave = { if (name.isBlank()) { nameMissing = true; onSheet = false } else save() },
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
            onLookAtAnswers = { onSheet = true },
            onPreview = { onPreview(spec, name.ifBlank { "answer-sheet" }, keyAnswersText(shown)) },
            onHistory = schoolEdit.history?.let { history ->
                {
                    showingHistory = true
                    historyLines = null
                    scope.launch { historyLines = history() ?: emptyList() }
                }
            },
            faculty = schoolEdit.faculty,
            onBack = onClose,
        )
        return
    }
    if (onSheet && spec != null && shown != null) {
        AnswerSheetEditor(
            spec, shown, maxCorrect = maxCorrect, onAccepted = { accepted = it },
            title = name.ifBlank { if (keyId == null) (if (board) "New part" else "New answer key") else (if (board) "Part" else "Answer key") },
            onBack = { onSheet = false },
            // A key needs a name; if it has none yet, go back to the form where it is asked for.
            onSave = { if (name.isBlank()) { nameMissing = true; onSheet = false } else save() },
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
                    if (canSave && answered < spec.questions) {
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
            item {
                AppCard {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            name, { name = it; nameMissing = false },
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
                            SpecPicker(questionsText, { questionsText = it }, choices, { choices = it })
                        }
                        Spacer(Modifier.height(20.dp))
                        Text("Correct answers per item", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (n in 1..AnswerKey.MAX_CORRECT) {
                                FilterChip(maxCorrect == n, { maxCorrect = n }, label = { Text(if (n == 1) "Just 1" else "Up to $n") }, colors = brandChipColors())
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
                                weightText, { weightText = it.filter(Char::isDigit).take(3) }, Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("Weight in the general average") },
                                isError = (weightText.toIntOrNull() ?: 0) < 1, shape = MaterialTheme.shapes.medium,
                                supportingText = { Text("Relative to the other parts: 40 and 60, or 1 and 1 for equal weight.") },
                                keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                            )
                            Spacer(Modifier.height(20.dp))
                        }
                        Text(if (board) "Minimum rating for this part" else "Passing mark", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        // Rebuilt once the key has loaded, so it starts on this key's own setting.
                        androidx.compose.runtime.key(loaded) {
                            PassingMarkPicker(
                                passingMark, { passingMark = it },
                                inherited = subjectMark ?: appMark,
                                inheritedNote = if (board) "the exam's minimum" else if (subjectMark != null) "the subject's default" else "the app default",
                            )
                        }
                        Text(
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
                    AppCard(onClick = { onSheet = true }) {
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
                                if (answered > 0) TextButton(onClick = { accepted = List(spec.questions) { "" } }) { Text("Clear all") }
                            }
                            LinearProgressIndicator(
                                progress = { answered.toFloat() / spec.questions },
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                drawStopIndicator = {},
                            )
                            Button(onClick = { onSheet = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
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
