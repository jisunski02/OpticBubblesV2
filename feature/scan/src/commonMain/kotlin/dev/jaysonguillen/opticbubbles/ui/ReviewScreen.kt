package dev.jaysonguillen.opticbubbles.ui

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.ui.theme.status

/** Makes the review store and collects it; the screen itself is stateless. The store keeps the corrections while another screen is on top. */
@Composable
fun ScanReviewHost(
    repo: Repository,
    classId: Long,
    studentId: Long,
    keyId: Long,
    capture: ScanCapture,
    annotator: ResultAnnotator,
    onSaved: () -> Unit,
    onRescan: () -> Unit,
    onBack: () -> Unit,
) {
    val fromFiles = LocalScanFromFiles.current
    // The capture is part of the key so a rescan, which is a new reading, never inherits the old corrections.
    val store = rememberScreenStore("scanReview-$classId-$studentId-$keyId-${capture.hashCode()}") { scope ->
        val repository = ScanReviewDataRepository(repo)
        ScanReviewStore(classId, studentId, keyId, capture, LoadScanReviewStudent(repository), LoadScanReviewKey(repository), SaveScanScore(repository, annotator, fromFiles), scope)
    }
    val state by store.state.collectAsState()
    val currentOnSaved by rememberUpdatedState(onSaved)
    LaunchedEffect(store) { store.onIntent(ScanReviewIntent.Start) }
    LaunchedEffect(store) {
        store.effects.collect { effect ->
            when (effect) {
                ScanReviewEffect.Saved -> currentOnSaved()
            }
        }
    }
    ScanReviewScreen(state, store::onIntent, onRescan, onBack)
}

