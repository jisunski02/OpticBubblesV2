package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ClassSummary
import dev.jaysonguillen.opticbubbles.data.MarkSource
import dev.jaysonguillen.opticbubbles.data.Repository
import kotlinx.coroutines.launch

private class SubjectTab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val SUBJECT_TABS = listOf(
    SubjectTab("Classes", Icons.Rounded.Groups),
    SubjectTab("Answer keys", Icons.Rounded.Checklist),
)

/**
 * A subject: its classes (7-A, 7-B...) and the answer keys they share. Students and scores live inside a class; a key is made
 * once here and used by every class of the subject.
 */
/** Makes the subject's store (kept while another screen is on top) and collects it; the screen itself is stateless. */
@Composable
fun SubjectHost(
    repo: Repository,
    subjectId: Long,
    subjectName: String,
    tab: Int,
    onTab: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenClass: (ClassSummary) -> Unit,
    onEditKey: (keyId: Long?) -> Unit,
    onPreviewSheet: (AnswerKey) -> Unit,
    message: String? = null,
    onMessageShown: () -> Unit = {},
) {
    val store = rememberScreenStore("subject-$subjectId") { scope ->
        val repository = SubjectDetailLocalRepository(repo)
        SubjectDetailStore(
            subjectId, ObserveSubjectDetail(repository), SetSubjectPassingMark(repository), AddSubjectClass(repository),
            RenameSubjectClass(repository), DeleteSubjectClass(repository), DeleteSubjectKey(repository), scope,
        )
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(SubjectDetailIntent.Start) }
    SubjectScreen(state, store::onIntent, subjectName, tab, onTab, onBack, onOpenClass, onEditKey, onPreviewSheet, message, onMessageShown)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectScreen(
    state: SubjectDetailState,
    onIntent: (SubjectDetailIntent) -> Unit,
    subjectName: String,
    tab: Int,
    onTab: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenClass: (ClassSummary) -> Unit,
    onEditKey: (keyId: Long?) -> Unit,
    onPreviewSheet: (AnswerKey) -> Unit,
    message: String? = null,
    onMessageShown: () -> Unit = {},
) {
    val classes = state.classes
    val keys = state.keys
    // The passing mark this subject's exams use unless their own answer key sets one; null falls back to the app-wide mark.
    val subjectMark = state.content.subjectPassingMark
    val appMark = LocalPassingMark.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listStates = List(2) { rememberLazyListState() }
    LaunchedEffect(message) { if (message != null) { snackbar.showSnackbar(message); onMessageShown() } }
    // The line is taken out of the state first, so it is shown once even if the screen goes away and comes back.
    LaunchedEffect(state.notice) { state.notice?.let { notice -> onIntent(SubjectDetailIntent.NoticeShown); scope.launch { snackbar.showSnackbar(notice) } } }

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
                subjectName,
                subtitle = "${classes.size} class${if (classes.size == 1) "" else "es"} · ${keys.size} key${if (keys.size == 1) "" else "s"}",
                onBack = onBack,
                below = { PillTabs(SUBJECT_TABS.map { it.label }, SUBJECT_TABS.map { it.icon }, tab, onTab) },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            when (tab) {
                0 -> if (allowed(Capabilities.EDIT_STRUCTURE)) PrimaryFab("Add class", Icons.Rounded.Add) { onIntent(SubjectDetailIntent.AskAddClass) }
                else -> if (allowed(Capabilities.MANAGE_KEYS)) PrimaryFab("New answer key", Icons.Rounded.Add) { onEditKey(null) }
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
                label = "subjectTab",
            ) { t ->
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listStates[t],
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = padding.calculateBottomPadding() + 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (t == 0) {
                        if (classes.isEmpty()) item {
                            EmptyState(
                                Icons.Rounded.Groups, "No classes yet",
                                if (allowed(Capabilities.EDIT_STRUCTURE)) "Add a class like 7-A or Section 2. Each class keeps its own students and scores, and shares this subject's answer keys."
                                else "Your admin adds classes to this subject and assigns you to them; they appear here within a minute.",
                            )
                        }
                        itemsIndexed(classes, key = { _, c -> c.id }) { _, c ->
                            ClassRow(
                                c, onOpen = { onOpenClass(c) }, onRename = { onIntent(SubjectDetailIntent.AskRenameClass(c)) }, onDelete = { onIntent(SubjectDetailIntent.AskDeleteClass(c)) },
                                modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                            )
                        }
                    } else {
                        item { PassingMarkCard(subjectMark, appMark) { onIntent(SubjectDetailIntent.AskSetMark) } }
                        if (keys.isEmpty()) item {
                            EmptyState(
                                Icons.Rounded.Checklist, "No answer keys yet",
                                "Make one key for each quiz or exam. Set the correct answers once, then use it to check every student in every class of this subject.",
                            )
                        }
                        itemsIndexed(keys, key = { _, k -> k.id }) { _, k ->
                            KeyRow(
                                k,
                                onEdit = { onEditKey(k.id) },
                                onPreview = { onPreviewSheet(k) },
                                onDelete = {
                                    deferDelete("key ${k.id}", "\"${k.name}\" and its scores deleted", { onIntent(SubjectDetailIntent.HideKey(k.id)) }, { onIntent(SubjectDetailIntent.RestoreKey(k.id)) }) { onIntent(SubjectDetailIntent.DeleteKey(k.id)) }
                                },
                                modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                            )
                        }
                    }
                }
            }
        }
    }

    when (val dialog = state.dialog) {
        null -> Unit
        SubjectDetailDialog.SettingMark -> PassingMarkDialog(
            title = "Default for $subjectName exams",
            current = subjectMark,
            inherited = appMark,
            inheritedNote = "the app default",
            onSave = { mark -> onIntent(SubjectDetailIntent.SaveMark(mark)) },
            onDismiss = { onIntent(SubjectDetailIntent.Dismiss) },
        )
        SubjectDetailDialog.AddingClass -> NameDialog("New class", label = "Class name", onConfirm = { name -> onIntent(SubjectDetailIntent.AddClass(name)) }, onDismiss = { onIntent(SubjectDetailIntent.Dismiss) })
        is SubjectDetailDialog.RenamingClass -> NameDialog(
            "Rename class", dialog.schoolClass.name, label = "Class name",
            onConfirm = { name -> onIntent(SubjectDetailIntent.RenameClass(dialog.schoolClass, name)) }, onDismiss = { onIntent(SubjectDetailIntent.Dismiss) },
        )
        is SubjectDetailDialog.DeletingClass -> {
            val schoolClass = dialog.schoolClass
            ConfirmDialog(
                "This also deletes its ${schoolClass.students} student${if (schoolClass.students == 1) "" else "s"} and ${schoolClass.scans} saved score${if (schoolClass.scans == 1) "" else "s"}. This can't be undone.",
                title = "Delete \"${schoolClass.name}\"?",
                onConfirm = { onIntent(SubjectDetailIntent.DeleteClass(schoolClass)) },
                onDismiss = { onIntent(SubjectDetailIntent.Dismiss) },
            )
        }
    }
}

