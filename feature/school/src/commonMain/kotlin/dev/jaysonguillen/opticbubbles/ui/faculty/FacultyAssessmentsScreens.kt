package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import dev.jaysonguillen.opticbubbles.ui.theme.BrandGradient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.ui.theme.status

/**
 * The teacher's online assessments: the list of them, a way to make one, and what prepares it (write the questionnaire, open it for students, close or delete it).
 * Built the MVI way: [FacultyAssessmentsHost] makes the store and collects its state, [FacultyAssessmentsScreen] is stateless (State in, Intents out). Going to the room
 * or the questionnaire is navigation, so those are callbacks and not Intents.
 */
@Composable
fun FacultyAssessmentsHost(
    api: SchoolApi, onOpenRoom: (assessmentId: String, title: String) -> Unit, onOpenQuestionnaire: (keyId: String, keyName: String) -> Unit, onBack: () -> Unit,
) {
    val store = rememberScreenStore("facultyAssessments") { scope ->
        val repository = FacultyAssessmentsServerRepository(api)
        FacultyAssessmentsStore(
            LoadFacultyAssessments(repository), LoadFacultyAssessmentsSetup(repository), LoadFacultyAssessmentsKeys(repository), LoadFacultyAssessmentsProgress(repository),
            CreateFacultyAssessments(repository), OpenFacultyAssessment(repository), ShowFacultyAssessmentLink(repository), CloseFacultyAssessment(repository),
            DeleteFacultyAssessment(repository), scope,
        )
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(FacultyAssessmentsIntent.Start) }
    FacultyAssessmentsScreen(state, store::onIntent, onOpenRoom, onOpenQuestionnaire, onBack)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FacultyAssessmentsScreen(
    state: FacultyAssessmentsState, onIntent: (FacultyAssessmentsIntent) -> Unit,
    onOpenRoom: (assessmentId: String, title: String) -> Unit, onOpenQuestionnaire: (keyId: String, keyName: String) -> Unit, onBack: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("Online assessment", subtitle = "Questionnaires students answer on their own device", onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            FacultyAssessmentsHero(state.items.orEmpty(), onNew = { onIntent(FacultyAssessmentsIntent.OpenNew) })
            state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.message?.let { Text(it, color = MaterialTheme.status.good, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (option in FacultyAssessmentsFilter.entries) FilterChip(
                    state.filter == option, { onIntent(FacultyAssessmentsIntent.PickFilter(option)) }, label = { Text(option.label) }, colors = brandChipColors(),
                    modifier = Modifier.testTag("assess:filter:${option.name}"),
                )
            }
            val items = state.items
            if (items == null && state.problem == null) Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            if (items != null && items.isEmpty()) EmptyState(Icons.Rounded.Quiz, "No online assessments yet", "Make one from an answer key with New assessment.")
            else if (items != null && state.visible.isEmpty()) EmptyState(Icons.Rounded.FilterList, "Nothing here", "No assessment is ${state.filter.label.lowercase()}.")
            for (item in state.visible) FacultyAssessmentsCard(item, state.progress[item.key.id], state.working, onIntent, onOpenRoom, onOpenQuestionnaire)
        }
    }

    state.newAssessment?.let { box ->
        FacultyAssessmentsNewDialog(box, state.progress, state.blockedClassIds, creating = state.working == FacultyAssessmentsState.CREATING, onIntent, onOpenRoom, onOpenQuestionnaire)
    }
    state.linkView?.let { view -> FacultyAssessmentsLinkDialog(view) { onIntent(FacultyAssessmentsIntent.CloseLink) } }
}

/** The colour that says where an assessment stands: green while open, amber as a draft, grey once closed. */
@Composable
private fun facultyAssessmentsTint(status: String): Color = when (status) {
    FacultyAssessmentsStatus.OPEN -> MaterialTheme.status.good
    FacultyAssessmentsStatus.DRAFT -> MaterialTheme.status.warn
    else -> MaterialTheme.colorScheme.outline
}

/** The top of the page: how many assessments are open, in draft and closed as three coloured tiles, and the New assessment button. It does not repeat the screen's name, which the header already says. */
@Composable
private fun FacultyAssessmentsHero(items: List<FacultyAssessmentsItem>, onNew: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(BrandGradient).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (status in listOf(FacultyAssessmentsStatus.OPEN, FacultyAssessmentsStatus.DRAFT, FacultyAssessmentsStatus.CLOSED)) {
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.18f)).padding(horizontal = 12.dp, vertical = 10.dp)
                        .semantics(mergeDescendants = true) {}.testTag("assess:count:$status"),
                ) {
                    Text("${items.count { it.status == status }}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = Color.White)
                    Text(facultyAssessmentsStatusLabel(status), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                }
            }
        }
        Button(
            onClick = onNew, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth().testTag("assess:new"),
        ) {
            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("New assessment")
        }
    }
}

