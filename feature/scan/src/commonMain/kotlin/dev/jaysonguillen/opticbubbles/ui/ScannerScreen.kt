package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.Composable
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ScanSource

/**
 * What a scan produced: one character per item (a letter, '_' for blank, '*' for more than one shaded),
 * a flattened image of each page, in order, for [ResultAnnotator] to mark up, and a small photo of the sheet's
 * Name line (null if it couldn't be cut out). [doubtful] lists the 0-based items that were read but only lightly or partly shaded.
 * [source] is how the sheet was taken: live by the camera, or from a picture chosen from the gallery or a file.
 */
class ScanCapture(
    val answers: String,
    val pages: List<ByteArray>,
    val nameImage: ByteArray? = null,
    val doubtful: List<Int> = emptyList(),
    val source: ScanSource = ScanSource.Camera,
)

/** What the camera screen is asked to do. */
class ScannerRequest(
    val key: AnswerKey,
    /** Every answer key of the subject, so the camera can offer the one that fits when the sheet isn't for [key]. */
    val keys: List<AnswerKey> = emptyList(),
    /** Switch the scan to another answer key of the subject. */
    val onUseKey: (AnswerKey) -> Unit = {},
    /**
     * True when scanning many sheets in a row: each capture goes to [onCapture] and the camera stays open
     * for the next sheet until the teacher taps finish. False scans one sheet and ends.
     */
    val batch: Boolean,
    /** One-sheet mode: the sheet was taken. */
    val onCapture: (capture: ScanCapture) -> Unit,
    /**
     * Batch mode: drawn over the camera right after a sheet is taken, so the teacher says whose it is before it is
     * saved. Calls [onChosen] with the student (null to name it later) and a short label for the confirmation,
     * or [onRescan] to throw this reading away and take the sheet again.
     */
    val naming: @Composable (
        capture: ScanCapture,
        scanNo: Int,
        onChosen: (studentId: Long?, who: String) -> Unit,
        onRescan: () -> Unit,
    ) -> Unit,
    /** Batch mode: store the sheet, under [studentId] (null if it is to be named later). [scanNo] counts 1, 2, 3... in the batch. */
    val onSaveSheet: (capture: ScanCapture, scanNo: Int, studentId: Long?) -> Unit,
    /** Batch mode: the teacher is done scanning. */
    val onFinish: () -> Unit,
    /** The teacher backed out. */
    val onClose: () -> Unit,
)

/** Platform camera screen. */
typealias ScannerScreen = @Composable (ScannerRequest) -> Unit

/** Draws green/red marks and the score onto the scanned pages. Returns encoded image bytes, or null if it can't. */
fun interface ResultAnnotator {
    fun annotate(key: AnswerKey, answers: String, pages: List<ByteArray>, doubtful: List<Int>): ByteArray?
}
