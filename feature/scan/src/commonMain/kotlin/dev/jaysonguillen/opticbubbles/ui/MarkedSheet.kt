package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.sheet.ResultMarks
import dev.jaysonguillen.opticbubbles.sheet.SheetDrawing
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.TextAlign

/**
 * The sheet as the PDF prints it, filled in the way the student shaded it and marked: a green tick on right answers, a red
 * cross on wrong ones, the right answer ticked, and the score at the top. It is drawn from the saved answers and the key,
 * so it is the same for a scan that has just been taken and one saved long ago.
 */
private fun DrawScope.drawMarkedSheet(ppm: Float, measurer: TextMeasurer, layout: SheetLayout, header: SheetHeader, key: AnswerKey, answers: String, name: String?, doubtful: List<Int> = emptyList()) {
    val page = layout.pages.first()
    val shaded = answers.indices.filter { answers[it] in 'A'..'Z' }.associate { (it + 1) to setOf(answers[it] - 'A') }
    val painter = ComposePainter(this, ppm, measurer)
    SheetDrawing.draw(painter, layout, page, header.copy(showLetters = true), shaded)
    if (!name.isNullOrBlank()) painter.text(name, SheetLayout.NAME_X + 2.5f, SheetLayout.NAME_BOX_Y + 7.4f, 4.6f, false, TextAlign.LEFT, 0xFF1F3A8A.toInt())
    ResultMarks.draw(painter, layout, page, key, answers, doubtful)
}

/** The whole marked page on a card, small: tap it to open [MarkedSheetFullScreen]. */
@Composable
fun MarkedSheetPreview(key: AnswerKey, answers: String, name: String?, onOpen: () -> Unit, modifier: Modifier = Modifier, doubtful: List<Int> = emptyList()) {
    val layout = remember(key.spec) { SheetLayout.build(key.spec) }
    val header = LocalSheetHeader.current
    val measurer = rememberTextMeasurer()
    Canvas(
        modifier.fillMaxWidth().aspectRatio(SheetLayout.PAGE_WIDTH / SheetLayout.PAGE_HEIGHT)
            .clip(MaterialTheme.shapes.medium).background(Color.White).clickable(onClick = onOpen),
    ) { drawMarkedSheet(size.width / SheetLayout.PAGE_WIDTH, measurer, layout, header, key, answers, name, doubtful) }
}

/** The marked page to fill the screen, with pinch and drag to read the small print. */
@Composable
fun MarkedSheetFullScreen(
    title: String,
    key: AnswerKey,
    answers: String,
    name: String?,
    onBack: () -> Unit,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    doubtful: List<Int> = emptyList(),
) {
    val layout = remember(key.spec) { SheetLayout.build(key.spec) }
    val header = LocalSheetHeader.current
    val measurer = rememberTextMeasurer()
    BackHandler(true, onBack)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        OpticTopBar(title, subtitle = "Green ✓ right · red ✗ wrong · pinch to zoom", onBack = onBack, actions = actions)
        SheetCanvas(Modifier.weight(1f).fillMaxWidth(), hint = "Pinch to zoom", zoomedHint = "Double-tap to zoom out") { p ->
            drawMarkedSheet(p, measurer, layout, header, key, answers, name, doubtful)
        }
    }
}
