package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.jaysonguillen.opticbubbles.ui.theme.status
import kotlinx.coroutines.launch

/** Makes the questionnaire store for one answer key and collects it; the screen itself is stateless. [fetchPicture] reads stored pictures (without it they are not shown). */
@Composable
fun FacultyQuestionnaireHost(api: SchoolApi, keyId: String, keyName: String, onBack: () -> Unit, fetchPicture: FacultyQuestionnairePictureFetcher? = null) {
    val store = rememberScreenStore("facultyQuestionnaire-$keyId") { scope ->
        val repository = FacultyQuestionnaireServerRepository(api, keyId, fetchPicture)
        FacultyQuestionnaireStore(
            FacultyQuestionnaireLoad(repository), FacultyQuestionnaireSaveItem(repository), FacultyQuestionnaireAttachPicture(repository),
            FacultyQuestionnaireRemovePicture(repository), FacultyQuestionnaireFetchPicture(repository), scope,
        )
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(FacultyQuestionnaireIntent.Start) }
    FacultyQuestionnaireScreen(state, store::onIntent, onBack, keyName)
}

/** The questions and choices of one answer key: a progress card, a card for each item, and an editor that opens on the item tapped. */
@Composable
fun FacultyQuestionnaireScreen(state: FacultyQuestionnaireState, onIntent: (FacultyQuestionnaireIntent) -> Unit, onBack: () -> Unit, keyName: String = "") {
    val questionnaire = state.questionnaire
    ScreenColumn("Questionnaire", questionnaire?.key?.name?.ifBlank { null } ?: keyName.ifBlank { "Answer key" }, onBack) {
        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("q:problem")) }
        state.notice?.let { Text(it, color = MaterialTheme.status.good, modifier = Modifier.testTag("q:notice")) }
        if (questionnaire == null && state.problem == null) Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (questionnaire != null) {
            QuestionnaireHeaderCard(questionnaire)
            if (questionnaire.items.isEmpty()) Text("This key has no items yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (item in questionnaire.items) QuestionnaireItemCard(item, questionnaire.key.choices, state, onIntent)
        }
    }
    val draft = state.draft
    if (questionnaire != null && draft != null) QuestionnaireEditor(draft, questionnaire, state, onIntent)
}

@Composable
private fun QuestionnaireHeaderCard(questionnaire: FacultyQuestionnaire) {
    val written = facultyQuestionnaireWrittenCount(questionnaire)
    val total = questionnaire.key.questions
    val ready = facultyQuestionnaireReady(questionnaire)
    AppCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(written, total, if (ready) MaterialTheme.status.good else MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(questionnaire.key.name.ifBlank { "Answer key" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(facultyQuestionnaireProgressLine(questionnaire), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("q:progress"))
                if (ready) QuestionnaireChip("Ready for an online assessment", MaterialTheme.status.goodContainer, MaterialTheme.status.onGoodContainer, "q:ready")
                else QuestionnaireChip("Not complete yet", MaterialTheme.status.warnContainer, MaterialTheme.status.onWarnContainer, "q:ready")
            }
        }
    }
}

/** A ring that fills as items get written, with the count in the middle. */
@Composable
private fun ProgressRing(written: Int, total: Int, color: Color) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(84.dp)) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, -90f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            if (total > 0 && written > 0) drawArc(color, -90f, 360f * written.coerceAtMost(total) / total, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Text("$written/$total", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun QuestionnaireChip(text: String, container: Color, content: Color, tag: String) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(container).padding(horizontal = 10.dp, vertical = 4.dp).testTag(tag)) { Text(text, style = MaterialTheme.typography.labelMedium, color = content) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuestionnaireItemCard(item: FacultyQuestionnaireItem, choiceCount: Int, state: FacultyQuestionnaireState, onIntent: (FacultyQuestionnaireIntent) -> Unit) {
    val written = facultyQuestionnaireItemWritten(item, choiceCount)
    AppCard(Modifier.fillMaxWidth().testTag("q:item:${item.itemNo}"), onClick = { onIntent(FacultyQuestionnaireIntent.OpenItem(item.itemNo)) }) {
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            NumberBadge(item.itemNo, written)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    item.body.ifBlank { "Not written yet" }, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (item.body.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (index in 0 until choiceCount) {
                        val filled = item.choices.getOrNull(index)?.let(::facultyQuestionnaireChoiceWritten) == true
                        ChoiceChip(facultyQuestionnaireLetter(index), filled)
                    }
                }
            }
            item.image?.let { QuestionnaireThumb(it, state, onIntent, 48) }
        }
    }
}

