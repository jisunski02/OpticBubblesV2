package dev.jaysonguillen.opticbubbles.sheet

import kotlin.math.ceil
import kotlin.math.min

/** What a teacher picks when generating a sheet, and what an answer key stores. */
data class SheetSpec(val questions: Int, val choices: Int) {
    init {
        require(questions in MIN_QUESTIONS..MAX_QUESTIONS) { "questions must be $MIN_QUESTIONS..$MAX_QUESTIONS" }
        require(choices in MIN_CHOICES..MAX_CHOICES) { "choices must be $MIN_CHOICES..$MAX_CHOICES" }
    }

    val choiceLetters: List<Char> get() = List(choices) { 'A' + it }

    /** e.g. "20 items · A–D" */
    val summary: String get() = "$questions items · A–${'A' + choices - 1}"

    companion object {
        const val MIN_QUESTIONS = 20
        const val MAX_QUESTIONS = 150
        const val MIN_CHOICES = 3
        const val MAX_CHOICES = 5
    }
}

/**
 * All coordinates are millimetres from the top-left corner of the page.
 * The bottom-right marker is [hollow] (a ring) so the scanner can tell which way up the sheet is.
 */
data class Marker(val x: Float, val y: Float, val size: Float, val hollow: Boolean = false) {
    val centerX: Float get() = x + size / 2
    val centerY: Float get() = y + size / 2
}

data class BubblePos(val question: Int, val choiceIndex: Int, val cx: Float, val cy: Float)

/** [boxWidth] is the width the printed number needs, which the marked-up image uses for its red box. */
data class QuestionLabel(val question: Int, val right: Float, val cy: Float, val boxWidth: Float)

data class ChoiceHeader(val letter: Char, val cx: Float, val cy: Float)

data class PageLayout(
    val pageIndex: Int,
    val pageCount: Int,
    val firstQuestion: Int,
    val lastQuestion: Int,
    val markers: List<Marker>,
    val bubbles: List<BubblePos>,
    val labels: List<QuestionLabel>,
    val headers: List<ChoiceHeader>,
)

