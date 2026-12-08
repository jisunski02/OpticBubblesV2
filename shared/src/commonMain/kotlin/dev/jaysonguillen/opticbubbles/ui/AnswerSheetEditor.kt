package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.sheet.SheetDrawing
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.sheet.TextAlign
import kotlin.math.hypot

/**
 * Full-screen answer key: the printed sheet itself. Pinch to zoom, drag to move, tap the bubble that is the correct answer
 * (tap it again to clear it). An item takes up to [maxCorrect] bubbles; with a limit of 1 a tap moves the answer.
 */
@Composable
fun AnswerSheetEditor(
    spec: SheetSpec,
    /** The letters that score on each item, "" while not set. */
    accepted: List<String>,
    /** How many letters one item may have. */
    maxCorrect: Int,
    onAccepted: (List<String>) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
    title: String,
) {
    val header = LocalSheetHeader.current
    val layout = remember(spec) { SheetLayout.build(spec) }
    val page = layout.pages.first()
    val answered = accepted.count { it.isNotEmpty() }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(note) { if (note != null) { delay(1800); note = null } }
    val measurer = rememberTextMeasurer()
    val haptic = LocalHapticFeedback.current
    BackHandler(true, onBack)

    // The tap handler outlives recompositions, so it must read the newest answers, not the ones from when it started.
    val latest by rememberUpdatedState(accepted)
    val latestOnAccepted by rememberUpdatedState(onAccepted)
    fun tap(x: Float, y: Float) {
        val reach = layout.choiceSpacing * 0.55f
        val hit = page.bubbles.minByOrNull { hypot(it.cx - x, it.cy - y) }?.takeIf { hypot(it.cx - x, it.cy - y) <= reach } ?: return
        val letter = 'A' + hit.choiceIndex
        val now = latest[hit.question - 1]
        val next = when {
            letter in now -> now.filter { it != letter }
            maxCorrect == 1 -> letter.toString()
            now.length < maxCorrect -> AnswerKey.letters(now + letter)
            else -> { note = "This item already has $maxCorrect right answers. Tap one to clear it."; null }
        } ?: return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        latestOnAccepted(latest.toMutableList().also { it[hit.question - 1] = next })
    }

    val primary = MaterialTheme.colorScheme.primary
    val tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        OpticTopBar(
            title,
            subtitle = (if (answered == spec.questions) "All ${spec.questions} answers set" else "$answered of ${spec.questions} answers set") + if (maxCorrect > 1) " · up to $maxCorrect per item" else "",
            onBack = onBack,
            actions = {
                if (answered > 0) TextButton(onClick = { onAccepted(List(spec.questions) { "" }) }) {
                    Text("Clear all", color = Color.White)
                }
            },
        )
        LinearProgressIndicator(
            progress = { answered.toFloat() / spec.questions },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            trackColor = Color.Transparent,
            drawStopIndicator = {},
        )
        SheetCanvas(
            Modifier.weight(1f).fillMaxWidth(),
            hint = note ?: "Pinch to zoom · tap a bubble to set the answer",
            zoomedHint = note ?: "Tap a bubble to set the answer · double-tap to zoom out",
            onTap = ::tap,
        ) { p ->
            val painter = ComposePainter(this, p, measurer)
            // Rows with no answer yet get a faint tint so what is left to do stands out.
            val rowHeight = (page.bubbles.firstOrNull { it.question == 2 }?.cy ?: 0f) - (page.bubbles.firstOrNull()?.cy ?: 0f)
            for (l in page.labels) if (accepted[l.question - 1].isEmpty()) {
                val rowBubbles = page.bubbles.filter { it.question == l.question }
                val left = l.right - l.boxWidth
                val right = rowBubbles.last().cx + layout.bubbleRadius + 1.5f
                val half = (layout.bubbleRadius + 1.2f).coerceAtMost(if (rowHeight > 0f) rowHeight / 2 else 4f)
                drawRoundRect(tint, Offset(left * p, (l.cy - half) * p), Size((right - left) * p, 2 * half * p), CornerRadius(half * p))
            }
            SheetDrawing.draw(painter, layout, page, header.copy(showLetters = true))
            for (b in page.bubbles) if (('A' + b.choiceIndex) in accepted[b.question - 1]) {
                drawCircle(primary, (layout.bubbleRadius + 0.35f) * p, Offset(b.cx * p, b.cy * p))
                painter.text(
                    ('A' + b.choiceIndex).toString(), b.cx, b.cy + layout.bubbleRadius * 0.36f, layout.bubbleRadius * 1.15f,
                    bold = true, align = TextAlign.CENTER, color = 0xFFFFFFFF.toInt(),
                )
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                Button(onClick = onSave, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save answer key")
                }
            }
        }
    }
}
