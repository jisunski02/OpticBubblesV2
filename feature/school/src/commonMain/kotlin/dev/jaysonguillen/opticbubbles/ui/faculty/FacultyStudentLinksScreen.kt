package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.Dates
import dev.jaysonguillen.opticbubbles.ui.theme.status
import dev.jaysonguillen.opticbubbles.network.Capability
import kotlinx.coroutines.launch

/**
 * Subjects first, each with a one-word status that says whether all its scores are in; everything starts closed: tap a subject to see its classes and a class to see
 * its students (name and ID number only). **View scores** opens everything a student has scored, with when each exam was taken and when its result was recorded; **Link** makes the
 * student's personal link, PIN and QR for the web page that shows their released results.
 */
@Composable
fun FacultyStudentLinksHost(api: SchoolApi, onBack: () -> Unit) {
    val store = rememberScreenStore("studentLinks") { scope -> FacultyStudentLinksStore(LoadStudentResults(FacultyStudentResultsServerRepository(api)), scope) }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(FacultyStudentLinksIntent.Start) }
    FacultyStudentLinksScreen(state, store::onIntent, onBack) { dialog ->
        when (dialog) {
            is FacultyStudentLinksDialog.Scores -> StudentScoresDialog(dialog.picked) { store.onIntent(FacultyStudentLinksIntent.CloseDialog) }
            is FacultyStudentLinksDialog.StudentLink -> FacultyStudentLinkDialogHost(api, dialog.picked.row.student, dialog.picked.subjectId) { store.onIntent(FacultyStudentLinksIntent.CloseDialog) }
            is FacultyStudentLinksDialog.SubjectLink -> FacultySubjectLinkDialogHost(api, dialog.subject) { store.onIntent(FacultyStudentLinksIntent.CloseDialog) }
        }
    }
}

/** The list, stateless. [dialogContent] draws whichever box [FacultyStudentLinksState.dialog] says is open; the host fills it with the real dialogs, a test with its own. */
@Composable
fun FacultyStudentLinksScreen(
    state: FacultyStudentLinksState, onIntent: (FacultyStudentLinksIntent) -> Unit, onBack: () -> Unit,
    dialogContent: @Composable (FacultyStudentLinksDialog) -> Unit = { dialog -> FacultyStudentLinksDefaultDialog(dialog, onIntent) },
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("Student links", subtitle = "Scores by subject, personal link, PIN and QR", onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                state.search, { onIntent(FacultyStudentLinksIntent.Search(it)) }, label = { Text("Search by name or ID number") }, singleLine = true, shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            )
            state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (state.loading && state.problem == null) Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.subjects?.isEmpty() == true) Text("No subjects with classes this year.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (subject in state.visible) {
                val subjectRef = subject.results.subject
                SubjectCard(
                    subject.results, subject.open, onSubjectLink = { onIntent(FacultyStudentLinksIntent.OpenSubjectLink(subjectRef)) },
                ) { onIntent(FacultyStudentLinksIntent.ToggleSubject(subjectRef.id)) }
                for (schoolClass in subject.classes) {
                    ClassHeader(schoolClass.results, schoolClass.open) { onIntent(FacultyStudentLinksIntent.ToggleClass(schoolClass.results.schoolClass.id)) }
                    if (schoolClass.open) for (row in schoolClass.rows) {
                        val picked = StudentLinksPicked(row, schoolClass.results.schoolClass.name, subjectRef.name, subjectRef.id)
                        StudentCard(
                            row,
                            onViewScores = { onIntent(FacultyStudentLinksIntent.ViewScores(picked)) },
                            onLink = { onIntent(FacultyStudentLinksIntent.OpenStudentLink(picked)) },
                        )
                    }
                }
            }
        }
    }
    state.dialog?.let { dialog -> dialogContent(dialog) }
}

