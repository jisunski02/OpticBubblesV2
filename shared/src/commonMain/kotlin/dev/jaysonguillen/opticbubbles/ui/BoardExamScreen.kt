package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.BoardCsv
import dev.jaysonguillen.opticbubbles.data.BoardGrading
import dev.jaysonguillen.opticbubbles.data.BoardPart
import dev.jaysonguillen.opticbubbles.data.BoardRule
import dev.jaysonguillen.opticbubbles.data.BoardStatus
import dev.jaysonguillen.opticbubbles.data.ClassSummary
import dev.jaysonguillen.opticbubbles.data.ExamineeOutcome
import dev.jaysonguillen.opticbubbles.data.MarkSource
import dev.jaysonguillen.opticbubbles.data.PersonName
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.Student
import dev.jaysonguillen.opticbubbles.ui.theme.BoardGradient
import dev.jaysonguillen.opticbubbles.ui.theme.status
import kotlinx.coroutines.launch

private class BoardTab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val BOARD_TABS = listOf(
    BoardTab("Results", Icons.Rounded.WorkspacePremium),
    BoardTab("Parts", Icons.Rounded.Checklist),
    BoardTab("Batches", Icons.Rounded.Groups),
)

@Composable
fun BoardStatusPill(status: BoardStatus) = when (status) {
    BoardStatus.PASSED -> GoodPill("Passed", Icons.Rounded.CheckCircle)
    BoardStatus.FAILED_AVERAGE, BoardStatus.FAILED_PART, BoardStatus.FAILED_BOTH ->
        Pill("Failed", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Rounded.Close)
    BoardStatus.INCOMPLETE -> InfoPill("Incomplete")
}

private enum class ResultFilter(val label: String) { ALL("All"), PASSED("Passed"), FAILED("Failed"), INCOMPLETE("Incomplete") }
private enum class ResultSort(val label: String) { RANK("Rank"), NAME("Name"), BATCH("Batch") }

private fun BoardStatus.matches(f: ResultFilter) = when (f) {
    ResultFilter.ALL -> true
    ResultFilter.PASSED -> this == BoardStatus.PASSED
    ResultFilter.FAILED -> this == BoardStatus.FAILED_AVERAGE || this == BoardStatus.FAILED_PART || this == BoardStatus.FAILED_BOTH
    ResultFilter.INCOMPLETE -> this == BoardStatus.INCOMPLETE
}

