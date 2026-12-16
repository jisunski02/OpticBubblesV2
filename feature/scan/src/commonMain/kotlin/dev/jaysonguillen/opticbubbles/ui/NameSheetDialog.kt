package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.Scoring

/**
 * Shown over the camera the moment a sheet is taken: the photo of the name written on it, the class list to pick from,
 * and the score. Choosing a student is what saves the sheet, so each one is named while the paper is still in hand.
 * Its store starts fresh each time the dialog appears, so it is kept with a plain remember, not for the back stack.
 */
@Composable
fun NameSheetHost(
    repo: Repository,
    classId: Long,
    key: AnswerKey,
    capture: ScanCapture,
    scanNo: Int,
    onChosen: (studentId: Long?, who: String) -> Unit,
    onRescan: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val fromFiles = LocalScanFromFiles.current
    val store = remember(classId, key.id) {
        val repository = SheetAssignDataRepository(repo)
        NameSheetStore(classId, ObserveSheetAssignStudents(repository), ObserveSheetAssignResults(repository), AddSheetStudent(repository), coroutineScope, key.id, fromFiles)
    }
    val state by store.state.collectAsState()
    val currentOnChosen by rememberUpdatedState(onChosen)
    LaunchedEffect(store) { store.onIntent(NameSheetIntent.Start) }
    LaunchedEffect(store) {
        store.effects.collect { effect ->
            when (effect) {
                is NameSheetEffect.Chosen -> currentOnChosen(effect.studentId, effect.name)
            }
        }
    }
    NameSheetDialog(state, store::onIntent, key, capture, scanNo, onNameLater = { onChosen(null, "Sheet #$scanNo") }, onRescan = onRescan)
}

/** The stateless dialog: the class list and who already has a score come from [state]. */
@Composable
fun NameSheetDialog(
    state: NameSheetState,
    onIntent: (NameSheetIntent) -> Unit,
    key: AnswerKey,
    capture: ScanCapture,
    scanNo: Int,
    onNameLater: () -> Unit,
    onRescan: () -> Unit,
) {
    val existing = remember(state.results, key.id) { latestScores(state.results, key.id) }
    val score = remember(capture) { Scoring.score(key, capture.answers) }
    val photo = remember(capture) { capture.nameImage?.let(::decodeImage) }

    StudentPickerDialog(
        students = state.students,
        existing = existing,
        onPick = { onIntent(NameSheetIntent.Pick(it)) },
        onAddNew = { name -> onIntent(NameSheetIntent.AddNew(name)) },
        onDismiss = onRescan,
        dismissLabel = "Rescan",
        skipLabel = "Name later",
        onSkip = onNameLater,
        dismissOnClickOutside = false,
        header = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Sheet #$scanNo", style = MaterialTheme.typography.titleSmall)
                    InfoPill("${score.correct} of ${score.total}")
                    PassPill(score.correct, score.total, key.effectivePassingMark)
                }
                state.problem?.let { problem -> Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
                ) {
                    if (photo != null) {
                        Image(photo, "The name written on the sheet", contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
                    } else {
                        Text("No name photo for this sheet", Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium, color = Color(0xFF6B6F85))
                    }
                }
            }
        },
    )
}