private val ClassPillTones = listOf(
    Color(0xFF2F7BEA) to Color(0xFFDCE8FB), Color(0xFF1B8A4B) to Color(0xFFD5F5E1), Color(0xFFB86E00) to Color(0xFFFFE8C2),
    Color(0xFF8E44AD) to Color(0xFFEBDDF3), Color(0xFF0E8A8A) to Color(0xFFD3F0F0), Color(0xFFC0392B) to Color(0xFFF8DAD6),
)

/** Each class as its own coloured pill, side by side (never "A + B"): the colour is the class's, the same wherever it shows. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FacultyAssessmentsClassPills(classNames: List<String>) {
    if (classNames.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.testTag("assess:class-pills")) {
        for (className in classNames) {
            val (content, container) = ClassPillTones[facultyAssessmentsClassTone(className, ClassPillTones.size)]
            Box(Modifier.testTag("assess:class-pill:$className")) { Pill(className, container, content) }
        }
    }
}

/** A button's label with a small icon in front. */
@Composable
private fun FacultyAssessmentsLabel(icon: ImageVector, text: String, tint: Color = Color.Unspecified) {
    Icon(icon, null, Modifier.size(18.dp), tint = tint)
    Spacer(Modifier.width(6.dp))
    Text(text)
}

/** Who has got where, as one bar split into submitted, answering, waiting and not here, with the four numbers under it. */
@Composable
private fun FacultyAssessmentsProgressBar(counts: FacultyAssessmentsCounts) {
    val parts = listOf(
        Triple(counts.submitted, MaterialTheme.status.good, Icons.Rounded.CheckCircle to "Submitted"),
        Triple(counts.ongoing, MaterialTheme.colorScheme.primary, Icons.Rounded.Edit to "Answering"),
        Triple(counts.waiting, MaterialTheme.status.warn, Icons.Rounded.HourglassEmpty to "Waiting"),
        Triple(counts.notHere, MaterialTheme.colorScheme.outline, Icons.Rounded.PersonOff to "Not here"),
    )
    val total = parts.sumOf { it.first }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (total > 0) for ((count, color, _) in parts) if (count > 0) Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(color))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for ((count, color, iconAndName) in parts) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(iconAndName.first, iconAndName.second, Modifier.size(16.dp), tint = color)
                Text("$count", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** One assessment: a stripe in its status colour, the title and status, where it is for, small icon chips for time, start and classes, who has got where, and the buttons that fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FacultyAssessmentsCard(
    item: FacultyAssessmentsItem, progress: FacultyAssessmentsProgress?, working: String?, onIntent: (FacultyAssessmentsIntent) -> Unit,
    onOpenRoom: (String, String) -> Unit, onOpenQuestionnaire: (String, String) -> Unit,
) {
    val actions = facultyAssessmentsActionsFor(item.status)
    val clipboard = LocalClipboardManager.current
    val idle = working == null
    val openBlock = facultyAssessmentsOpenBlock(progress)
    val tint = facultyAssessmentsTint(item.status)
    AppCard(Modifier.fillMaxWidth().testTag("assess:${item.id}")) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(tint))
            Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        FacultyAssessmentsClassPills(facultyAssessmentsClassNames(item))
                        facultyAssessmentsSubtitle(item).takeIf { it.isNotBlank() }?.let { line ->
                            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    val label = facultyAssessmentsStatusLabel(item.status)
                    when (item.status) {
                        FacultyAssessmentsStatus.OPEN -> GoodPill(label, Icons.Rounded.Sensors)
                        FacultyAssessmentsStatus.CLOSED -> Pill(label, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant, Icons.Rounded.Lock)
                        else -> Pill(label, MaterialTheme.status.warnContainer, MaterialTheme.status.onWarnContainer, Icons.Rounded.EditNote)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    InfoPill(facultyAssessmentsTimeLabel(item.timeLimitMinutes), Icons.Rounded.Timer)
                    InfoPill(facultyAssessmentsStartModeLabel(item.startMode), Icons.Rounded.PlayCircle)
                    facultyAssessmentsClassCountLabel(item)?.let { label -> Box(Modifier.testTag("assess:${item.id}:classes")) { InfoPill(label, Icons.Rounded.Groups) } }
                    if (item.counts.enrolled > 0) InfoPill("${item.counts.enrolled}", Icons.Rounded.Person)
                }
                if (item.status != FacultyAssessmentsStatus.DRAFT && item.counts.enrolled > 0) FacultyAssessmentsProgressBar(item.counts)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    if (actions.writeQuestionnaire) OutlinedButton(
                        onClick = { onOpenQuestionnaire(item.key.id, item.key.name) }, modifier = Modifier.testTag("assess:${item.id}:questionnaire"),
                    ) { FacultyAssessmentsLabel(Icons.Rounded.EditNote, "Write questionnaire") }
                    if (actions.openForStudents) Button(
                        onClick = { onIntent(FacultyAssessmentsIntent.OpenForStudents(item.id)) }, enabled = idle && openBlock == null, modifier = Modifier.testTag("assess:${item.id}:open"),
                    ) { FacultyAssessmentsLabel(Icons.Rounded.PlayArrow, "Open for students") }
                    if (actions.openRoom) {
                        val openRoom = { onOpenRoom(item.id, item.title) }
                        if (item.status == FacultyAssessmentsStatus.OPEN) Button(onClick = openRoom, modifier = Modifier.testTag("assess:${item.id}:room")) { FacultyAssessmentsLabel(Icons.Rounded.Sensors, "Open room") }
                        // A closed room is no longer open to anyone: what is left to do there is look at the answers and the scores.
                        else OutlinedButton(onClick = openRoom, modifier = Modifier.testTag("assess:${item.id}:room")) { FacultyAssessmentsLabel(Icons.Rounded.Assessment, "View results") }
                    }
                    if (actions.copyLink) OutlinedButton(
                        onClick = {
                            // The list already carries an open assessment's link; only when it does not is the school asked.
                            val knownUrl = item.link?.url?.takeIf { it.isNotBlank() }
                            if (knownUrl != null) clipboard.setText(AnnotatedString(knownUrl)) else onIntent(FacultyAssessmentsIntent.ShowLink(item.id))
                        },
                        enabled = idle, modifier = Modifier.testTag("assess:${item.id}:copy"),
                    ) { FacultyAssessmentsLabel(Icons.Rounded.ContentCopy, "Copy link") }
                    if (actions.close) TextButton(onClick = { onIntent(FacultyAssessmentsIntent.CloseAssessment(item.id)) }, enabled = idle, modifier = Modifier.testTag("assess:${item.id}:close")) { Text("Close") }
                    if (actions.delete) TextButton(onClick = { onIntent(FacultyAssessmentsIntent.Delete(item.id)) }, enabled = idle, modifier = Modifier.testTag("assess:${item.id}:delete")) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                if (actions.openForStudents && openBlock != null) Text(openBlock, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.status.warn)
            }
        }
    }
}

