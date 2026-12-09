package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Runs [work], shows a failure in [onProblem], and calls [then] when it worked. Cancellation is never swallowed. */
private fun CoroutineScope.attempt(onProblem: (String?) -> Unit, then: () -> Unit = {}, work: suspend () -> Unit) {
    launch {
        try { work(); onProblem(null); then() } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) { onProblem(schoolProblem(failure)) }
    }
}

@Composable
private fun ScreenColumn(title: String, subtitle: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar(title, subtitle = subtitle, onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun TextDialog(title: String, fields: List<String>, confirm: String, onDismiss: () -> Unit, onConfirm: (List<String>) -> Unit, hint: String? = null) {
    val values = remember { mutableStateListOf(*Array(fields.size) { "" }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                hint?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                fields.forEachIndexed { index, label -> OutlinedTextField(values[index], { values[index] = it }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = { Button(onClick = { onConfirm(values.toList()) }, enabled = values.first().isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private class TeachingData(val year: YearEntry?, val subjects: List<SubjectRef>, val classes: List<ClassEntry>, val faculty: List<SchoolUser>)

/** Subjects, this year's classes, who teaches each class, and adding students. */
@Composable
fun TeachingScreen(api: SchoolApi, onBack: () -> Unit) {
    var reload by remember { mutableStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    var newSubject by remember { mutableStateOf(false) }
    var newClassFor by remember { mutableStateOf<SubjectRef?>(null) }
    var teachersOf by remember { mutableStateOf<ClassEntry?>(null) }
    var studentFor by remember { mutableStateOf<ClassEntry?>(null) }
    val scope = rememberCoroutineScope()
    val data by produceState<TeachingData?>(null, reload) {
        value = try {
            val year = api.currentYear()
            TeachingData(year, api.subjectList(), year?.let { api.classes(it.id) }.orEmpty(), api.users().filter { it.role == "faculty" && it.status == "active" })
        } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) { problem = schoolProblem(failure); null }
    }
    ScreenColumn("Subjects and classes", data?.year?.let { "School year ${it.label}" } ?: "Teaching setup", onBack) {
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val loaded = data
        if (loaded == null && problem == null) Text("Loading…")
        if (loaded != null) {
            if (loaded.year == null) Text("There is no current school year yet. Ask the superadmin to set one up first; classes belong to a school year.", color = MaterialTheme.colorScheme.error)
            Button(onClick = { newSubject = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("New subject") }
            for (subject in loaded.subjects) AppCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(subject.name, style = MaterialTheme.typography.titleMedium)
                    for (schoolClass in loaded.classes.filter { it.subject.id == subject.id }) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(schoolClass.name, style = MaterialTheme.typography.bodyLarge)
                        Text(teachersLine(schoolClass), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { teachersOf = schoolClass }) { Text("Teachers") }
                            OutlinedButton(onClick = { studentFor = schoolClass }) { Text("Add a student") }
                        }
                    }
                    if (loaded.year != null) TextButton(onClick = { newClassFor = subject }) { Text("New class in ${subject.name}") }
                }
            }
        }
    }
    if (newSubject) TextDialog("New subject", listOf("Name"), "Create", { newSubject = false }, { values ->
        newSubject = false
        scope.attempt({ problem = it }, { reload++ }) { api.createSubject(values[0]) }
    })
    newClassFor?.let { subject ->
        val year = data?.year
        if (year != null) TextDialog("New class in ${subject.name}", listOf("Class name, for example 7-Rose"), "Create", { newClassFor = null }, { values ->
            newClassFor = null
            scope.attempt({ problem = it }, { reload++ }) { api.createClass(subject.id, values[0], year.id) }
        })
    }
    studentFor?.let { schoolClass ->
        TextDialog("Add a student to ${schoolClass.name}", listOf("Name", "Student number (optional)"), "Add", { studentFor = null }, { values ->
            studentFor = null
            scope.attempt({ problem = it }) { api.addStudent(schoolClass.id, values[0], values[1]) }
        }, hint = "A student number identifies a student across the whole school.")
    }
    teachersOf?.let { schoolClass ->
        val everyone = data?.faculty.orEmpty()
        AlertDialog(
            onDismissRequest = { teachersOf = null; reload++ },
            title = { Text("Who teaches ${schoolClass.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (everyone.isEmpty()) Text("There are no faculty accounts yet. Invite some under People.")
                    for (teacher in everyone) {
                        var teaches by remember(teacher.id, schoolClass.id) { mutableStateOf(schoolClass.faculty.any { it.id == teacher.id }) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(teaches, { checked ->
                                teaches = checked
                                scope.attempt({ problem = it }) { if (checked) api.assignTeacher(schoolClass.id, teacher.id) else api.removeTeacher(schoolClass.id, teacher.id) }
                            })
                            Text(teacher.name)
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { teachersOf = null; reload++ }) { Text("Done") } },
        )
    }
}

fun teachersLine(schoolClass: ClassEntry): String =
    if (schoolClass.faculty.isEmpty()) "No teacher yet" else "Taught by " + schoolClass.faculty.joinToString(", ") { it.name }

private class ReleaseData(val classes: List<ClassEntry>)

/** Which classes may see an exam's results on their web page. Needs the "release results" permission, which the server enforces. */
@Composable
fun ReleasesScreen(api: SchoolApi, onBack: () -> Unit) {
    var problem by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<ClassEntry?>(null) }
    val classes by produceState<List<ClassEntry>?>(null) {
        value = try { api.currentYear()?.let { api.classes(it.id) }.orEmpty() } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) { problem = schoolProblem(failure); null }
    }
    val chosen = picked
    if (chosen != null) { ReleaseClassScreen(api, chosen) { picked = null }; return }
    ScreenColumn("Release results", "Choose a class", onBack) {
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (classes == null && problem == null) Text("Loading…")
        if (classes?.isEmpty() == true) Text("There are no classes this school year.")
        for (schoolClass in classes.orEmpty()) AppCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(schoolClass.name, style = MaterialTheme.typography.bodyLarge)
                    Text(schoolClass.subject.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = { picked = schoolClass }) { Text("Open") }
            }
        }
    }
}

@Composable
private fun ReleaseClassScreen(api: SchoolApi, schoolClass: ClassEntry, onBack: () -> Unit) {
    var problem by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val rows by produceState<List<Pair<KeyToApprove, Boolean>>?>(null, reload) {
        value = try {
            api.readyKeys(schoolClass.subject.id).map { key -> key to (schoolClass.id in api.releasedClasses(key.id)) }
        } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) { problem = schoolProblem(failure); null }
    }
    ScreenColumn(schoolClass.name, "Results students can see", onBack) {
        Text("Switch an exam on to let this class's students see their own result on their web page. Switch it off to take it back.", style = MaterialTheme.typography.bodyMedium)
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (rows == null && problem == null) Text("Loading…")
        if (rows?.isEmpty() == true) Text("There are no approved answer keys for ${schoolClass.subject.name} yet.")
        for ((key, released) in rows.orEmpty()) AppCard {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(key.name, style = MaterialTheme.typography.bodyLarge)
                    Text(if (released) "Students can see it" else "Hidden from students", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(released, { on -> scope.attempt({ problem = it }, { reload++ }) { if (on) api.releaseTo(key.id, schoolClass.id) else api.withdrawFrom(key.id, schoolClass.id) } })
            }
        }
    }
}

/** Corrections faculty asked for, to approve or turn down. */
@Composable
fun CorrectionsScreen(api: SchoolApi, onBack: () -> Unit) {
    var reload by remember { mutableStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    var turningDown by remember { mutableStateOf<WaitingCorrection?>(null) }
    val scope = rememberCoroutineScope()
    val waiting by produceState<List<WaitingCorrection>?>(null, reload) {
        value = try { api.waitingCorrections() } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) { problem = schoolProblem(failure); null }
    }
    ScreenColumn("Corrections to approve", "Asked for by faculty", onBack) {
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (waiting == null && problem == null) Text("Loading…")
        if (waiting?.isEmpty() == true) Text("Nothing is waiting for you.")
        for (correction in waiting.orEmpty()) AppCard {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${correction.student ?: "An unnamed sheet"} · ${correction.key}", style = MaterialTheme.typography.titleMedium)
                Text("${correction.className} · asked by ${correction.requestedBy}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Score ${correction.scoreBefore} to ${correction.scoreAfter} of ${correction.total}", style = MaterialTheme.typography.bodyLarge)
                Text(describeChanges(correction.items), style = MaterialTheme.typography.bodyMedium)
                Text("Reason: ${reasonLabel(correction.reasonCode)}" + (correction.reasonNote?.let { ". $it" } ?: ""), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { scope.attempt({ problem = it }, { reload++ }) { api.approveCorrection(correction.id) } }) { Text("Approve") }
                    TextButton(onClick = { turningDown = correction }) { Text("Turn down") }
                }
            }
        }
    }
    turningDown?.let { correction ->
        var reason by remember(correction.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { turningDown = null },
            title = { Text("Turn down this correction?") },
            text = { OutlinedTextField(reason, { reason = it }, label = { Text("Why") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { Button(onClick = { turningDown = null; scope.attempt({ problem = it }, { reload++ }) { api.turnDownCorrection(correction.id, reason) } }, enabled = reason.isNotBlank()) { Text("Turn down") } },
            dismissButton = { TextButton(onClick = { turningDown = null }) { Text("Cancel") } },
        )
    }
}

/** The school year and its terms. Dates are written year-month-day, for example 2026-06-01. */
@Composable
fun CalendarScreen(api: SchoolApi, onBack: () -> Unit) {
    var reload by remember { mutableStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    var newYear by remember { mutableStateOf(false) }
    var termFor by remember { mutableStateOf<YearEntry?>(null) }
    val scope = rememberCoroutineScope()
    val years by produceState<List<YearEntry>?>(null, reload) {
        value = try { api.schoolYears() } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) { problem = schoolProblem(failure); null }
    }
    ScreenColumn("School year and terms", "Dates as 2026-06-01", onBack) {
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = { newYear = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("New school year") }
        if (years == null && problem == null) Text("Loading…")
        for (year in years.orEmpty()) AppCard {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(year.label + if (year.isCurrent) "  · current" else "", style = MaterialTheme.typography.titleMedium)
                Text("${year.startsOn} to ${year.endsOn}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                for (term in year.terms) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(term.name + if (term.isCurrent) "  · current" else "", Modifier.weight(1f))
                    if (!term.isCurrent && year.isCurrent) TextButton(onClick = { scope.attempt({ problem = it }, { reload++ }) { api.makeTermCurrent(term.id) } }) { Text("Make current") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { termFor = year }) { Text("Add a term") }
                    if (!year.isCurrent) OutlinedButton(onClick = { scope.attempt({ problem = it }, { reload++ }) { api.makeYearCurrent(year.id) } }) { Text("Make current") }
                }
            }
        }
    }
    if (newYear) TextDialog("New school year", listOf("Label, for example 2026-2027", "Starts on", "Ends on"), "Create", { newYear = false }, { values ->
        newYear = false
        scope.attempt({ problem = it }, { reload++ }) { api.createYear(values[0], values[1], values[2]) }
    })
    termFor?.let { year ->
        TextDialog("Add a term to ${year.label}", listOf("Name, for example 1st Semester", "Starts on", "Ends on"), "Add", { termFor = null }, { values ->
            termFor = null
            scope.attempt({ problem = it }, { reload++ }) { api.createTerm(year.id, values[0], (year.terms.maxOfOrNull { it.position } ?: 0) + 1, values[1], values[2]) }
        })
    }
}

private val AUDIT_FILTERS = listOf("" to "Everything", "auth." to "Sign-ins", "user." to "People", "key." to "Answer keys", "scan." to "Scans", "student_page." to "Student pages")

/** Who did what and when, newest first, with a check that the record hasn't been changed afterwards. */
@Composable
fun AuditScreen(api: SchoolApi, onBack: () -> Unit) {
    var filter by remember { mutableStateOf("") }
    var lines by remember { mutableStateOf<List<AuditLine>>(emptyList()) }
    var nextBefore by remember { mutableStateOf<Long?>(null) }
    var loading by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf<String?>(null) }
    var check by remember { mutableStateOf<AuditCheck?>(null) }
    val scope = rememberCoroutineScope()
    fun load(more: Boolean) {
        loading = true
        scope.attempt({ problem = it }) {
            try {
                val page = api.audit(if (more) nextBefore else null, filter)
                lines = if (more) lines + page.entries else page.entries
                nextBefore = page.nextBefore
            } finally { loading = false }
        }
    }
    androidx.compose.runtime.LaunchedEffect(filter) { load(false) }
    ScreenColumn("Activity log", "Newest first", onBack) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((prefix, label) in AUDIT_FILTERS) FilterChip(selected = filter == prefix, onClick = { filter = prefix }, label = { Text(label) })
        }
        OutlinedButton(onClick = { scope.attempt({ problem = it }) { check = api.verifyAudit() } }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Check that nothing was changed") }
        check?.let { Text(auditCheckLine(it), color = if (it.intact) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (loading && lines.isEmpty()) Text("Loading…")
        for (line in lines) AppCard {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(line.summary, style = MaterialTheme.typography.bodyMedium)
                Text("${line.actor} · ${line.at.replace('T', ' ').removeSuffix("Z")} · ${line.action}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (nextBefore != null) OutlinedButton(onClick = { load(true) }, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text(if (loading) "Loading…" else "Older entries") }
    }
}

fun auditCheckLine(check: AuditCheck): String =
    if (check.intact) "The record is intact: all ${check.entriesChecked} entries are as they were written."
    else "The record was changed: entry ${check.firstBrokenEntryId} ${check.problem ?: "doesn't fit"}. Tell your developer."