/** Only the scores box needs no server; the link boxes are drawn by the host, so a stateless screen with no host shows just the scores. */
@Composable
private fun FacultyStudentLinksDefaultDialog(dialog: FacultyStudentLinksDialog, onIntent: (FacultyStudentLinksIntent) -> Unit) {
    if (dialog is FacultyStudentLinksDialog.Scores) StudentScoresDialog(dialog.picked) { onIntent(FacultyStudentLinksIntent.CloseDialog) }
}

/** The colour that goes with a score status: green when complete, amber when scores are still to come, grey while nothing has been scanned. */
@Composable
private fun scoreStatusColor(status: ScoreStatus) = when (status) {
    ScoreStatus.Complete -> MaterialTheme.status.good
    ScoreStatus.Incomplete -> MaterialTheme.status.warn
    ScoreStatus.NoScores -> MaterialTheme.colorScheme.outline
}

/** The status as one word on a small coloured label. */
@Composable
private fun ScoreStatusPill(line: ScoreStatusLine) = when (line.status) {
    ScoreStatus.Complete -> GoodPill(line.label, Icons.Rounded.Check)
    ScoreStatus.Incomplete -> WarnPill(line.label)
    ScoreStatus.NoScores -> InfoPill(line.label)
}

/** A subject: a coloured edge that matches its status, its name and one-word status, how many classes and students it has, and what is still missing. */
@Composable
private fun SubjectCard(subject: SubjectResults, open: Boolean, onSubjectLink: () -> Unit, onToggle: () -> Unit) {
    val line = subject.status()
    val accent = scoreStatusColor(line.status)
    AppCard(Modifier.fillMaxWidth(), onClick = onToggle) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(accent))
            Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(subject.subject.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    ScoreStatusPill(line)
                    Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, if (open) "Fold" else "Unfold", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val students = subject.classes.sumOf { it.students.size }
                Text(
                    "${subject.classes.size} ${if (subject.classes.size == 1) "class" else "classes"}  ·  $students ${if (students == 1) "student" else "students"}",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                )
                Text(line.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = onSubjectLink, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) { Text("Link for all classes") }
            }
        }
    }
}