/** Shows the score for a scan and lets the teacher fix any item the camera got wrong before saving. */
@Composable
fun ScanReviewScreen(state: ScanReviewState, onIntent: (ScanReviewIntent) -> Unit, onRescan: () -> Unit, onBack: () -> Unit) {
    val detected = state.detected
    val answers = state.answers
    val answerKey = state.key
    val student = state.student
    val mayCorrect = allowed(Capabilities.CORRECT_SCORES)
    val edited = state.edited
    if (state.fullSheet && answerKey != null) {
        MarkedSheetFullScreen("${student?.name.orEmpty()} · ${answerKey.name}", answerKey, answers, student?.name, onBack = { onIntent(ScanReviewIntent.ShowFullSheet(false)) }, doubtful = state.doubtful)
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("Review scan", subtitle = student?.let { "${it.name} · ${answerKey?.name.orEmpty()}" }, onBack = onBack) },
        bottomBar = {
            if (answerKey != null && student != null) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onRescan, modifier = Modifier.height(52.dp)) {
                            Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Rescan")
                        }
                        Button(
                            onClick = { onIntent(ScanReviewIntent.Save) },
                            modifier = Modifier.weight(1f).height(52.dp),
                        ) { Text("Save score") }
                    }
                }
            }
        },
    ) { padding ->
        if (answerKey == null || student == null) return@Scaffold
        val score = state.score ?: return@Scaffold
        // Rows stay put while being corrected, so the list is fixed from the first reading.
        val toReview = state.toCheck
        val filter = state.filter
        val shown = state.shownItems
        val percent = if (score.total == 0) 0 else score.correct * 100 / score.total
        // A score that reaches the passing mark gets a little celebration.
        val celebrate = score.total > 0 && percent >= answerKey.effectivePassingMark

        Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            state.problem?.let { problem -> item { Text(problem, color = MaterialTheme.colorScheme.error) } }
            item {
                AppCard {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(student.name, size = 48.dp)
                        Text(student.name, style = MaterialTheme.typography.titleLarge)
                        // How this sheet is being checked: live by the camera or from a picture.
                        ScanSourceChip(state.source)
                        ScoreRing(score.correct, score.total, size = 150.dp, stroke = 14.dp, passingMark = answerKey.effectivePassingMark)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("$percent%", style = MaterialTheme.typography.headlineMedium, color = scoreColor(percent / 100f, answerKey.effectivePassingMark))
                            PassPill(score.correct, score.total, answerKey.effectivePassingMark)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("${score.correct}", "Correct", MaterialTheme.status.good, Modifier.weight(1f))
                            StatTile("${score.wrong}", "Wrong", MaterialTheme.colorScheme.error, Modifier.weight(1f))
                            StatTile("${score.blank}", "Blank", MaterialTheme.colorScheme.outline, Modifier.weight(1f))
                            if (score.multiple > 0) StatTile("${score.multiple}", "2+ shaded", MaterialTheme.status.warn, Modifier.weight(1f))
                        }
                    }
                }
            }
            if (state.doubtful.isNotEmpty()) item {
                AppCard(container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f), border = null) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${state.doubtful.size} item${if (state.doubtful.size == 1) " was" else "s were"} only lightly or partly shaded",
                                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                "Item${if (state.doubtful.size == 1) "" else "s"} ${state.doubtful.sorted().joinToString(", ") { "${it + 1}" }} " +
                                    "${if (state.doubtful.size == 1) "is" else "are"} boxed in amber on the sheet. The score counts what the scan read; look at the paper, and fix any item in the Item list or rescan if it read wrongly.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.9f),
                            )
                        }
                    }
                }
            }
            if (toReview.isEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.status.good)
                        Text("Perfect paper — every answer matches the key.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(state.asSheet, { onIntent(ScanReviewIntent.ChooseView(true)) }, label = { Text("Sheet") }, colors = brandChipColors())
                    FilterChip(!state.asSheet, { onIntent(ScanReviewIntent.ChooseView(false)) }, label = { Text("Item list") }, colors = brandChipColors())
                }
            }
            if (state.asSheet) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MarkedSheetPreview(answerKey, answers, student.name, onOpen = { onIntent(ScanReviewIntent.ShowFullSheet(true)) }, doubtful = state.doubtful)
                    Text(
                        "Green ✓ is right, red ✗ is wrong, and the right answer is ticked. Tap the sheet to open it full screen. If it looks misread, tap Rescan.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!state.asSheet) {
            item {
                Column(Modifier.padding(top = 8.dp, start = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("All ${answerKey.spec.questions} items", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Each item is tagged with what the scan read. Tap a letter to correct an item" +
                            (if (edited > 0) " ($edited edited)" else "") + ", or tap Rescan if the whole sheet looks misread.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                // Membership is fixed at the first reading, so a row doesn't vanish the moment it is corrected.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(filter == ScanReviewFilter.All, { onIntent(ScanReviewIntent.ChooseFilter(ScanReviewFilter.All)) }, label = { Text("All ${detected.length}") }, colors = brandChipColors())
                    FilterChip(filter == ScanReviewFilter.ToCheck, { onIntent(ScanReviewIntent.ChooseFilter(ScanReviewFilter.ToCheck)) }, label = { Text("To check ${toReview.size}") }, colors = brandChipColors())
                    FilterChip(filter == ScanReviewFilter.Matched, { onIntent(ScanReviewIntent.ChooseFilter(ScanReviewFilter.Matched)) }, label = { Text("Matched ${detected.length - toReview.size}") }, colors = brandChipColors())
                }
            }
            itemsIndexed(shown, key = { _, itemIndex -> itemIndex }) { _, itemIndex ->
                val now = answers[itemIndex]
                val keyLetters = answerKey.accepted(itemIndex)
                val itemState = scanReviewItemState(answerKey, answers, itemIndex)
                val good = MaterialTheme.status.good
                val bad = MaterialTheme.colorScheme.error
                AppCard(Modifier.fillMaxWidth().animateItem(fadeInSpec = null, fadeOutSpec = null)) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("${itemIndex + 1}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                            when (itemState) {
                                ScanReviewItemState.Correct -> GoodPill("Correct", Icons.Rounded.Check)
                                ScanReviewItemState.Wrong -> Pill("Wrong", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Rounded.Close)
                                ScanReviewItemState.Blank -> InfoPill("Blank")
                                ScanReviewItemState.Multiple -> WarnPill("2+ shaded")
                                ScanReviewItemState.Partial -> WarnPill("Partly shaded")
                            }
                            if (itemIndex in state.doubtful && itemState != ScanReviewItemState.Partial) WarnPill("Look closer")
                            if (now != detected[itemIndex]) InfoPill("Edited")
                            Text("Key: ${keyLetters.toList().joinToString(" or ")}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            for (letter in answerKey.spec.choiceLetters) {
                                val isKey = letter in keyLetters
                                LetterBubble(
                                    letter.toString(),
                                    selected = now == letter,
                                    // Tap a letter to set the answer; tap the chosen one again to mark the item blank.
                                    onClick = { onIntent(ScanReviewIntent.Correct(itemIndex, letter)) },
                                    enabled = mayCorrect,
                                    size = 34.dp,
                                    selectedColor = if (isKey) good else if (itemState == ScanReviewItemState.Wrong) bad else MaterialTheme.colorScheme.primary,
                                    ringColor = if (isKey && now != letter) good else null,
                                )
                            }
                        }
                    }
                }
            }
            }
        }
        if (celebrate) Confetti(seed = score.correct)
        }
    }
}