/**
 * One board exam: its results (who passed, and why not), its parts and their weights, and its batches of examinees. An
 * examinee passes when the weighted general average reaches the exam's rating and no part is below its minimum.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoardExamScreen(
    repo: Repository,
    subjectId: Long,
    examName: String,
    tab: Int,
    onTab: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenBatch: (ClassSummary) -> Unit,
    onEditPart: (keyId: Long?) -> Unit,
    onPreviewSheet: (AnswerKey) -> Unit,
    onOpenExaminee: (Student) -> Unit,
    transfer: DataTransfer = NoDataTransfer,
) {
    val rule by remember(subjectId) { repo.boardRule(subjectId) }.collectAsState(BoardRule())
    val parts by remember(subjectId) { repo.boardParts(subjectId) }.collectAsState(emptyList())
    val keys by remember(subjectId) { repo.keys(subjectId) }.collectAsState(emptyList())
    val students by remember(subjectId) { repo.studentsOfSubject(subjectId) }.collectAsState(emptyList())
    val batches by remember(subjectId) { repo.classSummaries(subjectId) }.collectAsState(emptyList())
    val results by remember(subjectId) { repo.resultsOfSubject(subjectId) }.collectAsState(emptyList())
    val outcomes = remember(rule, parts, students, batches, results) { BoardGrading.outcomes(rule, parts, students, batches.associate { it.id to it.name }, results) }
    val summary = remember(parts, outcomes) { BoardGrading.summarise(parts, outcomes) }
    val histogram = remember(outcomes) { BoardGrading.histogram(outcomes) }
    val batchStats = remember(outcomes) { BoardGrading.byBatch(outcomes) }
    val ranks = remember(outcomes) { var n = 0; outcomes.associate { o -> o.student.id to (if (o.status != BoardStatus.INCOMPLETE) ++n else null) } }

    // Owned here, not by the cards, so the ring and the bars grow in once when the screen opens and aren't replayed as they scroll past.
    val sweep by animatedFraction(1f, millis = 1100)
    val grow by animatedFraction(1f, millis = 850, delayMillis = 150)

    var editingRule by remember { mutableStateOf(false) }
    var addingBatch by remember { mutableStateOf(false) }
    var renamingBatch by remember { mutableStateOf<ClassSummary?>(null) }
    var deletingBatch by remember { mutableStateOf<ClassSummary?>(null) }
    var deletingPart by remember { mutableStateOf<AnswerKey?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(ResultFilter.ALL) }
    var sort by remember { mutableStateOf(ResultSort.RANK) }
    var band by remember { mutableIntStateOf(-1) }
    var expandedPart by remember { mutableStateOf<Long?>(null) }
    var highlightedPart by remember { mutableStateOf<Int?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    val listStates = List(3) { rememberLazyListState() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    // Where the examinee list starts in the Results list, so a tap on a count can bring it into view.
    val examineesAt = remember { IntArray(1) }
    fun showExaminees() { scope.launch { listStates[0].animateScrollToItem(examineesAt[0]) } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OpticTopBar(
                examName,
                subtitle = "${parts.size} part${if (parts.size == 1) "" else "s"} · ${students.size} examinee${if (students.size == 1) "" else "s"}",
                onBack = onBack,
                brush = BoardGradient,
                actions = {
                    if (transfer.available && tab == 0 && outcomes.isNotEmpty() && parts.isNotEmpty()) {
                        IconButton(onClick = { transfer.shareText(BoardCsv.fileName(examName), "text/csv", BoardCsv.build(parts, outcomes)) }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share the results as a spreadsheet")
                        }
                    }
                },
                below = { PillTabs(BOARD_TABS.map { it.label }, BOARD_TABS.map { it.icon }, tab, onTab) },
            )
        },
        floatingActionButton = {
            when (tab) {
                1 -> PrimaryFab("Add part", Icons.Rounded.Add) { onEditPart(null) }
                2 -> PrimaryFab("Add batch", Icons.Rounded.Add) { addingBatch = true }
                else -> Unit
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val forward = targetState > initialState
                    (slideInHorizontally(tween(320)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(320))) togetherWith
                        (slideOutHorizontally(tween(320)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(160)))
                },
                label = "boardTab",
            ) { t ->
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listStates[t],
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = padding.calculateBottomPadding() + 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (t) {
                        0 -> {
                            var n = 0
                            item { RuleCard(rule, parts) { editingRule = true } }; n++
                            if (parts.isEmpty()) { item { EmptyState(Icons.Rounded.Checklist, "No parts yet", "Add the parts (subjects) of this exam in the Parts tab. Each part has its own answer key.") }; n++ }
                            else if (students.isEmpty()) { item { EmptyState(Icons.Rounded.Groups, "No examinees yet", "Add examinees to a batch in the Batches tab, then scan every part for each of them.") }; n++ }
                            else {
                                item {
                                    HeroCard(summary, rule, sweep, filter) { f -> filter = f; band = -1; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); showExaminees() }
                                }; n++
                                if (summary.complete == 0) { item { HintCard("No complete results yet. An examinee's result comes once every part has been scanned for them.") }; n++ }
                                else {
                                    item {
                                        HistogramCard(histogram, rule.generalAverage, band, grow) { b -> band = b; if (b >= 0) { filter = ResultFilter.ALL; showExaminees() } }
                                    }; n++
                                }
                                item { SectionHeader("By part", "Tap a part for its details") }; n++
                                items(summary.parts, key = { "stat-${it.part.keyId}" }) { stat ->
                                    val index = parts.indexOfFirst { it.keyId == stat.part.keyId }
                                    PartStatCard(
                                        stat, index, expanded = expandedPart == stat.part.keyId, progress = grow,
                                        ratedBy = outcomes.mapNotNull { o -> o.ratings.firstOrNull { it.part.keyId == stat.part.keyId }?.percent?.let { o to it } },
                                        onToggle = { expandedPart = if (expandedPart == stat.part.keyId) null else stat.part.keyId; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                                        onOpenExaminee = { onOpenExaminee(it.student) },
                                    )
                                }; n += summary.parts.size
                                examineesAt[0] = n
                                item {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.weight(1f)) { SectionHeader("Examinees", "${outcomes.size} in this exam · sorted by ${sort.label.lowercase()}") }
                                        Box {
                                            IconButton(onClick = { sortMenu = true }) { Icon(Icons.Rounded.Sort, contentDescription = "Sort the list") }
                                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }, shape = MaterialTheme.shapes.medium) {
                                                ResultSort.entries.forEach { sortOption ->
                                                    DropdownMenuItem(text = { Text(sortOption.label + if (sort == sortOption) "  ✓" else "") }, onClick = { sort = sortOption; sortMenu = false })
                                                }
                                            }
                                        }
                                    }
                                }
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(ResultFilter.entries.toList()) { f ->
                                                val count = outcomes.count { it.status.matches(f) }
                                                FilterChip(filter == f, { filter = f; band = -1 }, label = { Text("${f.label} $count") }, colors = brandChipColors())
                                            }
                                        }
                                        if (band >= 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            InfoPill("Averages ${band * 10}–${if (band == 9) 100 else band * 10 + 9}")
                                            TextButton(onClick = { band = -1 }) { Text("Clear") }
                                        }
                                        if (students.size > 8 || query.isNotEmpty()) OutlinedTextField(
                                            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search ${students.size} examinees") },
                                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } },
                                            shape = CircleShape, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                        )
                                    }
                                }
                                val q = PersonName.identity(query)
                                val shown = outcomes
                                    .filter { it.status.matches(filter) }
                                    .filter { band < 0 || (it.status != BoardStatus.INCOMPLETE && it.average?.let { average -> (average / 10).toInt().coerceIn(0, 9) == band } == true) }
                                    .filter { q.isEmpty() || q in PersonName.identity(it.student.name) || q in it.student.examineeNo.lowercase() }
                                    .let { list ->
                                        when (sort) {
                                            ResultSort.RANK -> list
                                            ResultSort.NAME -> list.sortedBy { it.student.name.lowercase() }
                                            ResultSort.BATCH -> list.sortedWith(compareBy({ it.className.lowercase() }, { it.student.name.lowercase() }))
                                        }
                                    }
                                if (shown.isEmpty()) item { HintCard("Nobody matches. Try another filter or clear the search.") }
                                items(shown, key = { it.student.id }) { o ->
                                    ExamineeRow(o, ranks[o.student.id], Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)) { onOpenExaminee(o.student) }
                                }
                            }
                        }
                        1 -> {
                            if (keys.isEmpty()) item { EmptyState(Icons.Rounded.Checklist, "No parts yet", "A part is one subject of the exam, with its own answer key and a weight in the general average.") }
                            else {
                                item {
                                    WeightsCard(
                                        parts = keys.map { it.name to it.weight }, selected = highlightedPart,
                                        onSelect = { highlightedPart = if (highlightedPart == it) null else it; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                                        onEqual = { keys.forEach { repo.setKeyWeight(it.id, 1) } },
                                    )
                                }
                                val shares = BoardGrading.shares(keys.map { it.weight })
                                items(keys.size, key = { keys[it].id }) { i ->
                                    val k = keys[i]
                                    PartRow(
                                        k, i, share = shares[i].toDouble(), highlighted = highlightedPart == i,
                                        onWeight = { repo.setKeyWeight(k.id, (k.weight + it).coerceIn(1, 1000)) },
                                        onEdit = { onEditPart(k.id) }, onPreview = { onPreviewSheet(k) }, onDelete = { deletingPart = k },
                                        modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                                    )
                                }
                            }
                        }
                        else -> {
                            if (batches.isEmpty()) item { EmptyState(Icons.Rounded.Groups, "No batches yet", "A batch is a group of examinees, such as a room or a review class. Add one, then add its examinees and scan their sheets.") }
                            items(batches, key = { it.id }) { b ->
                                BatchCard(b, batchStats[b.id], grow, Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null), onOpen = { onOpenBatch(b) }, onRename = { renamingBatch = b }, onDelete = { deletingBatch = b })
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingRule) BoardRuleDialog(rule, onSave = { repo.setBoardRule(subjectId, it); editingRule = false }, onDismiss = { editingRule = false })
    if (addingBatch) NameDialog("New batch", label = "Batch name", onConfirm = { repo.addClass(subjectId, it); addingBatch = false }, onDismiss = { addingBatch = false })
    renamingBatch?.let { b -> NameDialog("Rename batch", b.name, label = "Batch name", onConfirm = { repo.renameClass(b.id, it); renamingBatch = null }, onDismiss = { renamingBatch = null }) }
    deletingBatch?.let { b ->
        ConfirmDialog(
            "This also deletes its ${b.students} examinee${if (b.students == 1) "" else "s"} and ${b.scans} saved score${if (b.scans == 1) "" else "s"}. This can't be undone.",
            title = "Delete \"${b.name}\"?", onConfirm = { repo.deleteClass(b.id); deletingBatch = null }, onDismiss = { deletingBatch = null },
        )
    }
    deletingPart?.let { k ->
        ConfirmDialog(
            "This also deletes every score scanned for it. This can't be undone.",
            title = "Delete \"${k.name}\"?", onConfirm = { repo.deleteKey(k.id); deletingPart = null }, onDismiss = { deletingPart = null },
        )
    }
}

@Composable
private fun SectionHeader(title: String, hint: String) {
    Column(Modifier.padding(start = 4.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HintCard(text: String) {
    AppCard(container = MaterialTheme.colorScheme.surfaceContainer, border = null) {
        Text(text, Modifier.fillMaxWidth().padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What it takes to pass, as two clear numbers, with a way to change it. */
