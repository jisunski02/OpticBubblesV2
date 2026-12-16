package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.text.KeyboardOptions
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student

/** Makes the naming store for one class and collects it; the screen itself is stateless. [keyFilter] limits it to one exam. */
@Composable
fun SheetAssignHost(repo: Repository, classId: Long, keyFilter: Long?, onDone: () -> Unit) {
    val fromFiles = LocalScanFromFiles.current
    val store = rememberScreenStore("sheetAssign-$classId-$keyFilter") { scope ->
        val repository = SheetAssignDataRepository(repo)
        SheetAssignStore(
            classId, keyFilter, ObserveSheetAssignStudents(repository), ObserveSheetAssignResults(repository), LoadSheetAssignKeyName(repository),
            LoadSheetNameImage(repository), AssignSheetToStudent(repository), AssignSheetToNewStudent(repository), DeleteScannedSheet(repository), scope, fromFiles,
        )
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(SheetAssignIntent.Start) }
    SheetAssignScreen(state, store::onIntent, onDone)
}

/**
 * Sheets that were scanned without a student ("unassigned"), each with a photo of the name written on it.
 * The teacher says whose each one is.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SheetAssignScreen(state: SheetAssignState, onIntent: (SheetAssignIntent) -> Unit, onDone: () -> Unit) {
    val students = state.students
    val results = state.results
    val keyFilter = state.keyFilter
    val unassigned = state.unassigned
    var showAllMissing by remember { mutableStateOf(false) }

    val panelKeyId = state.panelKeyId
    val panelKeyName = state.panelKeyName
    val missing = state.missing

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OpticTopBar(
                "Who is this?",
                subtitle = if (unassigned.isEmpty()) "All sheets are named" else "${unassigned.size} sheet${if (unassigned.size == 1) "" else "s"} left",
                onBack = onDone,
            )
        },
        bottomBar = {
            if (unassigned.isEmpty()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                    Button(onClick = onDone, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp)) { Text("Done") }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.problem?.let { problem -> item { Text(problem, color = MaterialTheme.colorScheme.error) } }
            if (panelKeyId != null && students.isNotEmpty()) item {
                AppCard(container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f), border = null) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.Groups, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                            Text(
                                if (missing.isEmpty()) "Everyone has a score for ${panelKeyName.orEmpty()}"
                                else "${missing.size} student${if (missing.size == 1) "" else "s"} with no score yet for ${panelKeyName.orEmpty()}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                        if (missing.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (missingStudent in if (showAllMissing) missing else missing.take(8)) InfoPill(missingStudent.name)
                                if (!showAllMissing && missing.size > 8) {
                                    PlusMore(onClick = { showAllMissing = true }, text = "+${missing.size - 8} more")
                                }
                            }
                            if (unassigned.isNotEmpty()) {
                                Text(
                                    "A sheet with no readable name usually belongs to one of these.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                                )
                            } else {
                                Text("They may have been absent.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f))
                            }
                        }
                    }
                }
            }
            if (unassigned.isEmpty()) item {
                EmptyState(Icons.Rounded.CheckCircle, "All sheets are named", "Every scanned sheet now belongs to a student.")
            }
            itemsIndexed(unassigned, key = { _, sheet -> sheet.id }) { _, sheet ->
                SheetCard(
                    sheet,
                    nameImage = state.nameImages[sheet.id],
                    showKey = keyFilter == null && panelKeyId == null,
                    suggestion = suggestedOwner(sheet, unassigned, studentsWithoutScore(students, results, sheet.keyId)),
                    onLoadNameImage = { onIntent(SheetAssignIntent.LoadNameImage(sheet.id)) },
                    onAssign = { onIntent(SheetAssignIntent.Assign(sheet.id, it)) },
                    onChoose = { onIntent(SheetAssignIntent.Choose(sheet)) },
                    onDelete = { onIntent(SheetAssignIntent.Delete(sheet.id)) },
                    modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                )
            }
        }
    }

    state.choosing?.let { sheet ->
        StudentPickerDialog(
            students = students,
            existing = latestScores(results, sheet.keyId),
            onPick = { onIntent(SheetAssignIntent.PickStudent(it)) },
            onAddNew = { name -> onIntent(SheetAssignIntent.AddNewStudent(name)) },
            onDismiss = { onIntent(SheetAssignIntent.CloseChooser) },
        )
    }
}

@Composable
private fun PlusMore(onClick: () -> Unit, text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.clip(MaterialTheme.shapes.large).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun SheetCard(
    sheet: ScanResult,
    nameImage: ByteArray?,
    showKey: Boolean,
    suggestion: Student?,
    onLoadNameImage: () -> Unit,
    onAssign: (Student) -> Unit,
    onChoose: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier,
) {
    LaunchedEffect(sheet.id) { if (sheet.hasNameImage) onLoadNameImage() }
    val photo = remember(nameImage) { nameImage?.let(::decodeImage) }
    AppCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ScoreRing(sheet.score, sheet.total, size = 52.dp, stroke = 6.dp, big = false, passingMark = sheet.passingMark)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${sheet.score} of ${sheet.total}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOfNotNull(sheet.scanNo?.let { "Sheet #$it" }, if (showKey) sheet.keyName else null).joinToString(" · ").ifEmpty { "Scanned sheet" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RowMenu(onDelete = onDelete)
            }
            val shown = photo
            Box(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) {
                if (shown != null) {
                    Image(shown, "The name written on the sheet", contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
                } else {
                    Text(
                        if (sheet.hasNameImage) "…" else "No name photo for this sheet",
                        Modifier.padding(24.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF6B6F85),
                    )
                }
            }
            Button(onClick = onChoose, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Choose student") }
            // Only a hint, so it is never the main button.
            if (suggestion != null) {
                FilledTonalButton(onClick = { onAssign(suggestion) }, modifier = Modifier.fillMaxWidth()) {
                    Text("No name? Assign to ${suggestion.name} (the only one missing)", maxLines = 2)
                }
            }
        }
    }
}

/**
 * Search the class list, or type a name that isn't on it yet. A student who already has a score for this exam (one score per student per exam,
 * however it was made) is shown greyed out with "Taken · Online · Dec 9" and cannot be chosen; the list puts them after those with none.
 */