/** The subject's default passing mark, and where it comes from, with a way to change it. */
@Composable
private fun PassingMarkCard(subjectMark: Int?, appMark: Int, onChange: () -> Unit) {
    AppCard {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Default passing mark: ${subjectMark ?: appMark}%", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (subjectMark != null) "Set on this subject. An answer key can set its own instead."
                    else "The app default. Set one for this subject, or on a single answer key.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onChange) { Text("Change") }
        }
    }
}

@Composable
private fun ClassRow(c: ClassSummary, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit, modifier: Modifier) {
    AppCard(modifier.fillMaxWidth(), onClick = onOpen) {
        Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(c.name, size = 48.dp, square = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(c.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${c.students} student${if (c.students == 1) "" else "s"} · ${c.scans} scan${if (c.scans == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RowMenu(onRename = onRename, onDelete = onDelete, editable = allowed(Capabilities.EDIT_STRUCTURE))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyRow(key: AnswerKey, onEdit: () -> Unit, onPreview: () -> Unit, onDelete: () -> Unit, modifier: Modifier) {
    AppCard(modifier.fillMaxWidth(), onClick = onEdit) {
        Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Checklist, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(key.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoPill(key.spec.summary)
                    InfoPill("Pass ${key.effectivePassingMark}%" + if (key.passingMarkSource == MarkSource.KEY) " · custom" else "")
                    if (key.isComplete) GoodPill("Ready", Icons.Rounded.CheckCircle) else WarnPill("Incomplete", Icons.Rounded.Warning)
                }
            }
            RowMenu(onPreview = onPreview, onDelete = onDelete, editable = allowed(Capabilities.EDIT_STRUCTURE))
        }
    }
}
