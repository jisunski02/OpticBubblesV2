package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CopyAll
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import dev.jaysonguillen.opticbubbles.data.PersonName
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.Grading
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.ScoreCsv
import dev.jaysonguillen.opticbubbles.data.StudentSort
import dev.jaysonguillen.opticbubbles.data.ExamineeEntry
import dev.jaysonguillen.opticbubbles.data.Student
import dev.jaysonguillen.opticbubbles.data.Subject
import dev.jaysonguillen.opticbubbles.ui.theme.status
import kotlinx.coroutines.launch

private class ClassTabInfo(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val CLASS_TABS = listOf(
    ClassTabInfo("Students", Icons.Rounded.Groups),
    ClassTabInfo("Scores", Icons.Rounded.Assessment),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClassScreen(
    repo: Repository,
    subjectId: Long,
    classId: Long,
    subjectName: String,
    className: String,
    tab: Int,
    onTab: (Int) -> Unit,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onOpenResult: (ScanResult) -> Unit,
    onAssign: (keyId: Long?) -> Unit,
    onAnalysis: (keyId: Long) -> Unit,
    onOpenStudent: (Student) -> Unit,
    transfer: DataTransfer = NoDataTransfer,
    message: String? = null,
    onMessageShown: () -> Unit = {},
    /** A batch of a board exam: examinees, with numbers, instead of students. */
    board: Boolean = false,
) {
    val allStudents by remember(classId) { repo.students(classId) }.collectAsState(emptyList())
    val allKeys by remember(subjectId) { repo.keys(subjectId) }.collectAsState(emptyList())
    val allResults by remember(classId) { repo.results(classId) }.collectAsState(emptyList())
    val sort by remember { repo.studentSort() }.collectAsState(StudentSort.LAST_NAME)
    // A delete waits a few seconds behind an Undo: the row is hidden at once and only really deleted when the time is up.
    var hiddenStudents by remember { mutableStateOf(setOf<Long>()) }
    var hiddenResults by remember { mutableStateOf(setOf<Long>()) }
    val students = allStudents.filter { it.id !in hiddenStudents }
    // The subject's answer keys, shared by all its classes; here they only say whether a scan can start.
    val keys = allKeys
    val results = allResults.filter { it.id !in hiddenResults && (it.studentId == null || it.studentId !in hiddenStudents) }
    val allClasses by remember { repo.classOptions() }.collectAsState(emptyList())
    // Only other classes that actually have students can be copied from.
    val otherClasses = allClasses.filter { it.id != classId && it.students > 0 }
    var pasting by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val unassigned = results.count { !it.isAssigned }
    var query by remember(classId) { mutableStateOf("") }
    val shownStudents = PersonName.identity(query).let { q -> if (q.isEmpty()) students else students.filter { q in PersonName.identity(it.name) || q in it.examineeNo.lowercase() } }
    // Scanning needs something to grade against and someone to grade.
    val canScan = keys.isNotEmpty() && students.isNotEmpty()
    val scanBlockedReason = when {
        keys.isEmpty() && students.isEmpty() -> "Add an answer key to the subject and students to this class first"
        keys.isEmpty() -> "Add an answer key to the subject first"
        else -> "Add your students first"
    }
    var addingStudent by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Student?>(null) }
    // Which exam (answer key) the Scores tab is narrowed to; null shows every exam. Kept across tab switches.
    var examFilter by remember(classId) { mutableStateOf<Long?>(null) }
    val activeExam = examFilter?.takeIf { id -> results.any { it.keyId == id } }
    val shownResults = if (activeExam == null) results else results.filter { it.keyId == activeExam }
    // Scores are shared one exam at a time (Long quiz, Final exam...), never all mixed into one file.
    val exams = results.groupBy { it.keyId }.map { (id, rows) -> Triple(id, rows.first().keyName, rows.size) }.sortedBy { it.second.lowercase() }
    var pickingExam by remember { mutableStateOf(false) }
    var settingMark by remember { mutableStateOf(false) }
    val appMark = LocalPassingMark.current
    val subjectMark by remember(subjectId) { repo.subjectPassingMark(subjectId) }.collectAsState(null)
    // Item analysis is about one exam: the one being looked at, or the only one there is.
    val analysisKeyId = activeExam ?: exams.singleOrNull()?.first
    // The exam in view, which says what passing mark applies and where it was set.
    val viewKey = allKeys.firstOrNull { it.id == analysisKeyId }
    fun shareExam(keyId: Long) {
        val rows = results.filter { it.keyId == keyId }
        transfer.shareText(ScoreCsv.fileName("$subjectName $className", rows.first().keyName), "text/csv", ScoreCsv.build(rows))
    }
    // Board examinees are the teacher's own list; the students of a school class belong to the school's server.
    val mayEditRoster = board || allowed(Capabilities.EDIT_STRUCTURE)
    val snackbar = remember { SnackbarHostState() }
    // One scroll position per tab, so each tab is where it was left; the button shrinks while the list scrolls down.
    val listStates = List(2) { rememberLazyListState() }
    val fabExpanded = true
    LaunchedEffect(message) { if (message != null) { snackbar.showSnackbar(message); onMessageShown() } }

    // Deletes still waiting when this screen closes are carried out then, so leaving never undoes one.
    val pending = remember { mutableMapOf<String, () -> Unit>() }
    DisposableEffect(Unit) { onDispose { pending.values.toList().forEach { it() }; pending.clear() } }
    fun deferDelete(token: String, message: String, hide: () -> Unit, restore: () -> Unit, commit: () -> Unit) {
        hide()
        pending[token] = commit
        scope.launch {
            val outcome = snackbar.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Long)
            val carryOut = pending.remove(token) ?: return@launch
            if (outcome != SnackbarResult.ActionPerformed) carryOut()
            restore()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OpticTopBar(
                className,
                subtitle = "$subjectName · ${students.size} ${if (board) "examinee" else "student"}${if (students.size == 1) "" else "s"}",
                onBack = onBack,
                actions = {
                    if (transfer.available && tab == 1 && exams.isNotEmpty()) {
                        IconButton(onClick = {
                            // The exam being looked at, or the only one there is; otherwise ask which.
                            when {
                                activeExam != null -> shareExam(activeExam)
                                exams.size == 1 -> shareExam(exams.single().first)
                                else -> pickingExam = true
                            }
                        }) { Icon(Icons.Rounded.Share, contentDescription = "Share an exam's scores as a spreadsheet") }
                    }
                    IconButton(onClick = onScan, enabled = canScan) { Icon(scanIcon(), contentDescription = "Scan sheets", tint = Color.White.copy(alpha = if (canScan) 1f else 0.4f)) }
                },
                below = { PillTabs(if (board) listOf("Examinees", "Ratings") else CLASS_TABS.map { it.label }, CLASS_TABS.map { it.icon }, tab, onTab) },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            when (tab) {
                // Board examinees are the teacher's own list; a school can only limit adding to a class roster.
                0 -> if (board || (allowed(Capabilities.MANAGE_STUDENTS) && mayEditRoster)) PrimaryFab(if (board) "Add examinee" else "Add student", Icons.Rounded.PersonAdd, fabExpanded) { addingStudent = true }
                else -> PrimaryFab("Scan sheets", scanIcon(), fabExpanded, enabled = canScan) {
                    if (canScan) onScan() else scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(scanBlockedReason) }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            // The next tab slides in from the side it sits on, and its rows arrive one after another.
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val forward = targetState > initialState
                    (slideInHorizontally(tween(320)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(320))) togetherWith
                        (slideOutHorizontally(tween(320)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(160)))
                },
                label = "tab",
            ) { t ->
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listStates[t],
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = padding.calculateBottomPadding() + 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (t) {
                    0 -> {
                        if (mayEditRoster) item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { pasting = true }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.ContentPaste, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Paste a list", maxLines = 1)
                                }
                                OutlinedButton(onClick = { copying = true }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.CopyAll, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy from…", maxLines = 1)
                                }
                            }
                        }
                        if (students.size > 5 || query.isNotEmpty()) item {
                            OutlinedTextField(
                                query, { query = it },
                                Modifier.fillMaxWidth(),
                                placeholder = { Text("Search ${students.size} ${if (board) "examinees" else "students"}") },
                                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } },
                                singleLine = true,
                                shape = CircleShape,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
                            )
                        }
                        if (students.size > 1) item {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Sorted by", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                FilterChip(sort == StudentSort.LAST_NAME, { repo.setStudentSort(StudentSort.LAST_NAME) }, label = { Text("Last name") }, colors = brandChipColors())
                                FilterChip(sort == StudentSort.FIRST_NAME, { repo.setStudentSort(StudentSort.FIRST_NAME) }, label = { Text("First name") }, colors = brandChipColors())
                            }
                        }
                        if (students.isEmpty()) item {
                            EmptyState(
                                Icons.Rounded.Groups, "No students yet",
                                if (mayEditRoster) "Add the students in this class so each scanned sheet is saved under the right name."
                                else "Your admin adds the students of this class; they appear here within a minute.",
                            )
                        }
                        if (students.isNotEmpty() && shownStudents.isEmpty()) item {
                            EmptyState(Icons.Rounded.Search, "No match", "No student's name contains \"${query.trim()}\".")
                        }
                        itemsIndexed(shownStudents, key = { _, s -> s.id }) { index, s ->
                            val mine = results.filter { it.studentId == s.id }
                            StudentRow(
                                s, mine,
                                onOpen = { onOpenStudent(s) },
                                editable = mayEditRoster,
                                onRename = { renaming = s },
                                onDelete = {
                                    deferDelete("student ${s.id}", "${s.name} deleted", { hiddenStudents += s.id }, { hiddenStudents -= s.id }) { repo.deleteStudent(s.id) }
                                },
                                modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                            )
                        }
                    }
                    else -> {
                        if (results.isEmpty()) item {
                            EmptyState(
                                Icons.Rounded.Assessment, "No scores yet",
                                if (canScan) if (LocalScanFromFiles.current) "Tap Scan sheets, pick an answer key, and choose pictures of the shaded sheets." else "Tap Scan sheets, pick a student and an answer key, and point the camera at the shaded sheet." else "$scanBlockedReason, then you can scan sheets here.",
                            )
                        } else {
                            if (unassigned > 0) item { UnassignedBanner(unassigned) { onAssign(null) } }
                            if (exams.size > 1) item { ExamFilter(exams, results.size, activeExam) { examFilter = it } }
                            item {
                                ScoreSummary(
                                    shownResults, viewKey, appMark,
                                    examMarks = exams.mapNotNull { (id, name, _) -> allKeys.firstOrNull { it.id == id }?.let { name to it.effectivePassingMark } },
                                    onChangeMark = { settingMark = true },
                                    onAnalysis = analysisKeyId?.let { id -> { onAnalysis(id) } },
                                )
                            }
                        }
                        itemsIndexed(shownResults, key = { _, r -> r.id }) { index, r ->
                            ResultRow(
                                r,
                                onOpen = { if (r.isAssigned) onOpenResult(r) else onAssign(null) },
                                onDelete = {
                                    deferDelete("result ${r.id}", "${r.studentName ?: "Sheet"} · ${r.score}/${r.total} deleted", { hiddenResults += r.id }, { hiddenResults -= r.id }) { repo.deleteResult(r.id) }
                                },
                                modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                            )
                        }
                    }
                }
            }
            }
        }
    }

    if (addingStudent && board) AddExamineeDialog(onConfirm = { no, name -> repo.addStudent(classId, name, no); addingStudent = false }, onDismiss = { addingStudent = false })
    else if (addingStudent) NameDialog("New student", label = "Student name", onConfirm = { repo.addStudent(classId, it); addingStudent = false }, onDismiss = { addingStudent = false })
    renaming?.let { s -> NameDialog("Rename student", s.name, label = "Student name", onConfirm = { repo.renameStudent(s.id, it); renaming = null }, onDismiss = { renaming = null }) }
    if (settingMark && viewKey != null) {
        PassingMarkDialog(
            title = "For \"${viewKey.name}\"",
            current = viewKey.passingMark,
            inherited = subjectMark ?: appMark,
            inheritedNote = if (subjectMark != null) "the subject's default" else "the app default",
            onSave = { repo.setKeyPassingMark(viewKey.id, it); settingMark = false },
            onDismiss = { settingMark = false },
        )
    }
    if (pickingExam) {
        ExamPickerDialog(exams, onPick = { pickingExam = false; shareExam(it) }, onDismiss = { pickingExam = false })
    }
    if (pasting && board) {
        PasteExamineesDialog(
            existing = students.map { ExamineeEntry(it.examineeNo, it.name) },
            onImport = { entries ->
                val added = repo.addExaminees(classId, entries)
                pasting = false
                scope.launch { snackbar.showSnackbar("Added $added examinee${if (added == 1) "" else "s"}") }
            },
            onDismiss = { pasting = false },
            pickFile = if (transfer.available) transfer::pickText else null,
        )
    } else if (pasting) {
        PasteStudentsDialog(
            existing = students.map { it.name },
            onImport = { names ->
                val added = repo.addStudents(classId, names)
                pasting = false
                scope.launch { snackbar.showSnackbar("Added $added student${if (added == 1) "" else "s"}") }
            },
            onDismiss = { pasting = false },
            pickFile = if (transfer.available) transfer::pickText else null,
        )
    }
    if (copying) {
        CopyStudentsDialog(
            classes = otherClasses,
            newCounts = otherClasses.associate { it.id to repo.newStudentCount(it.id, classId) },
            onPick = { from ->
                val added = repo.copyStudents(from.id, classId)
                copying = false
                scope.launch { snackbar.showSnackbar(if (added == 0) "Everyone from ${from.label} is already here" else "Added $added student${if (added == 1) "" else "s"} from ${from.label}") }
            },
            onDismiss = { copying = false },
        )
    }
}