@Composable
private fun RuleCard(rule: BoardRule, parts: List<BoardPart>, onChange: () -> Unit) {
    AppCard(container = MaterialTheme.colorScheme.primaryContainer, border = null, onClick = onChange) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            RuleNumber("${rule.generalAverage}%", "general average")
            Box(Modifier.width(1.dp).height(34.dp).background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.25f)))
            RuleNumber(if (rule.partMinimum >= rule.generalAverage) "all" else "${rule.partMinimum}%", if (rule.partMinimum >= rule.generalAverage) "parts must pass" else "lowest in a part")
            Spacer(Modifier.weight(1f))
            val custom = parts.count { it.minimum != rule.partMinimum }
            Column(horizontalAlignment = Alignment.End) {
                Text("To pass", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                if (custom > 0) Text("$custom own minimum${if (custom == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                Text("Change", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun RuleNumber(value: String, label: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
    }
}

/** The ring and the numbers beside it. Tapping a count filters the examinee list below to those examinees. */
@Composable
private fun HeroCard(s: dev.jaysonguillen.opticbubbles.data.BoardSummary, rule: BoardRule, sweep: Float, filter: ResultFilter, onFilter: (ResultFilter) -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val rate = s.passRate
            PassRateRing(
                passed = s.passed, failed = s.complete - s.passed, incomplete = s.incomplete,
                centerText = rate?.let { "${(it * sweep).toInt()}%" } ?: "—", caption = if (rate == null) "no results yet" else "pass rate",
                progress = sweep, size = 150.dp, stroke = 16.dp,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LegendRow(MaterialTheme.status.good, "Passed", s.passed, filter == ResultFilter.PASSED) { onFilter(ResultFilter.PASSED) }
                LegendRow(MaterialTheme.colorScheme.error, "Failed", s.complete - s.passed, filter == ResultFilter.FAILED) { onFilter(ResultFilter.FAILED) }
                LegendRow(MaterialTheme.colorScheme.outlineVariant, "Incomplete", s.incomplete, filter == ResultFilter.INCOMPLETE) { onFilter(ResultFilter.INCOMPLETE) }
                s.meanAverage?.let { Text("Mean average ${BoardGrading.format(it)}%", style = MaterialTheme.typography.labelMedium, color = if (it >= rule.generalAverage) MaterialTheme.status.good else MaterialTheme.status.warn, modifier = Modifier.padding(start = 4.dp, top = 2.dp)) }
            }
        }
        if (s.failedAverage + s.failedPart + s.failedBoth > 0) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                Text(
                    buildList {
                        if (s.failedAverage > 0) add("${s.failedAverage} short on the average")
                        if (s.failedPart > 0) add("${s.failedPart} with a part below its minimum")
                        if (s.failedBoth > 0) add("${s.failedBoth} with both")
                    }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LegendRow(color: androidx.compose.ui.graphics.Color, label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text("$count", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun HistogramCard(counts: IntArray, passAt: Int, band: Int, progress: Float, onBand: (Int) -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Spread of general averages", style = MaterialTheme.typography.titleSmall)
                    Text("Tap a bar to see who is in that band", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("dashed line: $passAt%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            }
            AverageHistogram(counts, passAt, band, onBand, progress)
        }
    }
}

/** A part's results: its mean on a bar with the minimum marked. Tap to open the details: highest and lowest, and who is below the minimum. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PartStatCard(
    stat: dev.jaysonguillen.opticbubbles.data.PartStat, index: Int, expanded: Boolean, progress: Float,
    ratedBy: List<Pair<ExamineeOutcome, Double>>, onToggle: () -> Unit, onOpenExaminee: (ExamineeOutcome) -> Unit,
) {
    val color = partColor(index.coerceAtLeast(0))
    AppCard(Modifier.fillMaxWidth(), onClick = onToggle) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(color))
                Text(stat.part.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stat.meanPercent?.let { "mean ${BoardGrading.format(it)}%" } ?: "not scanned", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(Icons.Rounded.ExpandMore, null, Modifier.size(20.dp).rotate(if (expanded) 180f else 0f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RatingBar(stat.meanPercent?.toFloat(), stat.part.minimum, color, progress)
            Text(
                if (stat.partPassRate == null) "Nobody scanned yet" else "${stat.reachedMinimum} of ${stat.scanned} reached the ${stat.part.minimum}% minimum",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AnimatedVisibility(expanded && ratedBy.isNotEmpty(), enter = expandVertically(tween(260)) + fadeIn(tween(260)), exit = shrinkVertically(tween(200)) + fadeOut(tween(160))) {
                val best = ratedBy.maxByOrNull { it.second }!!
                val worst = ratedBy.minByOrNull { it.second }!!
                val below = ratedBy.filter { it.second + BoardGrading.EPSILON < stat.part.minimum }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Highest ${BoardGrading.format(best.second)}% · ${best.first.student.name}", style = MaterialTheme.typography.bodySmall)
                    Text("Lowest ${BoardGrading.format(worst.second)}% · ${worst.first.student.name}", style = MaterialTheme.typography.bodySmall)
                    if (below.isEmpty()) Text("Everyone who sat it reached the minimum.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.status.good)
                    else {
                        Text("Below the minimum:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            below.forEach { (o, pct) ->
                                Box(Modifier.clip(CircleShape).clickable { onOpenExaminee(o) }) {
                                    Pill("${o.student.name} ${BoardGrading.format(pct)}%", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExamineeRow(o: ExamineeOutcome, rank: Int?, modifier: Modifier, onOpen: () -> Unit) {
    AppCard(modifier.fillMaxWidth(), onClick = onOpen) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RankBadge(rank, medals = o.status == BoardStatus.PASSED)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(o.student.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(o.student.examineeNo, o.className).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { " " },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            MiniPartBars(o.ratings.map { Triple(it.percent, it.part.minimum, it.belowMinimum) })
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    o.average?.let { BoardGrading.format(it) + if (o.status == BoardStatus.INCOMPLETE) "*" else "" } ?: "—",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                )
                BoardStatusPill(o.status)
            }
        }
    }
}

/** The weights of the parts as one bar, tappable, with a button to make them all equal. */
@Composable
private fun WeightsCard(parts: List<Pair<String, Int>>, selected: Int?, onSelect: (Int) -> Unit, onEqual: () -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("How the parts count", style = MaterialTheme.typography.titleSmall)
                    Text("Each part's share of the general average. Tap a segment to find its part.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onEqual, enabled = parts.map { it.second }.distinct().size > 1) { Text("Make equal") }
            }
            WeightBar(parts, selected, onSelect)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PartRow(
    k: AnswerKey, index: Int, share: Double, highlighted: Boolean, onWeight: (Int) -> Unit,
    onEdit: () -> Unit, onPreview: () -> Unit, onDelete: () -> Unit, modifier: Modifier,
) {
    val color = partColor(index)
    AppCard(
        modifier.fillMaxWidth(), onClick = onEdit,
        border = if (highlighted) androidx.compose.foundation.BorderStroke(2.5.dp, color) else null,
    ) {
        Row(Modifier.background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.12f), Color.Transparent))).padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(color), contentAlignment = Alignment.Center) {
                Text("${index + 1}", color = Color.White, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(k.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${BoardGrading.format(share).removeSuffix(".00")}%", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = color)
                }
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { (share / 100.0).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = color, trackColor = color.copy(alpha = 0.15f), drawStopIndicator = {},
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoPill(k.spec.summary)
                    InfoPill("Min ${k.effectivePassingMark}%" + if (k.passingMarkSource == MarkSource.KEY) " · own" else "")
                    if (k.isComplete) GoodPill("Ready", Icons.Rounded.CheckCircle) else WarnPill("Incomplete", Icons.Rounded.Warning)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Weight", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                    IconButton(onClick = { onWeight(-1) }, enabled = k.weight > 1, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Remove, "Lower the weight", Modifier.size(18.dp)) }
                    Text("${k.weight}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.widthIn(min = 18.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = { onWeight(1) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Add, "Raise the weight", Modifier.size(18.dp)) }
                }
            }
            RowMenu(onPreview = onPreview, onDelete = onDelete)
        }
    }
}

/** A batch with how complete its examinees' results are and how many passed. */
@Composable
private fun BatchCard(b: ClassSummary, stat: BoardGrading.BatchStat?, progress: Float, modifier: Modifier, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    AppCard(modifier.fillMaxWidth(), onClick = onOpen) {
        Column(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Avatar(b.name, size = 48.dp, square = true)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(b.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${b.students} examinee${if (b.students == 1) "" else "s"} · ${b.scans} scan${if (b.scans == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                stat?.passRate?.let { GoodPill("${BoardGrading.format(it).removeSuffix(".00").substringBefore('.')}% passed") }
                RowMenu(onRename = onRename, onDelete = onDelete)
            }
            if (stat != null && stat.examinees > 0) Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { stat.complete.toFloat() / stat.examinees * progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceContainerHigh, drawStopIndicator = {},
                )
                Text("${stat.complete} of ${stat.examinees} have a complete result", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

/** Change the general average and the lowest rating allowed in a part, with sliders and the rule in words as it changes. */
@Composable
private fun BoardRuleDialog(rule: BoardRule, onSave: (BoardRule) -> Unit, onDismiss: () -> Unit) {
    var average by remember { mutableStateOf(rule.generalAverage.toFloat()) }
    var minimum by remember { mutableStateOf(rule.partMinimum.toFloat()) }
    var everyPart by remember { mutableStateOf(rule.partMinimum >= rule.generalAverage) }
    val haptic = LocalHapticFeedback.current
    val avg = average.toInt()
    val min = if (everyPart) avg else minimum.toInt()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Rule to pass") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("General average", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text("$avg%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                }
                Slider(average, { if (it.toInt() != average.toInt()) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); average = it }, valueRange = 1f..100f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Every part must reach the average", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(everyPart, { everyPart = it })
                }
                if (!everyPart) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Lowest rating in a part", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Text("$min%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(minimum, { if (it.toInt() != minimum.toInt()) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); minimum = it }, valueRange = 1f..100f)
                }
                Text(
                    "Passes with a general average of at least $avg%" + if (everyPart) " and every part passed." else " and no part below $min%.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "Parts that have their own minimum keep it. Changing the rule changes everyone's result straight away.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { Button(onClick = { onSave(BoardRule(avg, min)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