data class SheetLayout(
    val spec: SheetSpec,
    val pageWidth: Float,
    val pageHeight: Float,
    val bubbleRadius: Float,
    /** Distance between neighbouring choices in a row. */
    val choiceSpacing: Float,
    /** Point size of the printed item numbers. */
    val labelFontSize: Float,
    val pages: List<PageLayout>,
) {
    /** One printed page's worth of geometry, shared by every page of a sheet. */
    private class Geometry(
        val columns: Int,
        val rows: Int,
        val pitch: Float,
        val spacing: Float,
        val radius: Float,
        val labelWidth: Float,
        val labelGap: Float,
        val labelBox: Float,
        val fontSize: Float,
    )

    companion object {
        const val PAGE_WIDTH = 210f
        const val PAGE_HEIGHT = 297f
        const val MARKER_SIZE = 12f
        const val MARKER_INSET = 10f
        /** Side of the white square cut out of the hollow marker. */
        const val HOLLOW_INNER = 6f
        const val BUBBLE_RADIUS = 2.4f
        /** Every sheet fits one page; sheets past [DENSE_FROM] shrink their bubbles to do it. */
        const val QUESTIONS_PER_PAGE = SheetSpec.MAX_QUESTIONS
        const val DENSE_FROM = 100

        /** Left and right edges of the header, clear of the corner squares. */
        const val HEADER_LEFT = 28f
        const val HEADER_RIGHT = 182f

        /** The Name box in the header, in mm from the page's top-left: the scanner keeps a photo of what is written inside it. */
        const val NAME_BOX_Y = 33.5f
        const val NAME_BOX_WIDTH = 98f
        const val NAME_BOX_HEIGHT = 11f
        const val NAME_X = HEADER_LEFT + 0.7f
        const val NAME_Y = NAME_BOX_Y + 0.7f
        const val NAME_WIDTH = NAME_BOX_WIDTH - 1.4f
        const val NAME_HEIGHT = NAME_BOX_HEIGHT - 1.4f

        private const val GRID_LEFT = 16f
        private const val GRID_RIGHT = PAGE_WIDTH - 16f
        private const val HEADERS_Y = 74f
        private const val ROWS_TOP = 82f
        private const val ROWS_BOTTOM = 268f
        private const val MAX_ROW_PITCH = 17f
        private const val MAX_CHOICE_SPACING = 12f

        /** Smallest clear space left between two bubbles in a row or column. */
        private const val MIN_GAP = 1.8f

        fun build(spec: SheetSpec): SheetLayout {
            val pageCount = ceilDiv(spec.questions, QUESTIONS_PER_PAGE)
            val geometry = geometry(spec, min(spec.questions, QUESTIONS_PER_PAGE))
            val pages = List(pageCount) { page ->
                val first = page * QUESTIONS_PER_PAGE + 1
                val last = min(spec.questions, first + QUESTIONS_PER_PAGE - 1)
                buildPage(spec, geometry, page, pageCount, first, last)
            }
            return SheetLayout(spec, PAGE_WIDTH, PAGE_HEIGHT, geometry.radius, geometry.spacing, geometry.fontSize, pages)
        }

        private fun geometry(spec: SheetSpec, count: Int): Geometry {
            if (count <= DENSE_FROM) {
                val columns = when {
                    count <= 10 -> 1
                    count <= 50 -> 2
                    count <= 75 -> 3
                    else -> 4
                }
                val rows = ceilDiv(count, columns)
                val columnWidth = (GRID_RIGHT - GRID_LEFT) / columns
                return Geometry(
                    columns, rows,
                    pitch = min(MAX_ROW_PITCH, (ROWS_BOTTOM - ROWS_TOP) / (rows - 1).coerceAtLeast(1)),
                    spacing = min(MAX_CHOICE_SPACING, (columnWidth - 9f - 2f) / spec.choices),
                    radius = BUBBLE_RADIUS, labelWidth = 9f, labelGap = 5f, labelBox = 9f, fontSize = 10f,
                )
            }
            // Dense: five columns, smaller numbers, and bubbles only as large as the row and column leave room for.
            val columns = 5
            val rows = ceilDiv(count, columns)
            val columnWidth = (GRID_RIGHT - GRID_LEFT) / columns
            val labelWidth = 10f
            val pitch = min(MAX_ROW_PITCH, (ROWS_BOTTOM - ROWS_TOP) / (rows - 1))
            // Width left for the choices once the number, a bubble's own half-width and a gutter are taken out.
            val spacing = min(MAX_CHOICE_SPACING, (columnWidth - labelWidth - 2f - 1.5f) / (spec.choices - 1))
            val radius = minOf(BUBBLE_RADIUS, (spacing - MIN_GAP) / 2, (pitch - MIN_GAP) / 2)
            return Geometry(columns, rows, pitch, spacing, radius, labelWidth, labelGap = 3.7f, labelBox = 7f, fontSize = 8f)
        }

        private fun buildPage(spec: SheetSpec, g: Geometry, page: Int, pageCount: Int, first: Int, last: Int): PageLayout {
            val count = last - first + 1
            val columnWidth = (GRID_RIGHT - GRID_LEFT) / g.columns
            val blockWidth = g.labelWidth + g.spacing * (spec.choices - 1)

            val bubbles = ArrayList<BubblePos>(count * spec.choices)
            val labels = ArrayList<QuestionLabel>(count)
            val headers = ArrayList<ChoiceHeader>(g.columns * spec.choices)

            for (col in 0 until g.columns) {
                // Centre each block inside its column slot.
                val blockLeft = GRID_LEFT + col * columnWidth + (columnWidth - blockWidth) / 2
                val bubblesLeft = blockLeft + g.labelWidth
                for (i in 0 until spec.choices) {
                    headers += ChoiceHeader('A' + i, bubblesLeft + i * g.spacing, HEADERS_Y)
                }
                for (row in 0 until g.rows) {
                    val q = first + col * g.rows + row
                    if (q > last) break
                    val cy = ROWS_TOP + row * g.pitch
                    labels += QuestionLabel(q, bubblesLeft - g.labelGap, cy, g.labelBox)
                    for (i in 0 until spec.choices) {
                        bubbles += BubblePos(q, i, bubblesLeft + i * g.spacing, cy)
                    }
                }
            }

            val far = PAGE_WIDTH - MARKER_INSET - MARKER_SIZE
            val bottom = PAGE_HEIGHT - MARKER_INSET - MARKER_SIZE
            // Order is top-left, top-right, bottom-left, bottom-right (hollow).
            val markers = listOf(
                Marker(MARKER_INSET, MARKER_INSET, MARKER_SIZE),
                Marker(far, MARKER_INSET, MARKER_SIZE),
                Marker(MARKER_INSET, bottom, MARKER_SIZE),
                Marker(far, bottom, MARKER_SIZE, hollow = true),
            )
            return PageLayout(page, pageCount, first, last, markers, bubbles, labels, headers)
        }

        private fun ceilDiv(a: Int, b: Int) = ceil(a.toDouble() / b).toInt()
    }
}
