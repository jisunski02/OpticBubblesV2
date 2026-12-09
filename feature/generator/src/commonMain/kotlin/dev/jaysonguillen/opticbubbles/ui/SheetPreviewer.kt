package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.ui.graphics.ImageBitmap
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec

/** Platform hook that draws the sheet exactly as it will print, one image per page. Empty if it can't. */
fun interface SheetPreviewer {
    /** [shaded] fills in answers on the sheet (question number, counted from 1, to the choice indexes counted from 0): an answer key's right answers. Empty draws it blank. */
    fun render(spec: SheetSpec, header: SheetHeader, shaded: Map<Int, Set<Int>>): List<ImageBitmap>
}

/**
 * The bubbles to fill in to show an answer key: every right letter of each item. [answers] is one entry per item joined by commas ("A,BC,,D": item 2 takes B
 * or C, item 3 is not set yet and shows nothing); see [keyAnswersText].
 */
fun keyShading(answers: String): Map<Int, Set<Int>> =
    answers.split(",").mapIndexedNotNull { index, letters ->
        letters.filter { it in 'A'..'Z' }.map { it - 'A' }.toSet().takeIf { it.isNotEmpty() }?.let { (index + 1) to it }
    }.toMap()

/** What [keyShading] reads: each item's right letters (from `AnswerKey.accepted`), joined by commas. */
fun keyAnswersText(perItem: List<String>): String = perItem.joinToString(",")
