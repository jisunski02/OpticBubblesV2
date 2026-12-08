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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Scoring
import dev.jaysonguillen.opticbubbles.data.Student
import dev.jaysonguillen.opticbubbles.ui.theme.status
import kotlinx.coroutines.flow.first

/** Shows the score for a scan and lets the teacher fix any item the camera got wrong before saving. */
@Composable
fun ReviewScreen(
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
    val detected = capture.answers
    val student by produceState<Student?>(null, studentId) { value = repo.student(studentId).first() }
    val key by produceState<AnswerKey?>(null, keyId) { value = repo.key(keyId).first() }
    val k = key
    val s = student
    // Starts as exactly what the camera saw; the teacher can correct an item in the Item list, and the score follows.
    var answers by remember(capture) { mutableStateOf(detected) }
    val mayCorrect = allowed(Capabilities.CORRECT_SCORES)
    val edited = remember(answers) { detected.indices.count { answers[it] != detected[it] } }
    var fullSheet by remember { mutableStateOf(false) }
    // The marked sheet is the default way to read a scan; the item-by-item list is still there under the other chip.
    var asSheet by remember { mutableStateOf(true) }
    if (fullSheet && k != null) {
        MarkedSheetFullScreen("${s?.name.orEmpty()} · ${k.name}", k, answers, s?.name, onBack = { fullSheet = false }, doubtful = capture.doubtful)
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("Review scan", subtitle = s?.let { "${it.name} · ${k?.name.orEmpty()}" }, onBack = onBack) },
        bottomBar = {
            if (k != null && s != null) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onRescan, modifier = Modifier.height(52.dp)) {
                            Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Rescan")
                        }
                        Button(
                            onClick = {
                                // A sheet that can't be drawn on still saves its score.
                                val image = runCatching { annotator.annotate(k, answers, capture.pages, capture.doubtful) }.getOrNull()
                                repo.saveResult(classId, s.id, k, answers, image, capture.nameImage)
                                onSaved()
                            },
                            modifier = Modifier.weight(1f).height(52.dp),
                        ) { Text("Save score") }
                    }
                }
            }
        },
    ) { padding ->
        if (k == null || s == null) return@Scaffold
        val score = Scoring.score(k, answers)
        // Rows stay put while being corrected, so the list is fixed from the first reading.
        val toReview = remember(detected) { detected.indices.filter { !k.accepts(it, detected[it]) } }
        var filter by remember { mutableStateOf(0) }
        val matched = remember(detected) { val wrong = toReview.toSet(); detected.indices.filter { it !in wrong } }
        val shown = when (filter) { 1 -> toReview; 2 -> matched; else -> detected.indices.toList() }
        val percent = if (score.total == 0) 0 else score.correct * 100 / score.total
        // A score that reaches the passing mark gets a little celebration.
        val celebrate = score.total > 0 && percent >= k.effectivePassingMark

        Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                AppCard {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(s.name, size = 48.dp)
                        Text(s.name, style = MaterialTheme.typography.titleLarge)
                        ScoreRing(score.correct, score.total, size = 150.dp, stroke = 14.dp, passingMark = k.effectivePassingMark)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("$percent%", style = MaterialTheme.typography.headlineMedium, color = scoreColor(percent / 100f, k.effectivePassingMark))
                            PassPill(score.correct, score.total, k.effectivePassingMark)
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
            if (capture.doubtful.isNotEmpty()) item {
                AppCard(container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f), border = null) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${capture.doubtful.size} item${if (capture.doubtful.size == 1) " was" else "s were"} only lightly or partly shaded",
                                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                "Item${if (capture.doubtful.size == 1) "" else "s"} ${capture.doubtful.sorted().joinToString(", ") { "${it + 1}" }} " +
                                    "${if (capture.doubtful.size == 1) "is" else "are"} boxed in amber on the sheet. The score counts what the scan read; look at the paper, and fix any item in the Item list or rescan if it read wrongly.",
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
                    FilterChip(asSheet, { asSheet = true }, label = { Text("Sheet") }, colors = brandChipColors())
                    FilterChip(!asSheet, { asSheet = false }, label = { Text("Item list") }, colors = brandChipColors())
                }
            }
            if (asSheet) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MarkedSheetPreview(k, answers, s.name, onOpen = { fullSheet = true }, doubtful = capture.doubtful)
                    Text(
                        "Green ✓ is right, red ✗ is wrong, and the right answer is ticked. Tap the sheet to open it full screen. If it looks misread, tap Rescan.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!asSheet) {
            item {
                Column(Modifier.padding(top = 8.dp, start = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("All ${k.spec.questions} items", style = MaterialTheme.typography.titleMedium)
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
                    FilterChip(filter == 0, { filter = 0 }, label = { Text("All ${detected.length}") }, colors = brandChipColors())
                    FilterChip(filter == 1, { filter = 1 }, label = { Text("To check ${toReview.size}") }, colors = brandChipColors())
                    FilterChip(filter == 2, { filter = 2 }, label = { Text("Matched ${detected.length - toReview.size}") }, colors = brandChipColors())
                }
            }
            itemsIndexed(shown, key = { _, i -> i }) { position, i ->
                val now = answers[i]
                val keyLetters = k.accepted(i)
                val state = when {
                    now == ScanResult.BLANK -> ItemState.Blank
                    now == ScanResult.MULTIPLE -> ItemState.Multiple
                    now == ScanResult.PARTIAL -> ItemState.Partial
                    k.accepts(i, now) -> ItemState.Correct
                    else -> ItemState.Wrong
                }
                val good = MaterialTheme.status.good
                val bad = MaterialTheme.colorScheme.error
                AppCard(Modifier.fillMaxWidth().animateItem(fadeInSpec = null, fadeOutSpec = null)) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("${i + 1}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                            when (state) {
                                ItemState.Correct -> GoodPill("Correct", Icons.Rounded.Check)
                                ItemState.Wrong -> Pill("Wrong", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Rounded.Close)
                                ItemState.Blank -> InfoPill("Blank")
                                ItemState.Multiple -> WarnPill("2+ shaded")
                                ItemState.Partial -> WarnPill("Partly shaded")
                            }
                            if (i in capture.doubtful && state != ItemState.Partial) WarnPill("Look closer")
                            if (now != detected[i]) InfoPill("Edited")
                            Text("Key: ${keyLetters.toList().joinToString(" or ")}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            for (letter in k.spec.choiceLetters) {
                                val isKey = letter in keyLetters
                                LetterBubble(
                                    letter.toString(),
                                    selected = now == letter,
                                    // Tap a letter to set the answer; tap the chosen one again to mark the item blank.
                                    onClick = { answers = answers.replaceRange(i, i + 1, (if (now == letter) ScanResult.BLANK else letter).toString()) },
                                    enabled = mayCorrect,
                                    size = 34.dp,
                                    selectedColor = if (isKey) good else if (state == ItemState.Wrong) bad else MaterialTheme.colorScheme.primary,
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

private enum class ItemState { Correct, Wrong, Blank, Multiple, Partial }
