package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import dev.jaysonguillen.opticbubbles.ui.theme.BoardGradient
import dev.jaysonguillen.opticbubbles.ui.theme.BrandGradient
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.Subject
import dev.jaysonguillen.opticbubbles.data.SubjectSummary

/** Makes the subjects store (kept while another screen is on top) and collects it; the screen itself is stateless. */
@Composable
fun SubjectsHost(
    repo: Repository,
    onOpen: (Subject) -> Unit,
    onGenerator: () -> Unit,
    onData: () -> Unit,
    onAccount: () -> Unit = {},
    /** Set for the roles that run the school (admin, superadmin); null hides the button. */
    onSchool: (() -> Unit)? = null,
    onSheetSettings: () -> Unit,
    onBoardExams: () -> Unit,
    /** True when it has been a long time since the last backup. */
    backupOverdue: Boolean,
    message: String? = null,
    onMessageShown: () -> Unit = {},
) {
    val store = rememberScreenStore("subjects") { scope ->
        val repository = SubjectsLocalRepository(repo)
        SubjectsStore(ObserveSubjectsOverview(repository), AddSubject(repository), RenameSubject(repository), DeleteSubject(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(SubjectsIntent.Start) }
    SubjectsScreen(state, store::onIntent, onOpen, onGenerator, onData, onAccount, onSchool, onSheetSettings, onBoardExams, backupOverdue, message, onMessageShown)
}

@Composable
fun SubjectsScreen(
    state: SubjectsState,
    onIntent: (SubjectsIntent) -> Unit,
    onOpen: (Subject) -> Unit,
    onGenerator: () -> Unit,
    onData: () -> Unit,
    onAccount: () -> Unit = {},
    /** Set for the roles that run the school (admin, superadmin); null hides the button. */
    onSchool: (() -> Unit)? = null,
    onSheetSettings: () -> Unit,
    onBoardExams: () -> Unit,
    /** True when it has been a long time since the last backup. */
    backupOverdue: Boolean,
    message: String? = null,
    onMessageShown: () -> Unit = {},
) {
    // Board exams live in their own area; this list is the teacher's classes.
    val subjects = state.subjects
    val boardCount = state.overview?.boardExamCount ?: 0
    val snackbar = remember { SnackbarHostState() }
    val noticeScope = rememberCoroutineScope()
    LaunchedEffect(message) { if (message != null) { snackbar.showSnackbar(message); onMessageShown() } }
    // The line is taken out of the state first, so it is shown once even if the screen goes away and comes back.
    LaunchedEffect(state.notice) { state.notice?.let { notice -> onIntent(SubjectsIntent.NoticeShown); noticeScope.launch { snackbar.showSnackbar(notice) } } }

    val structure = allowed(Capabilities.EDIT_STRUCTURE)
    val listState = rememberLazyListState()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            // With no subjects yet, the empty state has its own "Add your first subject" button, so the corner one would be a second copy.
            if (!subjects.isNullOrEmpty() && structure) PrimaryFab("New subject", Icons.Rounded.Add, true) { onIntent(SubjectsIntent.AskAdd) }
        },
    ) { padding ->
        val list = subjects
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = 0.dp, end = 0.dp, top = 0.dp, bottom = padding.calculateBottomPadding() + 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                val totalStudents = state.overview?.studentCount ?: 0
                val totalScans = list?.sumOf { it.scans } ?: 0
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 0.dp)
                        .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                        .background(BrandGradient)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(start = 24.dp, end = 8.dp, top = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("OpticBubbles", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f))
                        if (onSchool != null) IconButton(onClick = onSchool) { Icon(Icons.Rounded.Groups, contentDescription = "School tools", tint = Color.White) }
                        IconButton(onClick = onAccount) { Icon(Icons.Rounded.AccountCircle, contentDescription = "School account", tint = Color.White) }
                        IconButton(onClick = onSheetSettings) { Icon(Icons.Rounded.Tune, contentDescription = "Sheet settings", tint = Color.White) }
                        IconButton(onClick = onData) { Icon(Icons.Rounded.CloudUpload, contentDescription = "Backup and restore", tint = Color.White) }
                    }
                    Text("My subjects", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold, color = Color.White)
                    Row(Modifier.padding(end = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HeroStat("${list?.size ?: 0}", "Subjects", Modifier.weight(1f))
                        HeroStat("$totalStudents", "Students", Modifier.weight(1f))
                        HeroStat("$totalScans", "Scans", Modifier.weight(1f))
                    }
                }
            }
            if (subjectsBackupReminderShown(backupOverdue, state.reminderDismissed, list)) item {
                AppCard(Modifier.padding(horizontal = 16.dp), container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f), border = null) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Back up your records", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        Text(
                            "Your scores live only on this phone. A backup file keeps them safe if it's lost or reset.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onData) { Text("Back up") }
                            TextButton(onClick = { onIntent(SubjectsIntent.DismissReminder) }) { Text("Later") }
                        }
                    }
                }
            }
            item {
                AppCard(Modifier.padding(horizontal = 16.dp), onClick = onGenerator, container = MaterialTheme.colorScheme.primaryContainer, border = null) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Icon(Icons.Rounded.Description, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Column(Modifier.weight(1f)) {
                            Text("Blank answer sheet", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("Pick the items and choices, then print.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
            item {
                AppCard(Modifier.padding(horizontal = 16.dp), onClick = onBoardExams, container = androidx.compose.ui.graphics.Color.Transparent, border = null) {
                    Row(
                        Modifier.fillMaxWidth().background(BoardGradient).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(Icons.Rounded.WorkspacePremium, null, Modifier.size(34.dp), tint = Color.White)
                        Column(Modifier.weight(1f)) {
                            Text("Board exams", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text(
                                if (boardCount == 0) "Mock boards and aptitude tests with several parts." else "$boardCount board exam${if (boardCount == 1) "" else "s"} set up.",
                                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f),
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = Color.White)
                    }
                }
            }
            when {
                list == null -> Unit
                list.isEmpty() -> item {
                    EmptyState(
                        Icons.Rounded.School,
                        if (structure) "Start with a subject" else "No subjects yet",
                        if (structure) "Add a subject like Math or Science. Inside it you add your classes (7-A, 7-B…); each class keeps its own students and scores, and shares the subject's answer keys."
                        else "Your school hasn't given you any subjects yet. Ask your admin to assign you to a class; it appears here within a minute.",
                        modifier = Modifier.padding(horizontal = 16.dp),
                        action = if (structure) ({ Button(onClick = { onIntent(SubjectsIntent.AskAdd) }) { Text("Add your first subject") } }) else null,
                    )
                }
                else -> {
                    item { SectionTitle("${list.size} subject${if (list.size == 1) "" else "s"}", Modifier.padding(horizontal = 16.dp)) }
                    itemsIndexed(list, key = { _, summary -> summary.id }) { _, subject ->
                        SubjectCard(
                            subject,
                            onOpen = { onOpen(Subject(subject.id, subject.name, subject.section)) },
                            onRename = { onIntent(SubjectsIntent.AskRename(subject)) },
                            onDelete = { onIntent(SubjectsIntent.AskDelete(subject)) },
                            modifier = Modifier.padding(horizontal = 16.dp).animateItem(fadeInSpec = null, fadeOutSpec = null),
                        )
                    }
                }
            }
        }
    }

    when (val dialog = state.dialog) {
        null -> Unit
        SubjectsDialog.Adding -> SubjectDialog("New subject", onConfirm = { name -> onIntent(SubjectsIntent.Add(name)) }, onDismiss = { onIntent(SubjectsIntent.Dismiss) })
        is SubjectsDialog.Renaming ->
            SubjectDialog("Rename subject", dialog.subject.name, onConfirm = { name -> onIntent(SubjectsIntent.Rename(dialog.subject, name)) }, onDismiss = { onIntent(SubjectsIntent.Dismiss) })
        is SubjectsDialog.Deleting -> {
            val subject = dialog.subject
            ConfirmDialog(
                "This also deletes its ${subject.classes} class${if (subject.classes == 1) "" else "es"}, ${subject.students} student${if (subject.students == 1) "" else "s"}, ${subject.keys} answer key${if (subject.keys == 1) "" else "s"} and ${subject.scans} saved score${if (subject.scans == 1) "" else "s"}. This can't be undone.",
                title = "Delete \"${subject.name}\"?",
                onConfirm = { onIntent(SubjectsIntent.Delete(subject)) },
                onDismiss = { onIntent(SubjectsIntent.Dismiss) },
            )
        }
    }
}

@Composable
private fun SubjectCard(subject: SubjectSummary, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit, modifier: Modifier) {
    AppCard(modifier.fillMaxWidth(), onClick = onOpen) {
        Row(Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Avatar(subject.name, size = 52.dp, square = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(subject.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Text(
                    "${subject.classes} class${if (subject.classes == 1) "" else "es"} · ${subject.students} student${if (subject.students == 1) "" else "s"} · ${subject.keys} key${if (subject.keys == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RowMenu(onRename = onRename, onDelete = onDelete, editable = allowed(Capabilities.EDIT_STRUCTURE))
        }
    }
}


/** A translucent number-over-label tile on the gradient header. */
@Composable
private fun HeroStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.18f)).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = Color.White)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
    }
}