@Composable
fun StudentPickerDialog(
    students: List<Student>,
    existing: Map<Long, ScanResult>,
    onPick: (Student) -> Unit,
    onAddNew: (String) -> Unit,
    onDismiss: () -> Unit,
    /** Shown under the title, e.g. the photo of the name on the sheet being named. */
    header: (@Composable () -> Unit)? = null,
    dismissLabel: String = "Cancel",
    /** An extra way out, e.g. "Name later". */
    skipLabel: String? = null,
    onSkip: (() -> Unit)? = null,
    /** False when an accidental tap outside would throw work away. */
    dismissOnClickOutside: Boolean = true,
) {
    var query by remember { mutableStateOf("") }
    val trimmedQuery = query.trim()
    val shown = students.filter { trimmedQuery.isEmpty() || it.name.contains(trimmedQuery, ignoreCase = true) }.sortedBy { it.id in existing }
    val fromFiles = LocalScanFromFiles.current
    val exact = students.any { it.name.equals(trimmedQuery, ignoreCase = true) }
    // A signed-in person picks from the school's students; new ones are added by an admin.
    val mayAddNew = allowed(Capabilities.EDIT_STRUCTURE)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(dismissOnClickOutside = dismissOnClickOutside)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Who is this?", style = MaterialTheme.typography.titleLarge)
                header?.invoke()
                OutlinedTextField(
                    query, { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    label = { Text(if (mayAddNew) "Search, or type a new name" else "Search") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                if (existing.isNotEmpty()) Text(SCAN_TAKEN_PICKER_NOTE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    if (mayAddNew && trimmedQuery.isNotEmpty() && !exact) item {
                        Row(
                            Modifier.fillMaxWidth().clickable { onAddNew(trimmedQuery) }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(36.dp).padding(6.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Add “$trimmedQuery” as a new student", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (shown.isEmpty() && trimmedQuery.isEmpty()) item {
                        Text("No students yet. Type a name above to add the first one.", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(shown, key = { it.id }) { student ->
                        val had = existing[student.id]
                        val taken = scanStudentAlreadyHasScore(had)
                        Row(
                            Modifier.fillMaxWidth().alpha(if (taken) 0.5f else 1f).clickable(enabled = !taken) { onPick(student) }.padding(vertical = 8.dp).testTag("student:${student.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Avatar(student.name, size = 36.dp)
                            Column(Modifier.weight(1f)) {
                                Text(student.name, style = MaterialTheme.typography.titleSmall)
                                if (had != null) Text(scanTakenBadge(had, fromFiles), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (had != null) Text("${had.score}/${had.total}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onDismiss) { Text(dismissLabel) }
                    if (skipLabel != null && onSkip != null) TextButton(onClick = onSkip) { Text(skipLabel) }
                }
            }
        }
    }
}