/** The box that makes an assessment: subject, then key, then the classes, then the settings. Create stays off until the first problem is fixed, and the problem is said under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FacultyAssessmentsNewDialog(
    box: FacultyAssessmentsNew, progress: Map<String, FacultyAssessmentsProgress>, blockedClassIds: Set<String>, creating: Boolean, onIntent: (FacultyAssessmentsIntent) -> Unit,
    onOpenRoom: (String, String) -> Unit, onOpenQuestionnaire: (String, String) -> Unit,
) {
    box.results?.let { rows -> FacultyAssessmentsResultsDialog(rows, onIntent, onOpenRoom); return }
    val draft = box.draft
    val setup = box.setup
    val keyName = box.keyName
    val blocker = box.blocker
    AlertDialog(
        onDismissRequest = { onIntent(FacultyAssessmentsIntent.CancelNew) },
        shape = RoundedCornerShape(28.dp),
        title = { Text("New assessment", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (setup == null && box.problem == null) Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (setup != null) {
                    if (setup.subjects.isEmpty()) Text("You have no subjects yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Subject", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (subject in setup.subjects) FilterChip(
                            draft.subjectId == subject.id, { onIntent(FacultyAssessmentsIntent.PickSubject(subject.id)) }, label = { Text(subject.name) },
                            colors = brandChipColors(), modifier = Modifier.testTag("assess:subject:${subject.id}"),
                        )
                    }
                    if (draft.subjectId != null) {
                        Text("Answer key (the questionnaire)", style = MaterialTheme.typography.labelLarge)
                        val keys = box.keys
                        if (keys == null) Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else if (keys.isEmpty()) Text("This subject has no answer key ready to use.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (key in keys.orEmpty()) FilterChip(
                                draft.keyId == key.id, { onIntent(FacultyAssessmentsIntent.PickKey(key.id)) }, label = { Text(key.name) },
                                colors = brandChipColors(), modifier = Modifier.testTag("assess:key:${key.id}"),
                            )
                        }
                    }
                    val chosenProgress = draft.keyId?.let { progress[it] }
                    if (draft.keyId != null && keyName != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                chosenProgress?.let { "Questionnaire: ${facultyAssessmentsProgressLine(it)}" } ?: "Questionnaire: checking…",
                                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                                color = if (chosenProgress?.complete == true) MaterialTheme.status.good else MaterialTheme.status.warn,
                            )
                            if (chosenProgress != null && !chosenProgress.complete) OutlinedButton(
                                onClick = { onOpenQuestionnaire(draft.keyId, keyName) }, modifier = Modifier.testTag("assess:writeNow"),
                            ) { Text("Write it now") }
                        }
                    }
                    if (draft.subjectId != null) {
                        val classes = setup.classesOf(draft.subjectId)
                        Text("Classes", style = MaterialTheme.typography.labelLarge)
                        if (classes.isEmpty()) Text("This subject has no class this year.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val available = classes.filter { it.id !in blockedClassIds }
                            FilterChip(
                                available.isNotEmpty() && available.all { it.id in draft.classIds }, { onIntent(FacultyAssessmentsIntent.ToggleAllClasses) },
                                label = { Text("All classes") }, enabled = available.isNotEmpty(), colors = brandChipColors(), modifier = Modifier.testTag("assess:class:all"),
                            )
                            for (schoolClass in classes) {
                                val blocked = schoolClass.id in blockedClassIds
                                FilterChip(
                                    schoolClass.id in draft.classIds, { onIntent(FacultyAssessmentsIntent.ToggleClass(schoolClass.id)) },
                                    label = { Text(if (blocked) "${schoolClass.name} · Already has one" else schoolClass.name) }, enabled = !blocked,
                                    colors = brandChipColors(), modifier = Modifier.testTag("assess:class:${schoolClass.id}"),
                                )
                            }
                        }
                    }
                    if (draft.classIds.size > 1) {
                        Text("How should they take it?", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (mode in FacultyAssessmentsRoomMode.entries) FilterChip(
                                draft.roomMode == mode, { onIntent(FacultyAssessmentsIntent.PickRoomMode(mode)) }, label = { Text(mode.label) },
                                colors = brandChipColors(), modifier = Modifier.testTag("assess:mode:${mode.testName}"),
                            )
                        }
                    }
                    OutlinedTextField(
                        draft.title, { onIntent(FacultyAssessmentsIntent.SetTitle(it)) }, label = { Text("Title") }, placeholder = { Text(keyName ?: "Defaults to the key's name") },
                        singleLine = true, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().testTag("assess:title"),
                    )
                    if (draft.sharesRoom(draft.classIds.size)) Text("All the classes take it in one room, with one link.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else if (draft.classIds.size > 1) Text("The class name is added to the title on each assessment.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Time limit", style = MaterialTheme.typography.labelLarge)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { onIntent(FacultyAssessmentsIntent.StepMinutes(-1)) }, modifier = Modifier.testTag("assess:minutes:minus")) { Text("−5") }
                        Text(facultyAssessmentsTimeLabel(draft.minutes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("assess:minutes"))
                        OutlinedButton(onClick = { onIntent(FacultyAssessmentsIntent.StepMinutes(+1)) }, modifier = Modifier.testTag("assess:minutes:plus")) { Text("+5") }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (preset in FACULTY_ASSESSMENTS_TIME_PRESETS) FilterChip(
                            draft.minutes == preset, { onIntent(FacultyAssessmentsIntent.SetMinutes(preset)) }, label = { Text("$preset") }, colors = brandChipColors(),
                            modifier = Modifier.testTag("assess:preset:$preset"),
                        )
                    }
                    Text("Start", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (mode in FACULTY_ASSESSMENTS_START_MODES) FilterChip(
                            draft.startMode == mode, { onIntent(FacultyAssessmentsIntent.PickStartMode(mode)) }, label = { Text(facultyAssessmentsStartModeLabel(mode)) },
                            colors = brandChipColors(), modifier = Modifier.testTag("assess:mode:$mode"),
                        )
                    }
                    Text("Give back time for connection drops", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (minutes in FACULTY_ASSESSMENTS_GIVE_BACK_OPTIONS) FilterChip(
                            draft.giveBackMinutes == minutes, { onIntent(FacultyAssessmentsIntent.PickGiveBack(minutes)) }, label = { Text(facultyAssessmentsGiveBackLabel(minutes)) },
                            colors = brandChipColors(), modifier = Modifier.testTag("assess:giveback:$minutes"),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Shuffle choices for each student", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(draft.shuffleChoices, { onIntent(FacultyAssessmentsIntent.SetShuffle(it)) }, modifier = Modifier.testTag("assess:shuffle"))
                    }
                    if (chosenProgress != null && !chosenProgress.complete) Text(
                        "Finish the questionnaire to open it for students. Until then it can be saved as a draft.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.status.warn,
                    )
                }
                (box.problem ?: blocker?.takeIf { setup != null })?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (box.problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        confirmButton = {
            val ready = blocker == null && !creating
            // A draft only has to be valid; opening it for students also needs the questionnaire written.
            val questionnaireDone = draft.keyId?.let { progress[it] }?.complete == true
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onIntent(FacultyAssessmentsIntent.SetOpenNow(false)); onIntent(FacultyAssessmentsIntent.Create) }, enabled = ready, modifier = Modifier.testTag("assess:createDraft"),
                ) { Text("Create as draft") }
                Button(
                    onClick = { onIntent(FacultyAssessmentsIntent.SetOpenNow(true)); onIntent(FacultyAssessmentsIntent.Create) }, enabled = ready && questionnaireDone, modifier = Modifier.testTag("assess:create"),
                ) { Text("Create and open") }
            }
        },
        dismissButton = { TextButton(onClick = { onIntent(FacultyAssessmentsIntent.CancelNew) }) { Text("Cancel") } },
    )
}

/** The link students open, with how they get in. */
@Composable
private fun FacultyAssessmentsLinkDialog(view: FacultyAssessmentsLinkView, onClose: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onClose,
        shape = RoundedCornerShape(28.dp),
        title = { Column { Text("Open for students", fontWeight = FontWeight.Bold); Text(view.title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(view.url, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("assess:linkText"))
                Text(FACULTY_ASSESSMENTS_LINK_INSTRUCTION, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(onClick = { clipboard.setText(AnnotatedString(view.url)) }, modifier = Modifier.testTag("assess:linkCopy")) { Text("Copy") } },
        dismissButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("assess:linkClose")) { Text("Done") } },
    )
}

