package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.localOffsetMillis
import dev.jaysonguillen.opticbubbles.ui.theme.status
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * The Release center. Where every exam of every class stands (released, scheduled or not released yet) with what blocks it, and what a teacher or admin can do about it:
 * release now, schedule for later, release to all classes, release everything that is ready in a class, take it back with a reason, choose what students see with each
 * exam. The school's server holds the rules. Every action is a switch the superadmin can turn off for a role, subject, class or person: the
 * server says, class by class, what is allowed, and a button that is turned off stays visible but disabled with the reason beside it, so nobody wonders where it went.
 * A release the server holds back (sheets nobody has been named for, corrections still waiting) asks the person to confirm instead of failing.
 *
 * Built the MVI way: [FacultyReleaseHost] makes the store and collects its state, [FacultyReleaseScreen] is stateless (State in, Intents out), and the rules and the calls to the school
 * are in ReleaseDomain.kt and ReleaseContract.kt.
 */
@Composable
fun FacultyReleaseHost(api: SchoolApi, onBack: () -> Unit) {
    val store = rememberScreenStore("releases") { scope ->
        val repository = FacultyReleaseServerRepository(api)
        FacultyReleaseStore(LoadReleaseOverview(repository), ReleaseExams(repository), WithdrawRelease(repository), LoadReleaseHistory(repository), ChooseExamOptions(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(FacultyReleaseIntent.Start) }
    FacultyReleaseScreen(state, store::onIntent, onBack)
}

@Composable
fun FacultyReleaseScreen(state: FacultyReleaseState, onIntent: (FacultyReleaseIntent) -> Unit, onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("Release results", subtitle = "Choose what students can see", onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.message?.let { Text(it, color = MaterialTheme.status.good, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
            state.refused?.let { Text(it, color = MaterialTheme.status.warn, style = MaterialTheme.typography.bodyMedium) }
            val current = state.overview
            if (current == null && state.problem == null) Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (current != null) {
                ReleaseSummaryTiles(current.summary)
                if (!current.canRelease) {
                    Text("Your school hasn't allowed you to release results. You can still see where each exam stands.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ReleaseFilters(current, state.filter, { onIntent(FacultyReleaseIntent.PickFilter(it)) }, state.subjectId, { onIntent(FacultyReleaseIntent.PickSubject(it)) })
                val blocks = state.blocks
                if (current.classes.isEmpty()) Text("Nothing to release yet. Exams appear here once sheets are scanned for a class.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (blocks.isEmpty()) Text("No exams under this filter.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                for (block in blocks) ClassReleaseBlock(
                    block = block, overview = current, working = state.working, canRelease = current.canRelease,
                    onRelease = { items -> onIntent(FacultyReleaseIntent.Release(items)) },
                    onSchedule = { items, title -> onIntent(FacultyReleaseIntent.AskSchedule(items, title)) },
                    onWithdraw = { items, title -> onIntent(FacultyReleaseIntent.AskWithdraw(items, title)) },
                    onHistory = { item, title -> onIntent(FacultyReleaseIntent.ShowHistory(item, title)) },
                    onOption = { exam, option -> onIntent(FacultyReleaseIntent.ToggleOption(exam, block.schoolClass.id, option)) },
                )
            }
        }
    }

    state.held?.let { waiting ->
        ConfirmReleaseDialog(
            lines = waiting.lines, scheduled = waiting.releaseAt != null, cannotConfirm = waiting.cannotConfirm,
            onConfirm = { onIntent(FacultyReleaseIntent.ConfirmHeld) }, onCancel = { onIntent(FacultyReleaseIntent.CancelHeld) },
        )
    }
    state.scheduling?.let { pick -> ScheduleDialog(pick.title, onPick = { iso -> onIntent(FacultyReleaseIntent.ScheduleAt(iso)) }, onCancel = { onIntent(FacultyReleaseIntent.CancelDialog) }) }
    state.withdrawing?.let { pick -> WithdrawDialog(pick.title, onTakeBack = { note -> onIntent(FacultyReleaseIntent.TakeBack(note)) }, onCancel = { onIntent(FacultyReleaseIntent.CancelDialog) }) }
    state.history?.let { view -> ReleaseHistoryDialog(view) { onIntent(FacultyReleaseIntent.CloseHistory) } }
}

/** The counts at the top: released, not released, and the ones that need attention. */
@Composable
private fun ReleaseSummaryTiles(summary: ReleaseSummary) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SummaryTile("Released", summary.released, MaterialTheme.status.good, Modifier.weight(1f))
        SummaryTile("Not released", summary.notReleased, MaterialTheme.colorScheme.outline, Modifier.weight(1f))
        SummaryTile("Needs attention", summary.needsAttention, MaterialTheme.status.warn, Modifier.weight(1f))
    }
}

@Composable
private fun SummaryTile(label: String, count: Int, accent: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    AppCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("$count", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = accent)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Filter by where the exam stands, and by subject when there is more than one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReleaseFilters(overview: ReleaseOverview, filter: ReleaseFilter, onFilter: (ReleaseFilter) -> Unit, subjectId: String?, onSubject: (String?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (option in ReleaseFilter.entries) FilterChip(filter == option, { onFilter(option) }, label = { Text(option.label) }, colors = brandChipColors())
    }
    val subjects = overview.classes.map { it.subject }.distinctBy { it.id }
    if (subjects.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilterChip(subjectId == null, { onSubject(null) }, label = { Text("All subjects") }, colors = brandChipColors())
        for (subject in subjects) FilterChip(subjectId == subject.id, { onSubject(subject.id) }, label = { Text(subject.name) }, colors = brandChipColors())
    }
}

/** A class: its name, a button to release everything that is ready, then its exams. */
@Composable
private fun ClassReleaseBlock(
    block: ReleaseClassBlock, overview: ReleaseOverview, working: Boolean, canRelease: Boolean,
    onRelease: (List<ExamInClass>) -> Unit, onSchedule: (List<ExamInClass>, String) -> Unit, onWithdraw: (List<ExamInClass>, String) -> Unit, onHistory: (ExamInClass, String) -> Unit,
    onOption: (ReleaseExam, PageOption) -> Unit,
) {
    val ready = block.readyToRelease()
    val mayRelease = block.may(Capabilities.RELEASE_NOW).allowed
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text("${block.subject.name} · ${block.schoolClass.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("${block.enrolled} students", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (canRelease && ready.isNotEmpty()) FilledTonalButton(onClick = { onRelease(ready) }, enabled = !working && mayRelease, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
            Text("Release all ready (${ready.size})")
        }
    }
    for (exam in block.exams) ExamReleaseCard(
        exam = exam, classBlock = block, working = working, canRelease = canRelease, others = overview.otherClassesOf(exam.key.id, block.schoolClass.id),
        bulkBlocked = overview.bulkBlockedReason(exam.key.id, block.schoolClass.id),
        onRelease = onRelease, onSchedule = onSchedule, onWithdraw = onWithdraw, onHistory = onHistory, onOption = onOption,
    )
}

/** The colour that goes with where an exam stands: green released, the brand colour for scheduled, amber when something blocks it, grey otherwise. */
@Composable
private fun examAccent(exam: ReleaseExam) = when {
    exam.state == ReleaseExam.RELEASED -> MaterialTheme.status.good
    exam.state == ReleaseExam.SCHEDULED -> MaterialTheme.colorScheme.primary
    !exam.ready -> MaterialTheme.status.warn
    else -> MaterialTheme.colorScheme.outline
}

/** A reason beside something that is switched off: a small lock and the words. */
@Composable
private fun SwitchedOffLine(label: String, reason: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("$label: $reason", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * One exam in one class: its state, how many students are scored, what blocks it, what last happened, the actions that make sense for where it stands (each disabled, with
 * the reason, when it is switched off for the class) and what students see with it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExamReleaseCard(
    exam: ReleaseExam, classBlock: ReleaseClassBlock, working: Boolean, canRelease: Boolean, others: List<ExamInClass>, bulkBlocked: String?,
    onRelease: (List<ExamInClass>) -> Unit, onSchedule: (List<ExamInClass>, String) -> Unit, onWithdraw: (List<ExamInClass>, String) -> Unit, onHistory: (ExamInClass, String) -> Unit,
    onOption: (ReleaseExam, PageOption) -> Unit,
) {
    val here = ExamInClass(exam.key.id, classBlock.schoolClass.id)
    val title = "${exam.key.name} · ${classBlock.schoolClass.name}"
    val accent = examAccent(exam)
    val can = { capability: String -> !working && classBlock.may(capability).allowed }
    val offered = when (exam.state) {
        ReleaseExam.RELEASED -> setOf(Capabilities.WITHDRAW_RELEASE)
        ReleaseExam.SCHEDULED -> setOf(Capabilities.RELEASE_NOW, Capabilities.SCHEDULE_RELEASE, Capabilities.WITHDRAW_RELEASE)
        else -> setOf(Capabilities.RELEASE_NOW, Capabilities.SCHEDULE_RELEASE) + if (others.isNotEmpty()) setOf(Capabilities.RELEASE_BULK) else emptySet()
    }
    AppCard(Modifier.fillMaxWidth().testTag("exam:${exam.key.name}")) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(accent))
            Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(exam.key.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    when (exam.state) {
                        ReleaseExam.RELEASED -> GoodPill(exam.statusWord(), Icons.Rounded.Check)
                        ReleaseExam.SCHEDULED -> Pill(exam.statusWord(), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        else -> Pill(exam.statusWord(), MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(exam.progressLine(), style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(
                    progress = { if (exam.enrolled == 0) 0f else (exam.scored.toFloat() / exam.enrolled).coerceIn(0f, 1f) }, color = accent, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                )
                if (exam.warnings.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (warning in exam.warnings) if (warning.blocking) WarnPill(warningText(warning)) else InfoPill(warningText(warning))
                }
                exam.activityLine()?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    // When the school has not allowed releasing at all the note at the top says so and the release buttons are not offered (only History is).
                    if (canRelease) when (exam.state) {
                        ReleaseExam.RELEASED -> OutlinedButton(onClick = { onWithdraw(listOf(here), title) }, enabled = can(Capabilities.WITHDRAW_RELEASE)) { Text("Take back") }
                        ReleaseExam.SCHEDULED -> {
                            Button(onClick = { onRelease(listOf(here)) }, enabled = can(Capabilities.RELEASE_NOW)) { Text("Release now") }
                            OutlinedButton(onClick = { onSchedule(listOf(here), title) }, enabled = can(Capabilities.SCHEDULE_RELEASE)) { Text("Reschedule") }
                            TextButton(onClick = { onWithdraw(listOf(here), title) }, enabled = can(Capabilities.WITHDRAW_RELEASE)) { Text("Cancel schedule") }
                        }
                        else -> {
                            Button(onClick = { onRelease(listOf(here)) }, enabled = can(Capabilities.RELEASE_NOW)) { Text("Release") }
                            OutlinedButton(onClick = { onSchedule(listOf(here), title) }, enabled = can(Capabilities.SCHEDULE_RELEASE)) { Text("Schedule") }
                            if (others.isNotEmpty()) TextButton(onClick = { onRelease(listOf(here) + others) }, enabled = can(Capabilities.RELEASE_BULK) && bulkBlocked == null) { Text("Release to all ${others.size + 1} classes") }
                        }
                    }
                    TextButton(onClick = { onHistory(here, title) }) { Text("History") }
                }
                if (canRelease) for ((label, reason) in classBlock.switchedOff(offered)) SwitchedOffLine(label, reason)
                // Another class's switch can hold the all-classes button back even when this class allows it: say whose.
                if (canRelease && bulkBlocked != null && Capabilities.RELEASE_BULK in offered && classBlock.may(Capabilities.RELEASE_BULK).allowed) SwitchedOffLine("Release to all classes", bulkBlocked)
                PageOptionsRow(exam, classBlock, working, onOption)
            }
        }
    }
}

/** What students see with this exam: the score always, and the marked sheet, class average and passing mark as the teacher chooses (if the school allows choosing). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageOptionsRow(exam: ReleaseExam, classBlock: ReleaseClassBlock, working: Boolean, onOption: (ReleaseExam, PageOption) -> Unit) {
    val permission = classBlock.may(Capabilities.EXAM_PAGE_OPTIONS)
    val options = exam.options
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Students see: ${options.summary()}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (option in PageOption.entries) FilterChip(
                selected = when (option) { PageOption.MarkedSheet -> options.showMarkedSheet; PageOption.ClassAverage -> options.showClassAverage; PageOption.PassingMark -> options.showPassMark },
                onClick = { onOption(exam, option) }, enabled = permission.allowed && !working, label = { Text(option.label) }, colors = brandChipColors(),
            )
        }
        if (!permission.allowed) SwitchedOffLine("Student page", permission.reason ?: "Turned off.")
    }
}

/** What the school held back, and the question: release anyway? When this person may not confirm over a warning, the reason replaces the button. */
@Composable
private fun ConfirmReleaseDialog(lines: List<String>, scheduled: Boolean, cannotConfirm: String?, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Not ready yet", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("Students would see scores that may still change:", style = MaterialTheme.typography.bodyMedium)
                for (line in lines) Text(line, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.status.warn)
                if (cannotConfirm != null) SwitchedOffLine("Release anyway", cannotConfirm)
            }
        },
        confirmButton = { if (cannotConfirm == null) Button(onClick = onConfirm) { Text(if (scheduled) "Schedule anyway" else "Release anyway") } else Button(onClick = onCancel) { Text("OK") } },
        dismissButton = { if (cannotConfirm == null) TextButton(onClick = onCancel) { Text("Not yet") } },
    )
}

/** Pick when students should see it: a few times to choose from. */
@Composable
private fun ScheduleDialog(title: String, onPick: (String) -> Unit, onCancel: () -> Unit) {
    val presets = remember {
        val now = Clock.System.now().toEpochMilliseconds()
        schedulePresets(now, localOffsetMillis(now))
    }
    var chosen by remember { mutableStateOf(0) }
    AlertDialog(
        onDismissRequest = onCancel,
        shape = RoundedCornerShape(28.dp),
        title = { Column { Text("Schedule", fontWeight = FontWeight.Bold); Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) } },
        text = {
            Column {
                presets.forEachIndexed { index, preset ->
                    Row(Modifier.fillMaxWidth().selectable(selected = chosen == index, onClick = { chosen = index }, role = Role.RadioButton), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = chosen == index, onClick = null, modifier = Modifier.padding(end = 10.dp, top = 8.dp, bottom = 8.dp))
                        Text(preset.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onPick(presets[chosen].iso) }) { Text("Schedule") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

/** Taking results back: an optional reason that is kept in the history. */
@Composable
private fun WithdrawDialog(title: String, onTakeBack: (String?) -> Unit, onCancel: () -> Unit) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        shape = RoundedCornerShape(28.dp),
        title = { Column { Text("Take back", fontWeight = FontWeight.Bold); Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) } },
        text = {
            OutlinedTextField(note, { note = it.take(255) }, label = { Text("Reason (optional)") }, singleLine = true, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { Button(onClick = { onTakeBack(note.trim().ifEmpty { null }) }) { Text("Take back") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

/** Who released the exam to this class and who took it back, and when. */
@Composable
private fun ReleaseHistoryDialog(view: FacultyReleaseHistoryView, onClose: () -> Unit) {
    val title = view.title
    val problem = view.problem
    val events = view.events
    AlertDialog(
        onDismissRequest = onClose,
        shape = RoundedCornerShape(28.dp),
        title = { Column { Text("History", fontWeight = FontWeight.Bold); Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (events == null && problem == null) Text("Loading…")
                if (events?.isEmpty() == true) Text("Nothing has been released to this class yet.", style = MaterialTheme.typography.bodyMedium)
                for (event in events.orEmpty().asReversed()) Column {
                    Text(
                        when (event.action) { "withdrawn" -> "Taken back"; "scheduled" -> "Scheduled"; else -> "Released" } + (event.by?.let { " by $it" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    )
                    Text(momentText(event.at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    event.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (event.confirmedWarnings.isNotEmpty()) Text(
                        "Confirmed anyway: " + event.confirmedWarnings.joinToString(", ") { warningName(it) },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.status.warn,
                    )
                }
            }
        },
        confirmButton = { Button(onClick = onClose) { Text("Close") } },
    )
}
