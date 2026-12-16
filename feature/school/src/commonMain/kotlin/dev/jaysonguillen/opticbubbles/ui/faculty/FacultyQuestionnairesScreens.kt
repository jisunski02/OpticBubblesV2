package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.ui.theme.status

/**
 * The teacher's library of questionnaires, one per answer key, grouped by subject. Built the MVI way: [FacultyQuestionnairesHost] makes the store and collects its state,
 * [FacultyQuestionnairesScreen] is stateless (State in, Intents out). Going to the editor is navigation, so it is a callback and not an Intent.
 */
@Composable
fun FacultyQuestionnairesHost(api: SchoolApi, onOpenQuestionnaire: (keyId: String, keyName: String) -> Unit, onBack: () -> Unit) {
    val store = rememberScreenStore("facultyQuestionnaires") { scope ->
        val repository = FacultyQuestionnairesServerRepository(api)
        FacultyQuestionnairesStore(LoadFacultyQuestionnairesLibrary(repository), ReadFacultyQuestionnairesProgress(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(FacultyQuestionnairesIntent.Start) }
    FacultyQuestionnairesScreen(state, store::onIntent, onOpenQuestionnaire, onBack)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FacultyQuestionnairesScreen(
    state: FacultyQuestionnairesState, onIntent: (FacultyQuestionnairesIntent) -> Unit, onOpenQuestionnaire: (keyId: String, keyName: String) -> Unit, onBack: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("Questionnaires", subtitle = "The questions of your answer keys", onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val counts = state.counts
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(FACULTY_QUESTIONNAIRES_INTRO, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        InfoPill("${counts.keys} keys")
                        GoodPill("${counts.ready} ready")
                        WarnPill("${counts.toFinish} to finish")
                    }
                }
            }
            state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            OutlinedTextField(
                state.search, { onIntent(FacultyQuestionnairesIntent.Search(it)) }, label = { Text("Search subject or key") }, singleLine = true,
                shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().testTag("qlib:search"),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (option in FacultyQuestionnairesFilter.entries) FilterChip(
                    state.filter == option, { onIntent(FacultyQuestionnairesIntent.PickFilter(option)) }, label = { Text(option.label) }, colors = brandChipColors(),
                    modifier = Modifier.testTag("qlib:filter:${option.name}"),
                )
            }
            if (state.loading && !state.loaded && state.problem == null) Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.loaded && state.keys.isEmpty()) Text(FACULTY_QUESTIONNAIRES_EMPTY, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else if (state.loaded && state.groups.isEmpty()) Text("No answer keys match.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (group in state.groups) {
                val open = state.isOpen(group.subject.id)
                Row(
                    Modifier.fillMaxWidth().clickable { onIntent(FacultyQuestionnairesIntent.ToggleSubject(group.subject.id)) }.padding(vertical = 6.dp).testTag("qlib:subject:${group.subject.id}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(if (open) "▾" else "▸", color = MaterialTheme.colorScheme.primary)
                    Text(group.subject.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    InfoPill("${group.keys.size}")
                }
                if (open) for (key in group.keys) FacultyQuestionnairesKeyCard(key, onIntent, onOpenQuestionnaire)
            }
        }
    }
}

/** One answer key: its name and size, how much of its questionnaire is written, whether it is ready, and the button that opens the editor. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FacultyQuestionnairesKeyCard(key: FacultyQuestionnairesKey, onIntent: (FacultyQuestionnairesIntent) -> Unit, onOpenQuestionnaire: (String, String) -> Unit) {
    AppCard(Modifier.fillMaxWidth().testTag("qlib:key:${key.id}")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            FacultyQuestionnairesRing(facultyQuestionnairesFraction(key), if (key.ready) MaterialTheme.status.good else MaterialTheme.status.warn)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(key.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(facultyQuestionnairesSizeLine(key), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(
                        facultyQuestionnairesProgressLine(key), style = MaterialTheme.typography.bodySmall,
                        color = if (key.unreadable) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (key.ready) GoodPill("Ready") else if (key.toFinish) WarnPill("To finish")
                    if (key.unreadable) TextButton(onClick = { onIntent(FacultyQuestionnairesIntent.Retry(key.id)) }, modifier = Modifier.testTag("qlib:key:${key.id}:retry")) { Text("Try again") }
                }
                val label = facultyQuestionnairesActionLabel(key)
                val open = { onOpenQuestionnaire(key.id, key.name) }
                if (key.ready) OutlinedButton(onClick = open, modifier = Modifier.testTag("qlib:key:${key.id}:open")) { Text(label) }
                else Button(onClick = open, modifier = Modifier.testTag("qlib:key:${key.id}:open")) { Text(label) }
            }
        }
    }
}

/** A ring that fills as the questionnaire is written. */
@Composable
private fun FacultyQuestionnairesRing(fraction: Float, color: Color) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val strokeWidth = 5.dp.toPx()
            val inset = strokeWidth / 2
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(strokeWidth))
            if (fraction > 0f) drawArc(color, -90f, 360f * fraction, false, Offset(inset, inset), arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Round))
        }
        Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}
