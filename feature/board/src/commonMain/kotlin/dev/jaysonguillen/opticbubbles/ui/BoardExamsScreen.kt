package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.jaysonguillen.opticbubbles.data.BoardGrading
import dev.jaysonguillen.opticbubbles.data.BoardSummary
import dev.jaysonguillen.opticbubbles.ui.theme.BoardGradient
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.KIND_BOARD
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.SubjectSummary

/** Makes the Board exams store and collects it; the screen itself is stateless. */
@Composable
fun BoardExamsHost(repo: Repository, onOpen: (SubjectSummary) -> Unit, onNew: () -> Unit, onBack: () -> Unit) {
    val store = rememberScreenStore("boardExams") { scope ->
        val repository = BoardExamsDatabaseRepository(repo)
        BoardExamsStore(ObserveBoardExams(repository), ObserveBoardExamSummary(repository), RenameBoardExam(repository), DeleteBoardExam(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(BoardExamsIntent.Start) }
    BoardExamsScreen(state, store::onIntent, onOpen, onNew, onBack)
}

/** The Board exams area: licensure-style and aptitude exams with several parts, passed on a general average and a minimum per part. */
@Composable
fun BoardExamsScreen(state: BoardExamsState, onIntent: (BoardExamsIntent) -> Unit, onOpen: (SubjectSummary) -> Unit, onNew: () -> Unit, onBack: () -> Unit) {
    val exams = state.exams
    // Shared by every card, so the rings sweep in once when the screen opens and not again as cards scroll past.
    val ringProgress by animatedFraction(1f, millis = 1000)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("Board exams", subtitle = "Exams with several parts, passed on a general average", onBack = onBack, brush = BoardGradient) },
        floatingActionButton = { if (!exams.isNullOrEmpty()) PrimaryFab("New board exam", Icons.Rounded.Add, true, onClick = onNew) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 20.dp, bottom = padding.calculateBottomPadding() + 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (exams != null && exams.isEmpty()) item {
                EmptyState(
                    Icons.Rounded.WorkspacePremium, "No board exams yet",
                    "Set up a mock board or aptitude exam: its parts (subjects) and the rule to pass, such as a 75% general average with no part below 50%. Then scan every part for each examinee and see who passed.",
                    action = { Button(onClick = onNew) { Text("Set up a board exam") } },
                )
            }
            items(exams.orEmpty(), key = { it.id }) { exam ->
                BoardExamCard(
                    exam, state.summaries[exam.id], ringProgress, Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                    onOpen = { onOpen(exam) }, onRename = { onIntent(BoardExamsIntent.AskRename(exam)) }, onDelete = { onIntent(BoardExamsIntent.AskDelete(exam)) },
                )
            }
        }
    }

    state.renaming?.let { exam ->
        NameDialog("Rename board exam", exam.name, label = "Board exam name", onConfirm = { onIntent(BoardExamsIntent.ConfirmRename(it)) }, onDismiss = { onIntent(BoardExamsIntent.Dismiss) })
    }
    state.deleting?.let { exam ->
        ConfirmDialog(
            boardExamDeleteWarning(exam),
            title = "Delete \"${exam.name}\"?",
            onConfirm = { onIntent(BoardExamsIntent.ConfirmDelete) },
            onDismiss = { onIntent(BoardExamsIntent.Dismiss) },
        )
    }
}

/** One board exam: a coloured banner with its name and rule, a ring with the pass rate, its parts as a colour bar, and quick counts. */
@Composable
private fun BoardExamCard(
    exam: SubjectSummary, summary: BoardSummary?, ringProgress: Float, modifier: Modifier,
    onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit,
) {
    val color = presetColor(exam.name)
    AppCard(modifier.fillMaxWidth(), onClick = onOpen) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(color, color.copy(alpha = 0.72f)))).padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(exam.name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${exam.keys} part${if (exam.keys == 1) "" else "s"} · ${exam.classes} batch${if (exam.classes == 1) "" else "es"}",
                        style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f),
                    )
                }
                RowMenu(onRename = onRename, onDelete = onDelete, tint = Color.White)
            }
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val rate = summary?.passRate
                PassRateRing(
                    passed = summary?.passed ?: 0,
                    failed = (summary?.complete ?: 0) - (summary?.passed ?: 0),
                    incomplete = summary?.incomplete ?: 0,
                    centerText = boardPassRateLabel(rate),
                    caption = if (rate == null) "no results" else "passed",
                    progress = ringProgress, size = 84.dp, stroke = 9.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (summary != null && summary.parts.isNotEmpty()) {
                        WeightBar(summary.parts.map { it.part.name to it.part.weight }, null, {}, height = 10.dp, interactive = false)
                        Text(
                            summary.parts.joinToString(" · ") { it.part.name }, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        InfoPill("${exam.students} examinee${if (exam.students == 1) "" else "s"}")
                        if (summary != null && summary.examinees > 0) GoodPill("${summary.complete} complete")
                    }
                    if (summary != null && summary.examinees > 0) {
                        LinearProgressIndicator(
                            progress = { summary.complete.toFloat() / summary.examinees * ringProgress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = color, trackColor = MaterialTheme.colorScheme.surfaceContainerHigh, drawStopIndicator = {},
                        )
                    }
                }
            }
        }
    }
}
