package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.ui.theme.BrandGradient

/** Makes the Check exams store (kept while the scanner is on top) and collects it. [onStart] gets a null student for a whole-class batch. */
@Composable
fun CheckExamsHost(
    repo: Repository,
    /** The class to start with (opened from a class screen), or null to choose. */
    startClassId: Long?,
    onStart: (subjectId: Long, classId: Long, studentId: Long?, keyId: Long) -> Unit,
    onBack: () -> Unit,
    /** A line to show once, such as "3 scores saved" after a batch. */
    message: String? = null,
    onMessageShown: () -> Unit = {},
) {
    val store = rememberScreenStore("checkExams") { scope ->
        val repository = CheckExamsDataRepository(repo)
        CheckExamsStore(ObserveCheckExamsClasses(repository), ObserveCheckExamsStudents(repository), ObserveCheckExamsKeys(repository), ObserveCheckExamsResults(repository), scope)
    }
    val state by store.state.collectAsState()
    val currentOnStart by rememberUpdatedState(onStart)
    LaunchedEffect(store, startClassId) {
        store.onIntent(CheckExamsIntent.Start)
        startClassId?.let { store.onIntent(CheckExamsIntent.StartWith(it)) }
    }
    LaunchedEffect(store) {
        store.effects.collect { effect ->
            when (effect) {
                is CheckExamsEffect.Started -> currentOnStart(effect.subjectId, effect.classId, effect.studentId, effect.keyId)
            }
        }
    }
    CheckExamsScreen(state, store::onIntent, onBack, message, onMessageShown)
}