/** The item's number in a circle, with a tick once the item is written. */
@Composable
private fun NumberBadge(itemNo: Int, written: Boolean) {
    val container = if (written) MaterialTheme.status.goodContainer else MaterialTheme.colorScheme.surfaceVariant
    val content = if (written) MaterialTheme.status.onGoodContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(container), contentAlignment = Alignment.Center) { Text("$itemNo", fontWeight = FontWeight.Bold, color = content) }
        Text(if (written) "✓" else "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.status.good)
    }
}

/** A choice's letter: filled when it has text or a picture, an outline when it is still empty. */
@Composable
private fun ChoiceChip(letter: String, filled: Boolean) {
    val shape = RoundedCornerShape(50)
    val size = Modifier.size(width = 32.dp, height = 24.dp).clip(shape)
    Box(
        if (filled) size.background(MaterialTheme.colorScheme.primary) else size.border(1.dp, MaterialTheme.colorScheme.outline, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.outline)
    }
}

/** A stored picture as a small square. The bytes come from the state (each picture is read once); until then a grey square stands in. */
@Composable
private fun QuestionnaireThumb(picture: FacultyQuestionnairePictureRef, state: FacultyQuestionnaireState, onIntent: (FacultyQuestionnaireIntent) -> Unit, sizeDp: Int) {
    val bytes = state.pictures[picture.id]
    val bitmap = remember(bytes) { bytes?.let { decodeImage(it) } }
    LaunchedEffect(picture.id) { onIntent(FacultyQuestionnaireIntent.LoadPicture(picture.id)) }
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.size(sizeDp.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap, picture.alt.ifBlank { "Picture" }, Modifier.size(sizeDp.dp), contentScale = ContentScale.Crop)
        else Text("Picture", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---- The editor ---------------------------------------------------------------------------------------------------------

@Composable
private fun QuestionnaireEditor(draft: FacultyQuestionnaireDraft, questionnaire: FacultyQuestionnaire, state: FacultyQuestionnaireState, onIntent: (FacultyQuestionnaireIntent) -> Unit) {
    val problem = facultyQuestionnaireProblem(draft)
    val total = questionnaire.key.questions
    Dialog(onDismissRequest = { onIntent(FacultyQuestionnaireIntent.Close) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.96f).widthIn(max = 720.dp).fillMaxHeight(0.94f), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Item ${draft.itemNo} of $total", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onIntent(FacultyQuestionnaireIntent.Close) }, modifier = Modifier.testTag("q:close")) { Text("Close") }
                }
                JumpRow(draft.itemNo, questionnaire, onIntent)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        draft.body, { onIntent(FacultyQuestionnaireIntent.ChangeDraft(draft.copy(body = it))) }, label = { Text("Question") }, minLines = 3, maxLines = 8,
                        modifier = Modifier.fillMaxWidth().testTag("q:body"),
                    )
                    PictureBlock(
                        FacultyQuestionnaireTarget.Question, draft.image, draft.imageAlt, FacultyQuestionnaireTarget.Question in state.busyPictures, state, onIntent,
                        onAlt = { onIntent(FacultyQuestionnaireIntent.ChangeDraft(draft.copy(imageAlt = it))) },
                        addTag = "q:picture:add", removeTag = "q:picture:remove",
                    )
                    draft.choices.forEachIndexed { index, choice ->
                        val target = FacultyQuestionnaireTarget.Choice(choice.position)
                        val letter = facultyQuestionnaireLetter(index)
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                                    Text(letter, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                                }
                                OutlinedTextField(
                                    choice.body, { text -> onIntent(FacultyQuestionnaireIntent.ChangeDraft(draft.copy(choices = draft.choices.mapIndexed { choiceIndex, existing -> if (choiceIndex == index) existing.copy(body = text) else existing }))) },
                                    label = { Text("Choice $letter") }, maxLines = 4, modifier = Modifier.weight(1f).testTag("q:choice:${choice.position}"),
                                )
                            }
                            PictureBlock(
                                target, choice.image, choice.imageAlt, target in state.busyPictures, state, onIntent,
                                onAlt = { alt -> onIntent(FacultyQuestionnaireIntent.ChangeDraft(draft.copy(choices = draft.choices.mapIndexed { choiceIndex, existing -> if (choiceIndex == index) existing.copy(imageAlt = alt) else existing }))) },
                                addTag = "q:picture:add:${choice.position}", removeTag = "q:picture:remove:${choice.position}",
                            )
                        }
                    }
                }
                (state.draftProblem ?: problem)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("q:problem:editor")) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { onIntent(FacultyQuestionnaireIntent.Move(-1)) }, enabled = draft.itemNo > 1 && !state.saving, modifier = Modifier.testTag("q:previous")) { Text("Previous item") }
                    OutlinedButton(onClick = { onIntent(FacultyQuestionnaireIntent.Move(1)) }, enabled = draft.itemNo < total && !state.saving, modifier = Modifier.testTag("q:next")) { Text("Next item") }
                    Box(Modifier.weight(1f))
                    Button(onClick = { onIntent(FacultyQuestionnaireIntent.Save) }, enabled = problem == null && !state.saving, modifier = Modifier.testTag("q:save")) { Text("Save") }
                }
            }
        }
    }
}

