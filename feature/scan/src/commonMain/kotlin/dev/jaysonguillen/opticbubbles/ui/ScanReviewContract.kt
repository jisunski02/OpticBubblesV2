package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Score
import dev.jaysonguillen.opticbubbles.data.ScanSource
import dev.jaysonguillen.opticbubbles.data.Scoring
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the review screen: the answers (as corrected so far), the score that follows them, and what is on show.

enum class ScanReviewFilter { All, ToCheck, Matched }

data class ScanReviewState(
    val student: Student? = null,
    val key: AnswerKey? = null,
    /** Exactly what the camera saw; the list of items to check is fixed from it. */
    val detected: String = "",
    /** [detected] with the teacher's corrections. */
    val answers: String = "",
    val doubtful: List<Int> = emptyList(),
    /** How this sheet was taken, shown in the header so the teacher sees how it is being checked. */
    val source: ScanSource = ScanSource.Camera,
    /** The score of [answers] against [key]; null until the key is known. */
    val score: Score? = null,
    /** Rows stay put while being corrected, so these are fixed from the first reading. */
    val toCheck: List<Int> = emptyList(),
    val matched: List<Int> = emptyList(),
    val fullSheet: Boolean = false,
    /** The marked sheet is the default way to read a scan; the item-by-item list is the other chip. */
    val asSheet: Boolean = true,
    val filter: ScanReviewFilter = ScanReviewFilter.All,
    val saving: Boolean = false,
    val problem: String? = null,
) {
    val edited: Int get() = detected.indices.count { answers[it] != detected[it] }
    val shownItems: List<Int>
        get() = when (filter) {
            ScanReviewFilter.ToCheck -> toCheck
            ScanReviewFilter.Matched -> matched
            ScanReviewFilter.All -> detected.indices.toList()
        }
}

sealed interface ScanReviewIntent {
    data object Start : ScanReviewIntent
    data class Correct(val itemIndex: Int, val letter: Char) : ScanReviewIntent
    data class ShowFullSheet(val shown: Boolean) : ScanReviewIntent
    data class ChooseView(val asSheet: Boolean) : ScanReviewIntent
    data class ChooseFilter(val filter: ScanReviewFilter) : ScanReviewIntent
    data object Save : ScanReviewIntent
}

sealed interface ScanReviewResult {
    data class StudentLoaded(val student: Student?) : ScanReviewResult
    data class KeyLoaded(val key: AnswerKey?) : ScanReviewResult
    data class AnswersCorrected(val answers: String) : ScanReviewResult
    data class FullSheetShown(val shown: Boolean) : ScanReviewResult
    data class ViewChosen(val asSheet: Boolean) : ScanReviewResult
    data class FilterChosen(val filter: ScanReviewFilter) : ScanReviewResult
    data object Saving : ScanReviewResult
    data class SaveFailed(val message: String) : ScanReviewResult
}

sealed interface ScanReviewEffect {
    data object Saved : ScanReviewEffect
}

fun reduceScanReview(state: ScanReviewState, result: ScanReviewResult): ScanReviewState = when (result) {
    is ScanReviewResult.StudentLoaded -> state.copy(student = result.student)
    is ScanReviewResult.KeyLoaded -> {
        val key = result.key
        if (key == null) state.copy(key = null, score = null, toCheck = emptyList(), matched = emptyList())
        else {
            val toCheck = itemsToCheck(key, state.detected)
            val toCheckSet = toCheck.toSet()
            state.copy(key = key, score = Scoring.score(key, state.answers), toCheck = toCheck, matched = state.detected.indices.filter { it !in toCheckSet })
        }
    }
    is ScanReviewResult.AnswersCorrected -> state.copy(answers = result.answers, score = state.key?.let { Scoring.score(it, result.answers) })
    is ScanReviewResult.FullSheetShown -> state.copy(fullSheet = result.shown)
    is ScanReviewResult.ViewChosen -> state.copy(asSheet = result.asSheet)
    is ScanReviewResult.FilterChosen -> state.copy(filter = result.filter)
    ScanReviewResult.Saving -> state.copy(saving = true, problem = null)
    is ScanReviewResult.SaveFailed -> state.copy(saving = false, problem = result.message)
}

class ScanReviewStore(
    private val classId: Long,
    private val studentId: Long,
    private val keyId: Long,
    private val capture: ScanCapture,
    private val loadStudent: LoadScanReviewStudent,
    private val loadKey: LoadScanReviewKey,
    private val saveScore: SaveScanScore,
    scope: CoroutineScope,
) : MviStore<ScanReviewState, ScanReviewIntent, ScanReviewResult, ScanReviewEffect>(
    ScanReviewState(detected = capture.answers, answers = capture.answers, doubtful = capture.doubtful, source = capture.source), scope,
) {
    override fun reduce(state: ScanReviewState, result: ScanReviewResult) = reduceScanReview(state, result)

    override fun onIntent(intent: ScanReviewIntent) {
        when (intent) {
            // Shown again after the screen was covered: load only what is still missing, and keep the corrections.
            ScanReviewIntent.Start -> {
                if (state.value.student == null) scope.launch { (loadStudent(studentId) as? SchoolOutcome.Success)?.let { dispatch(ScanReviewResult.StudentLoaded(it.value)) } }
                if (state.value.key == null) scope.launch { (loadKey(keyId) as? SchoolOutcome.Success)?.let { dispatch(ScanReviewResult.KeyLoaded(it.value)) } }
            }
            is ScanReviewIntent.Correct -> dispatch(ScanReviewResult.AnswersCorrected(toggleScanAnswer(state.value.answers, intent.itemIndex, intent.letter)))
            is ScanReviewIntent.ShowFullSheet -> dispatch(ScanReviewResult.FullSheetShown(intent.shown))
            is ScanReviewIntent.ChooseView -> dispatch(ScanReviewResult.ViewChosen(intent.asSheet))
            is ScanReviewIntent.ChooseFilter -> dispatch(ScanReviewResult.FilterChosen(intent.filter))
            ScanReviewIntent.Save -> {
                val current = state.value
                val key = current.key ?: return
                val student = current.student ?: return
                if (current.saving) return
                dispatch(ScanReviewResult.Saving)
                scope.launch {
                    when (val outcome = saveScore(classId, student, key, current.answers, capture)) {
                        is SchoolOutcome.Success -> send(ScanReviewEffect.Saved)
                        is SchoolOutcome.Failure -> dispatch(ScanReviewResult.SaveFailed(outcome.message))
                    }
                }
            }
        }
    }
}