/**
 * One page for checking exams: 1 Class, 2 Exam, 3 Who. Each step appears when the one before it is chosen, and the big button at the bottom says what happens
 * next ("Scan sheets" on a phone, "Upload pictures" on the desktop) and what is still missing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckExamsScreen(state: CheckExamsState, onIntent: (CheckExamsIntent) -> Unit, onBack: () -> Unit, message: String? = null, onMessageShown: () -> Unit = {}) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) { if (message != null) { snackbar.showSnackbar(message); onMessageShown() } }
    val fromFiles = LocalScanFromFiles.current
    val verb = if (fromFiles) "Upload" else "Scan"
    val scanSwitchedOff = !allowed(Capabilities.SCAN_SHEETS)
    val scheme = MaterialTheme.colorScheme
    val chosenClass = state.chosenClass

    Scaffold(
        containerColor = scheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Surface(color = scheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                Column(Modifier.navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val taken = state.studentScore
                    val note = when {
                        scanSwitchedOff -> "Scanning is turned off for your account by your school."
                        state.step == CheckExamsStep.AlreadyTaken && taken != null ->
                            scanTakenLine(state.students.firstOrNull { it.id == state.studentId }?.name.orEmpty(), taken, fromFiles)
                        else -> null
                    }
                    if (note != null) Text(note, Modifier.testTag("check-exams-note"), style = MaterialTheme.typography.bodyMedium, color = scheme.error)
                    else if (state.step == CheckExamsStep.Ready && chosenClass != null) {
                        Text(
                            listOfNotNull(chosenClass.subjectName, chosenClass.className, state.chosenKey?.name, if (state.wholeClass) "whole class" else state.students.firstOrNull { it.id == state.studentId }?.name).joinToString(" · "),
                            Modifier.testTag("check-exams-summary"), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        enabled = state.step == CheckExamsStep.Ready && !scanSwitchedOff,
                        onClick = { onIntent(CheckExamsIntent.Begin) },
                        modifier = Modifier.fillMaxWidth().height(56.dp).testTag("check-exams-go"),
                    ) {
                        Icon(if (scanSwitchedOff) Icons.Rounded.Lock else scanIcon(), null, Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            when (state.step) {
                                CheckExamsStep.PickClass -> "Choose a class first"
                                CheckExamsStep.PickKey -> "Now choose the exam"
                                CheckExamsStep.PickStudent -> "Choose a student"
                                CheckExamsStep.AlreadyTaken -> "Choose another student"
                                CheckExamsStep.Ready -> if (fromFiles) "Upload pictures" else "Open camera and scan"
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)).background(BrandGradient)
                        .windowInsetsPadding(WindowInsets.statusBars).padding(start = 8.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IconButton(onClick = onBack, Modifier.testTag("check-exams-back")) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }
                    Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(scanIcon(), null, Modifier.size(30.dp), tint = Color.White)
                            Text("Check exams", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        }
                        Text(
                            if (fromFiles) "Upload pictures of answer sheets and get the scores." else "Scan answer sheets with the camera and get the scores.",
                            style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                }
            }

            // 1 · Class
            item { StepTitle(1, "Which class?", done = chosenClass != null, modifier = Modifier.padding(horizontal = 16.dp)) }
            if (state.loaded && state.classes.isEmpty()) item {
                EmptyState(Icons.Rounded.Groups, "No classes yet", "When your school gives you a class, or you add one, it shows up here.", Modifier.padding(horizontal = 16.dp).fillMaxWidth())
            } else item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((subjectName, classes) in state.classes.groupBy { it.subjectName }) {
                        Text(subjectName, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (schoolClass in classes) {
                                FilterChip(
                                    selected = state.classId == schoolClass.classId,
                                    onClick = { onIntent(CheckExamsIntent.PickClass(schoolClass.classId)) },
                                    label = { Text(schoolClass.className, style = MaterialTheme.typography.titleSmall) },
                                    modifier = Modifier.testTag("check-class:${schoolClass.classId}"),
                                )
                            }
                        }
                    }
                }
            }

            // 2 · Exam
            if (chosenClass != null) {
                item { StepTitle(2, "Which exam?", done = state.keyId != null, modifier = Modifier.padding(horizontal = 16.dp)) }
                if (state.keys.isEmpty()) item {
                    EmptyState(Icons.Rounded.Checklist, "No answer keys yet", "Create an answer key for ${chosenClass.subjectName} first.", Modifier.padding(horizontal = 16.dp).fillMaxWidth())
                }
                items(state.keys, key = { "k${it.id}" }) { answerKey ->
                    val progress = checkExamsProgress(state.results, state.students, answerKey.id)
                    ChoiceTile(
                        selected = state.keyId == answerKey.id, enabled = answerKey.isComplete, onClick = { onIntent(CheckExamsIntent.PickKey(answerKey.id)) },
                        modifier = Modifier.padding(horizontal = 16.dp).testTag("check-key:${answerKey.id}"),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(answerKey.name, style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                InfoPill(answerKey.spec.summary)
                                if (!answerKey.isComplete) WarnPill("Finish the answers first") else Text(progress.line, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                            }
                            if (answerKey.isComplete && progress.students > 0) LinearProgressIndicator(progress = { progress.fraction }, Modifier.fillMaxWidth().height(4.dp).clip(CircleShape))
                        }
                    }
                }
            }

            // 3 · Who
            if (chosenClass != null && state.keyId != null) {
                item { StepTitle(3, "Whose sheets?", done = state.step == CheckExamsStep.Ready, modifier = Modifier.padding(horizontal = 16.dp)) }
                item {
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ScopeTile(Icons.Rounded.Groups, "Whole class", "Any order, name each after", state.wholeClass, Modifier.weight(1f).testTag("check-whole")) { onIntent(CheckExamsIntent.PickWholeClass) }
                        ScopeTile(Icons.Rounded.Person, "One student", "Pick, $verb once, review", !state.wholeClass, Modifier.weight(1f).testTag("check-one")) { onIntent(CheckExamsIntent.PickOneStudent) }
                    }
                }
                if (!state.wholeClass) {
                    if (state.students.isEmpty()) item {
                        EmptyState(Icons.Rounded.Groups, "No students yet", "This class has no students. Check a whole class instead.", Modifier.padding(horizontal = 16.dp).fillMaxWidth())
                    }
                    items(state.students, key = { "s${it.id}" }) { student ->
                        val had = state.keyId?.let { latestScores(state.results, it)[student.id] }
                        ChoiceTile(
                            selected = state.studentId == student.id, onClick = { onIntent(CheckExamsIntent.PickStudent(student.id)) },
                            modifier = Modifier.padding(horizontal = 16.dp).testTag("check-student:${student.id}"),
                        ) {
                            Avatar(student.name, size = 40.dp)
                            Column(Modifier.weight(1f)) {
                                Text(student.name, style = MaterialTheme.typography.titleMedium)
                                if (had != null) Text(scanTakenBadge(had, fromFiles), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "1  Which class?" with a number that turns into a tick once the choice is made. */
@Composable
private fun StepTitle(number: Int, title: String, done: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = CircleShape, color = if (done) scheme.primary else scheme.primaryContainer, modifier = Modifier.size(28.dp)) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (done) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = scheme.onPrimary)
                else Text("$number", style = MaterialTheme.typography.labelLarge, color = scheme.onPrimaryContainer)
            }
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ScopeTile(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, line: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    AppCard(
        modifier, onClick = onClick,
        container = if (selected) scheme.primaryContainer.copy(alpha = 0.5f) else scheme.surfaceContainerLowest,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, tint = scheme.primary)
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(line, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ChoiceTile(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    AppCard(
        modifier.fillMaxWidth(),
        onClick = if (enabled) onClick else null,
        container = if (selected) scheme.primaryContainer.copy(alpha = 0.5f) else scheme.surfaceContainerLowest,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            content()
            Icon(
                if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                tint = if (selected) scheme.primary else scheme.outline.copy(alpha = if (enabled) 1f else 0.4f),
            )
        }
    }
}