/** A row of item numbers to jump to; the one being edited is filled and the written ones are tinted green. */
@Composable
private fun JumpRow(current: Int, questionnaire: FacultyQuestionnaire, onIntent: (FacultyQuestionnaireIntent) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (itemNo in 1..questionnaire.key.questions) {
            val written = questionnaire.items.firstOrNull { it.itemNo == itemNo }?.let { facultyQuestionnaireItemWritten(it, questionnaire.key.choices) } == true
            val container = when {
                itemNo == current -> MaterialTheme.colorScheme.primary
                written -> MaterialTheme.status.goodContainer
                else -> MaterialTheme.colorScheme.surfaceVariant
            }
            val content = when {
                itemNo == current -> MaterialTheme.colorScheme.onPrimary
                written -> MaterialTheme.status.onGoodContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Box(
                Modifier.size(width = 36.dp, height = 30.dp).clip(RoundedCornerShape(10.dp)).background(container).clickable { onIntent(FacultyQuestionnaireIntent.JumpTo(itemNo)) }.testTag("q:jump:$itemNo"),
                contentAlignment = Alignment.Center,
            ) { Text("$itemNo", style = MaterialTheme.typography.labelMedium, color = content) }
        }
    }
}

/** The picture of the question or of one choice: its thumbnail with Replace and Remove, or Add picture. Each is sent at once, and shows a spinner while it goes. */
@Composable
private fun PictureBlock(
    target: FacultyQuestionnaireTarget,
    picture: FacultyQuestionnairePictureRef?,
    alt: String,
    busy: Boolean,
    state: FacultyQuestionnaireState,
    onIntent: (FacultyQuestionnaireIntent) -> Unit,
    onAlt: (String) -> Unit,
    addTag: String,
    removeTag: String,
) {
    val picker = LocalFacultyQuestionnairePicturePicker.current
    val scope = rememberCoroutineScope()
    val pick: () -> Unit = { picker?.let { chosen -> scope.launch { chosen.pick()?.let { onIntent(FacultyQuestionnaireIntent.AddPicture(target, it)) } } } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (picture != null) QuestionnaireThumb(picture, state, onIntent, 64)
            when {
                busy -> CircularProgressIndicator(Modifier.size(24.dp).testTag("q:picture:busy"), strokeWidth = 3.dp)
                picture != null -> {
                    if (picker != null) OutlinedButton(onClick = pick, modifier = Modifier.testTag("$addTag:replace")) { Text("Replace") }
                    TextButton(onClick = { onIntent(FacultyQuestionnaireIntent.RemovePicture(target)) }, modifier = Modifier.testTag(removeTag)) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                }
                picker != null -> OutlinedButton(onClick = pick, modifier = Modifier.testTag(addTag)) { Text("Add picture") }
            }
        }
        if (picture != null) OutlinedTextField(alt, onAlt, label = { Text("Alt text for the picture") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    }
}
