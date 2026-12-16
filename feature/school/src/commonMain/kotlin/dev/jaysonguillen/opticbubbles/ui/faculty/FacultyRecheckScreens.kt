package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.ui.theme.status

// The recheck queue as a stateless screen (State in, Intents out) and the thin host that makes the store and collects it. The first screen built to the MVI layout in CLAUDE.md.

@Composable
private fun ResultsTile(label: String, value: String, modifier: Modifier, warn: Boolean = false) {
    AppCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = if (warn) MaterialTheme.status.warn else MaterialTheme.colorScheme.onSurface)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---- Rechecks ------------------------------------------------------------------------------------------------------------

@Composable
fun FacultyRecheckHost(api: SchoolApi, canChangeRules: Boolean, onBack: () -> Unit) {
    val store = rememberScreenStore("rechecks") { scope ->
        val repository = FacultyRecheckServerRepository(api)
        FacultyRecheckStore(LoadRechecks(repository), AnswerRecheck(repository), ChangeRecheckRules(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(FacultyRecheckIntent.Start) }
    FacultyRecheckScreen(state, canChangeRules, store::onIntent, onBack)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FacultyRecheckScreen(state: FacultyRecheckState, canChangeRules: Boolean, onIntent: (FacultyRecheckIntent) -> Unit, onBack: () -> Unit) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = { OpticTopBar("Recheck requests", subtitle = "Students asking for a score to be looked at again", onBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.message?.let { Text(it, color = MaterialTheme.status.good, fontWeight = FontWeight.SemiBold) }
            val queue = state.queue
            if (queue == null && state.problem == null) Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (queue != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ResultsTile("Waiting", "${queue.counts.open}", Modifier.weight(1f), warn = queue.counts.open > 0)
                    ResultsTile("Answered", "${queue.counts.resolved}", Modifier.weight(1f))
                    ResultsTile("Declined", "${queue.counts.declined}", Modifier.weight(1f))
                }
                if (canChangeRules) state.rules?.let { rules -> RulesCard(rules, state.working, onIntent) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(state.filter == null, { onIntent(FacultyRecheckIntent.Filter(null)) }, label = { Text("All") }, colors = brandChipColors())
                    for (status in RecheckStatus.entries) FilterChip(state.filter == status, { onIntent(FacultyRecheckIntent.Filter(status)) }, label = { Text(status.label) }, colors = brandChipColors())
                }
                if (state.requests.isEmpty()) Text("Nothing here. Students ask from their page once the school turns rechecks on.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                for (request in state.requests) RecheckCard(request, state.working, onIntent)
            }
        }
    }
    state.dialog?.let { dialog ->
        NoteDialog(
            "${dialog.answer.label} · ${dialog.request.student.name}", dialog.note, dialog.answer.needsNote, dialog.canConfirm, state.working,
            { onIntent(FacultyRecheckIntent.ChangeNote(it)) }, { onIntent(FacultyRecheckIntent.Confirm) }, { onIntent(FacultyRecheckIntent.Cancel) },
        ) { if (dialog.answer == RecheckAnswer.ScoreChanged) FixItems(dialog) { item, letter -> onIntent(FacultyRecheckIntent.Fix(item, letter)) } }
    }
}

@Composable
private fun RulesCard(rules: RecheckRules, working: Boolean, onIntent: (FacultyRecheckIntent) -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Rules for students", fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Ask within ${rules.windowDays} ${if (rules.windowDays == 1) "day" else "days"} of release")
                Row {
                    TextButton({ onIntent(FacultyRecheckIntent.ChangeRules(rules.copy(windowDays = (rules.windowDays - 1).coerceAtLeast(1)))) }, enabled = !working && rules.windowDays > 1) { Text("−") }
                    TextButton({ onIntent(FacultyRecheckIntent.ChangeRules(rules.copy(windowDays = (rules.windowDays + 1).coerceAtMost(60)))) }, enabled = !working && rules.windowDays < 60) { Text("+") }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("${rules.maxOpen} waiting at a time per student")
                Row {
                    TextButton({ onIntent(FacultyRecheckIntent.ChangeRules(rules.copy(maxOpen = (rules.maxOpen - 1).coerceAtLeast(1)))) }, enabled = !working && rules.maxOpen > 1) { Text("−") }
                    TextButton({ onIntent(FacultyRecheckIntent.ChangeRules(rules.copy(maxOpen = (rules.maxOpen + 1).coerceAtMost(10)))) }, enabled = !working && rules.maxOpen < 10) { Text("+") }
                }
            }
        }
    }
}

@Composable
private fun RecheckCard(request: RecheckItem, working: Boolean, onIntent: (FacultyRecheckIntent) -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(request.student.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(request.answerLine ?: request.recheckStatus.label, fontWeight = FontWeight.SemiBold, color = if (request.recheckStatus == RecheckStatus.Open) MaterialTheme.status.warn else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("${request.exam} · ${request.subject} · ${request.schoolClass.name} · ${request.score} of ${request.total}", style = MaterialTheme.typography.bodySmall)
            if (request.items.isNotEmpty()) Text(
                request.items.joinToString("\n") { "Item ${it.item}: scanned ${it.read.display()} · key ${it.key.ifEmpty { "–" }}" + if (it.matches) " (already counted right)" else "" },
                style = MaterialTheme.typography.bodySmall,
            )
            if (request.reason.isNotBlank()) Text("“${request.reason}”")
            request.decisionNote?.let { Text("Answer: “$it”", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (request.recheckStatus == RecheckStatus.Open) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (answer in RecheckAnswer.entries) OutlinedButton({ onIntent(FacultyRecheckIntent.Ask(request, answer)) }, enabled = !working) { Text(answer.label) }
                }
            }
        }
    }
}

// ---- Shared --------------------------------------------------------------------------------------------------------------

/** The box that asks for a note (required or not) before an action is done. */
@Composable
private fun NoteDialog(
    title: String, note: String, required: Boolean, canConfirm: Boolean, working: Boolean, onNote: (String) -> Unit, onConfirm: () -> Unit, onCancel: () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                extra()
                OutlinedTextField(note, onNote, label = { Text(if (required) "Why (they will read this)" else "A note (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            }
        },
        confirmButton = { Button(onConfirm, enabled = canConfirm && !working) { Text(if (working) "Working…" else "Confirm") } },
        dismissButton = { TextButton(onCancel) { Text("Cancel") } },
    )
}

/** What the scanner read, in words a teacher expects: a letter, "no answer" or "more than one". */
private fun String.display(): String = when (this) { "_" -> "no answer"; "*" -> "more than one"; "" -> "–"; else -> this }

/** For each item the student disputes: the letters to choose the right answer from. Choosing what was scanned leaves the item as it is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FixItems(dialog: FacultyRecheckDialog, onFix: (item: Int, letter: String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Set each item the student is right about to its correct answer.", style = MaterialTheme.typography.bodySmall)
        for (disputed in dialog.request.items) {
            val chosen = dialog.fixes[disputed.item] ?: disputed.read
            Text("Item ${disputed.item}: scanned ${disputed.read.display()} · key ${disputed.key.ifEmpty { "–" }}", fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (letter in dialog.request.letters) FilterChip(chosen == letter, { onFix(disputed.item, letter) }, label = { Text(letter) }, colors = brandChipColors())
                FilterChip(chosen == "_", { onFix(disputed.item, "_") }, label = { Text("No answer") }, colors = brandChipColors())
            }
        }
    }
}
