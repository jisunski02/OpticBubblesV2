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

/** [keyId] null creates a new key; otherwise the existing one is loaded and updated. */
@Composable
fun KeyEditorScreen(
    repo: Repository,
    subjectId: Long,
    keyId: Long?,
    exporter: SheetExporter,
    /** A part of a board exam: adds the weight it carries in the general average, and calls the passing mark a minimum rating. */
    board: Boolean = false,
    onPreview: (SheetSpec, String) -> Unit,
    onClose: () -> Unit,
    /** Called after a save with the key's id and whether it was just made, so the app can send it to the school. */
    onSaved: (keyId: Long, created: Boolean) -> Unit = { _, _ -> },
    /** Why the key can't be changed (it belongs to the school), or null when it can. */
    lockedReason: String? = null,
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

    LaunchedEffect(keyId) {
        if (keyId != null) {
            repo.key(keyId).first()?.let {
                name = it.name
                questionsText = it.spec.questions.toString()
                choices = it.spec.choices
                accepted = AnswerKey.decode(it.answers, it.alsoAccept)
                maxCorrect = it.maxCorrect
                passingMark = it.passingMark
                weightText = it.weight.toString()
            }
            loaded = true
        }
    }

    val questions = questionsText.toIntOrNull()?.takeIf { it in SheetSpec.MIN_QUESTIONS..SheetSpec.MAX_QUESTIONS }
    val spec = questions?.let { SheetSpec(it, choices) }
    // Answers shown are always fitted to the current size, choice count and limit; what was picked beyond them is kept until saved.
    val shown = spec?.let { s ->
        List(s.questions) { i -> AnswerKey.letters(accepted.getOrElse(i) { "" }.filter { it in s.choiceLetters }).take(maxCorrect) }
    }
    val answered = shown?.count { it.isNotEmpty() } ?: 0
    val canSave = lockedReason == null && spec != null && shown != null && name.isNotBlank() && (!board || (weightText.toIntOrNull() ?: 0) >= 1)
    fun save() {
        val (main, also) = AnswerKey.encode(shown!!)
        val id = if (keyId == null) repo.addKey(subjectId, name, spec!!, main, also, maxCorrect, passingMark)
        else { repo.updateKey(keyId, name, spec!!, main, also, maxCorrect, passingMark); keyId }
        if (board) repo.setKeyWeight(id, weightText.toIntOrNull()?.coerceAtLeast(1) ?: 1)
        onSaved(id, keyId == null)
        onClose()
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
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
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
                        SpecPicker(questionsText, { questionsText = it }, choices, { choices = it })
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
                                onClick = { spec?.let { onPreview(it, name.ifBlank { "answer-sheet" }) } },
                                enabled = spec != null,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Visibility, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Preview sheet", maxLines = 1)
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
                                Text(if (answered == 0) "Set answers on the sheet" else "Edit answers on the sheet")
                            }
                        }
                    }
                }
            }
        }
    }
}
