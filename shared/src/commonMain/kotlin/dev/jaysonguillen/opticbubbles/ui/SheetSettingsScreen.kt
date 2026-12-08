package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.DEFAULT_PASSING_MARK
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.sheet.SheetDrawing
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.flow.first

/** Where the teacher edits what the top of every printed sheet says; the preview above the fields shows it as it will print. */
@Composable
fun SheetSettingsScreen(repo: Repository, onBack: () -> Unit) {
    var loaded by remember { mutableStateOf(false) }
    var header by remember { mutableStateOf(SheetHeader()) }
    // The passing mark used by any exam whose answer key and subject don't set their own.
    var appMark by remember { mutableStateOf(DEFAULT_PASSING_MARK) }
    LaunchedEffect(Unit) { header = repo.sheetHeader().first(); appMark = repo.passingMark().first(); loaded = true }
    val changed = loaded && header.fitted() != SheetHeader().fitted()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("Settings", subtitle = "Answer sheets and grading", onBack = onBack) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { header = SheetHeader() }, enabled = changed) { Text("Reset") }
                    Button(
                        enabled = loaded,
                        onClick = { repo.setSheetHeader(header); repo.setPassingMark(appMark); onBack() },
                        modifier = Modifier.weight(1f).height(52.dp),
                    ) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save")
                    }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HeaderPreview(header)

            AppCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Text", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        header.title, { header = header.copy(title = it.take(SheetHeader.MAX_TITLE)) },
                        Modifier.fillMaxWidth(), label = { Text("Sheet title") }, singleLine = true,
                        supportingText = { Text("${header.title.length}/${SheetHeader.MAX_TITLE}") },
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    )
                    OutlinedTextField(
                        header.subtitle, { header = header.copy(subtitle = it.take(SheetHeader.MAX_SUBTITLE)) },
                        Modifier.fillMaxWidth(), label = { Text("Under the title (optional)") }, placeholder = { Text("School, teacher or class") }, singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    )
                    OutlinedTextField(
                        header.instructions, { header = header.copy(instructions = it.take(SheetHeader.MAX_INSTRUCTIONS)) },
                        Modifier.fillMaxWidth(), label = { Text("Instructions for students") }, minLines = 2, maxLines = 4,
                        supportingText = { Text("${header.instructions.length}/${SheetHeader.MAX_INSTRUCTIONS}") },
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                }
            }

            AppCard {
                Column(Modifier.padding(vertical = 8.dp)) {
                    Text("Boxes to write in", Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
                    FieldSwitch("Date", header.showDate) { header = header.copy(showDate = it) }
                    FieldSwitch("Subject", header.showSubject) { header = header.copy(showSubject = it) }
                    FieldSwitch("Score", header.showScore) { header = header.copy(showScore = it) }
                }
            }

            AppCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Default passing mark", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Used by every exam unless its answer key, or its subject, sets a different mark. Changing it also changes which saved scores count as passed.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (loaded) PassingMarkPicker(appMark, { appMark = it ?: appMark })
                }
            }

            AppCard {
                Column(Modifier.padding(vertical = 8.dp)) {
                    Text("Shading guide", Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Small examples at the end of the instructions: wrong ways to shade (tick, cross, speck, partly filled) and then the right one.",
                        Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FieldSwitch("Show the shading guide", header.showGuide) { header = header.copy(showGuide = it) }
                    FieldSwitch("A B C D letters above the bubbles", header.showLetters) { header = header.copy(showLetters = it) }
                }
            }

            AppCard(container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f), border = null) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text(
                        "The Name box is always printed: the scanner keeps a photo of it so you can tell whose sheet it is. Changes apply to sheets you create from now on; sheets already printed keep working.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun FieldSwitch(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(on, onChange)
    }
}

/** The top of the sheet drawn by the same code that prints it, on a paper-coloured card. */
@Composable
private fun HeaderPreview(header: SheetHeader) {
    val layout = remember { SheetLayout.build(SheetSpec(20, 4)) }
    val measurer = rememberTextMeasurer()
    // 0..MM_SHOWN of the page's height: the title, the boxes and the instructions.
    val mmShown = 76f
    Column(Modifier.fillMaxWidth().shadow(4.dp, RoundedCornerShape(16.dp), ambientColor = Color(0xFF3A2A8A), spotColor = Color(0xFF3A2A8A)).clip(RoundedCornerShape(16.dp)).background(Color.White)) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(SheetLayout.PAGE_WIDTH / mmShown)) {
            val ppm = size.width / SheetLayout.PAGE_WIDTH
            SheetDrawing.draw(ComposePainter(this, ppm, measurer), layout, layout.pages.first(), header)
        }
    }
}