/** A class under its subject: its name, its one-word status and how many of its students have a score. Tap it to show or hide its students. */
@Composable
private fun ClassHeader(schoolClass: ClassResults, open: Boolean, onToggle: () -> Unit) {
    val line = schoolClass.status()
    Row(
        Modifier.fillMaxWidth().padding(start = 6.dp, top = 6.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onToggle).padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(scoreStatusColor(line.status)))
        Column(Modifier.weight(1f)) {
            Text(schoolClass.schoolClass.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "${schoolClass.scoredStudents()} of ${schoolClass.students.size} students scored", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ScoreStatusPill(line)
        Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, if (open) "Hide students" else "Show students", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A student: their name and ID number only, with the two things a teacher does with them. The scores are one tap away, not on the card. */
@Composable
private fun StudentCard(row: StudentResultsRow, onViewScores: () -> Unit, onLink: () -> Unit) {
    AppCard(Modifier.fillMaxWidth().padding(start = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(row.student.name, size = 42.dp)
            Column(Modifier.weight(1f)) {
                Text(row.student.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(row.student.studentNo?.let { "ID $it" } ?: "No ID number", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(onClick = onViewScores, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) { Text("View scores") }
            TextButton(onClick = onLink, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) { Text("Link") }
        }
    }
}

/** "Oct 9, 2026 9:00 AM" for a time the server sent, or a dash when it sent none. */
internal fun momentText(serverTime: String): String = if (serverTime.isBlank()) "—" else signedInAt(serverTime)

/** Every score a student has in a class: one card per exam with the score, the percent, pass or not, when it was taken and when its result was recorded. */
@Composable
private fun StudentScoresDialog(choice: StudentLinksPicked, onClose: () -> Unit) {
    val student = choice.row.student
    val results = choice.row.results
    AlertDialog(
        onDismissRequest = onClose,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(student.name, size = 46.dp)
                Column {
                    Text(student.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(student.studentNo?.let { "ID $it" } ?: "No ID number", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${choice.subjectName}  ·  ${choice.className}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (results.isEmpty()) {
                    Text("No scores yet for this student in this class.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val average = results.sumOf { it.percent } / results.size
                    Text(
                        "${results.size} ${if (results.size == 1) "exam" else "exams"}  ·  average $average%", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                for (result in results) ExamResultCard(result)
            }
        },
        confirmButton = { Button(onClick = onClose) { Text("Close") } },
    )
}

/** One exam's result: the score large and coloured, a bar for the percent, pass or not, and the two moments (taken, recorded). */
@Composable
private fun ExamResultCard(result: ExamResult) {
    val tone = if (result.passed) MaterialTheme.status.good else MaterialTheme.status.warn
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(result.examName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (result.passed) GoodPill("Passed", Icons.Rounded.Check) else WarnPill("Failed")
            }
            // How this score was checked: the camera, an uploaded picture or an online assessment.
            ScanSourceChip(result.source)
            // Whether the student's page shows this score yet: the teacher or an admin releases an exam to a class from Release results.
            when (result.released) {
                true -> GoodPill("Released")
                false -> InfoPill("Not released")
                null -> Unit
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${result.score}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = tone)
                Text("/ ${result.total}", Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text("${result.percent}%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = tone)
            }
            LinearProgressIndicator(
                progress = { result.percent / 100f }, color = tone, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for ((label, moment) in listOf("Exam taken" to result.takenAt, "Result recorded" to result.recordedAt)) Row {
                    Text(label, Modifier.width(112.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(momentText(moment), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

/** One short line about a student's link: whether it is good and until when. */
fun linkLine(status: LinkStatus): String = when {
    !status.active -> "No link yet."
    status.expired -> "Expired."
    status.url == null -> "Make a new link to copy it."
    status.expiresAt != null -> "Valid until ${momentText(status.expiresAt)}."
    else -> "Valid."
}

/** One short line about a subject's link: whether it is good and until when. */
fun subjectLinkLine(status: SubjectLinkStatus): String = when {
    !status.active -> "No link yet."
    status.expired -> "Expired."
    status.url == null -> "Make a new link to copy it."
    status.expiresAt != null -> "Valid until ${momentText(status.expiresAt)}."
    else -> "Valid."
}

/**
 * What the two link dialogs show and nothing more: one line saying whether the link is good, then its QR and address, the PIN when there is one (a student's link
 * has, a subject's does not), and the buttons. **Copy link** is only offered while the link is good; otherwise the button makes one.
 */
@Composable
private fun LinkDialog(
    title: @Composable () -> Unit, line: String?, url: String?, pin: String?, hint: String?, active: Boolean, working: Boolean,
    message: String?, problem: String?, onCopy: () -> Unit, onCopyPin: () -> Unit, onTakeBack: () -> Unit, onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        shape = RoundedCornerShape(28.dp),
        title = title,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                message?.let { Text(it, color = MaterialTheme.status.good, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
                Text(line ?: "Checking…", style = MaterialTheme.typography.bodyMedium)
                if (url != null) {
                    QrCode(url, Modifier.align(Alignment.CenterHorizontally))
                    SelectionContainer { Text(url, style = MaterialTheme.typography.bodySmall) }
                }
                if (pin != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("PIN", style = MaterialTheme.typography.labelMedium)
                        SelectionContainer { Text(pin, style = MaterialTheme.typography.headlineMedium) }
                    }
                    OutlinedButton(onClick = onCopyPin) { Text("Copy PIN") }
                }
                hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        confirmButton = {
            Button(onClick = onCopy, enabled = !working && line != null) { Text(if (url != null) "Copy link" else if (active) "Make a new link" else "Make a link") }
        },
        dismissButton = {
            Row {
                if (active) TextButton(onClick = onTakeBack) { Text("Take it back") }
                TextButton(onClick = onClose) { Text("Close") }
            }
        },
    )
}

/** A student's personal link, with its own store. It sits inside the list screen's dialog slot. */
@Composable
fun FacultyStudentLinkDialogHost(api: SchoolApi, student: StudentEntry, subjectId: String?, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val store = remember(api, student.id, subjectId) {
        val repository = FacultyStudentLinkServerRepository(api, student.id, subjectId)
        FacultyStudentLinkDialogStore(LoadStudentLinkStatus(repository), CopyStudentLink(repository), TakeBackStudentLink(repository), scope)
    }
    val state by store.state.collectAsState()
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(store) {
        launch { store.effects.collect { effect -> if (effect is FacultyStudentLinkDialogEffect.CopyToClipboard) clipboard.setText(AnnotatedString(effect.text)) } }
        store.onIntent(FacultyStudentLinkDialogIntent.Start)
    }
    FacultyStudentLinkDialog(state, student, store::onIntent, onClose)
}

/**
 * A student's personal link. While it has not expired (it lasts one hour) it is shown with its PIN and **Copy link** copies it; Copy link asks the server at that
 * moment whether the link is still good, and only when it has expired is a new one made and copied instead.
 */
@Composable
fun FacultyStudentLinkDialog(state: FacultyStudentLinkDialogState, student: StudentEntry, onIntent: (FacultyStudentLinkDialogIntent) -> Unit, onClose: () -> Unit) {
    val view = state.view
    LinkDialog(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(student.name, size = 44.dp)
                Column {
                    Text(student.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(student.studentNo?.let { "ID $it" } ?: "No ID number", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        line = view?.line, url = view?.url, pin = view?.pin, hint = null,
        active = view?.active == true, working = state.working, message = state.message, problem = state.problem,
        onCopy = { onIntent(FacultyStudentLinkDialogIntent.Copy) },
        onCopyPin = { onIntent(FacultyStudentLinkDialogIntent.CopyPin) },
        onTakeBack = { onIntent(FacultyStudentLinkDialogIntent.TakeBack) },
        onClose = onClose,
    )
}

/** A subject's link for all its classes, with its own store. */
@Composable
fun FacultySubjectLinkDialogHost(api: SchoolApi, subject: SubjectRef, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val store = remember(api, subject.id) {
        val repository = FacultySubjectLinkServerRepository(api, subject.id)
        FacultyStudentLinkDialogStore(LoadStudentLinkStatus(repository), CopyStudentLink(repository), TakeBackStudentLink(repository), scope)
    }
    val state by store.state.collectAsState()
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(store) {
        launch { store.effects.collect { effect -> if (effect is FacultyStudentLinkDialogEffect.CopyToClipboard) clipboard.setText(AnnotatedString(effect.text)) } }
        store.onIntent(FacultyStudentLinkDialogIntent.Start)
    }
    FacultySubjectLinkDialog(state, subject, store::onIntent, onClose)
}

/**
 * One link for a whole subject, shared by all its classes (it lasts one day). Students open it with their birthdate followed by the last 4 characters of their ID
 * number. While it has not expired it is shown with its QR and **Copy link** copies it; Copy link asks the server at that moment whether the link is still good,
 * and only when it has expired is a new one made and copied instead.
 */
@Composable
fun FacultySubjectLinkDialog(state: FacultyStudentLinkDialogState, subject: SubjectRef, onIntent: (FacultyStudentLinkDialogIntent) -> Unit, onClose: () -> Unit) {
    val view = state.view
    LinkDialog(
        title = { Text(subject.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
        line = view?.line, url = view?.url, pin = null,
        hint = "Student password: birthdate (yyyymmdd) + last 4 of ID number.",
        active = view?.active == true, working = state.working, message = state.message, problem = state.problem,
        onCopy = { onIntent(FacultyStudentLinkDialogIntent.Copy) },
        onCopyPin = {},
        onTakeBack = { onIntent(FacultyStudentLinkDialogIntent.TakeBack) },
        onClose = onClose,
    )
}