/** What the batch did, class by class: the link of each opened one with Copy and Open room, a reason where one failed, and Copy all for the links together. */
@Composable
private fun FacultyAssessmentsResultsDialog(rows: List<FacultyAssessmentsBatchRow>, onIntent: (FacultyAssessmentsIntent) -> Unit, onOpenRoom: (String, String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = { onIntent(FacultyAssessmentsIntent.CancelNew) },
        shape = RoundedCornerShape(28.dp),
        title = { Text("Assessments created", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                for (row in rows) Column(Modifier.fillMaxWidth().testTag("assess:result:${row.classId}"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FacultyAssessmentsClassPills(row.classNames.ifEmpty { listOf(row.className) })
                    Text(
                        facultyAssessmentsBatchRowLine(row), style = MaterialTheme.typography.bodySmall,
                        color = if (row.opened) MaterialTheme.status.good else if (row.problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    row.link?.let { link ->
                        Text(link, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(link)) }, modifier = Modifier.testTag("assess:result:${row.classId}:copy")) { Text("Copy") }
                            row.assessmentId?.let { assessmentId ->
                                OutlinedButton(onClick = { onOpenRoom(assessmentId, row.title) }, modifier = Modifier.testTag("assess:result:${row.classId}:room")) { Text("Open room") }
                            }
                        }
                    }
                }
                Text(FACULTY_ASSESSMENTS_LINK_INSTRUCTION, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button(
                onClick = { clipboard.setText(AnnotatedString(facultyAssessmentsCopyAllText(rows))) }, enabled = rows.any { it.link != null }, modifier = Modifier.testTag("assess:copyAll"),
            ) { Text("Copy all") }
        },
        dismissButton = { TextButton(onClick = { onIntent(FacultyAssessmentsIntent.CancelNew) }, modifier = Modifier.testTag("assess:resultsDone")) { Text("Done") } },
    )
}