@Composable
private fun StudentRow(student: Student, scans: List<ScanResult>, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit, modifier: Modifier, editable: Boolean = true) {
    AppCard(modifier.fillMaxWidth(), onClick = onOpen) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(student.name)
            Column(Modifier.weight(1f)) {
                Text(student.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val last = scans.firstOrNull()
                Text(
                    (if (student.examineeNo.isNotBlank()) "${student.examineeNo} · " else "") + (if (last == null) "No scans yet" else "Latest: ${last.score}/${last.total} · ${last.keyName}"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            RowMenu(onRename = onRename, onDelete = onDelete, editable = editable)
        }
    }
}

/** Which exam's scores to share: one spreadsheet per exam. */
@Composable
private fun ExamPickerDialog(exams: List<Triple<Long, String, Int>>, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Share which exam?") },
        text = {
            Column {
                for ((id, name, count) in exams) {
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(id) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Rounded.Checklist, null, tint = MaterialTheme.colorScheme.primary)
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Text("$count score${if (count == 1) "" else "s"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** "All" plus one chip per exam that has scores, e.g. Long quiz · 3. */
@Composable
private fun ExamFilter(exams: List<Triple<Long, String, Int>>, total: Int, selected: Long?, onSelect: (Long?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
        item { FilterChip(selected == null, { onSelect(null) }, label = { Text("All · $total") }, colors = brandChipColors()) }
        items(exams, key = { it.first }) { (id, name, count) ->
            FilterChip(selected == id, { onSelect(id) }, label = { Text("$name · $count", maxLines = 1) }, colors = brandChipColors())
        }
    }
}

/** Sheets scanned in a batch that nobody has put a name to yet. */
@Composable
private fun UnassignedBanner(count: Int, onAssign: () -> Unit) {
    AppCard(container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f), border = null) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("$count sheet${if (count == 1) "" else "s"} need${if (count == 1) "s" else ""} a name", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text("Say whose each one is from the photo of the name.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f))
            }
            Button(onClick = onAssign) { Text("Name them") }
        }
    }
}

@Composable
private fun ScoreSummary(
    results: List<ScanResult>,
    /** The exam being looked at, or null when several exams are shown together. */
    viewKey: AnswerKey?,
    appMark: Int,
    /** Each exam in view with the passing mark that applies to it. */
    examMarks: List<Pair<String, Int>>,
    onChangeMark: () -> Unit,
    onAnalysis: (() -> Unit)?,
) {
    val fractions = results.map { if (it.total == 0) 0f else it.score.toFloat() / it.total }
    val average = (fractions.average() * 100).toInt()
    // Each score passes against its own exam's mark.
    val passed = results.count { it.passed }
    val mark = viewKey?.effectivePassingMark ?: appMark
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("${results.size}", "Scans", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            StatTile("$average%", "Average", scoreColor(average / 100f, mark), Modifier.weight(1f))
            StatTile("$passed of ${results.size}", "Passed", scoreColor(passed.toFloat() / results.size, mark), Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (viewKey != null) {
                Column(Modifier.weight(1f)) {
                    Text("Passing mark ${viewKey.effectivePassingMark}%", style = MaterialTheme.typography.titleSmall)
                    Text(viewKey.passingMarkSource.note.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onChangeMark) { Text("Change") }
            } else {
                Column(Modifier.weight(1f)) {
                    Text("Each exam uses its own passing mark", style = MaterialTheme.typography.titleSmall)
                    Text(
                        examMarks.joinToString(" · ") { (name, m) -> "$name $m%" } + ". Pick one exam above to see where its mark comes from or change it.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (onAnalysis != null) {
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onAnalysis) {
                    Icon(Icons.Rounded.Insights, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Item analysis")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultRow(r: ScanResult, onOpen: () -> Unit, onDelete: () -> Unit, modifier: Modifier) {
    AppCard(modifier.fillMaxWidth(), onClick = onOpen) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ScoreRing(r.score, r.total, size = 56.dp, stroke = 6.dp, big = false, passingMark = r.passingMark)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (r.isAssigned) r.studentName.orEmpty() else r.scanNo?.let { "Sheet #$it" } ?: "Scanned sheet",
                    style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${r.score} of ${r.total} · ${r.keyName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                // The tags wrap onto a second line when the phone is narrow, instead of squeezing each other out.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(formatDate(r.scannedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    PassPill(r.score, r.total, r.passingMark)
                    if (!r.isAssigned) WarnPill("Needs a name")
                    if (r.hasImage) Pill("Marked sheet", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, Icons.Outlined.Image)
                }
            }
            RowMenu(onDelete = onDelete)
        }
    }
}
