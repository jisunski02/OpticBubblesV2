package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ClassSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for one board exam (Results, Parts and Batches tabs). The tab itself stays with the caller so it survives going to another screen and back.

sealed interface BoardExamDialog {
    data object EditRule : BoardExamDialog
    data object AddBatch : BoardExamDialog
    data class RenameBatch(val batch: ClassSummary) : BoardExamDialog
    data class DeleteBatch(val batch: ClassSummary) : BoardExamDialog
    data class DeletePart(val part: AnswerKey) : BoardExamDialog
}

data class BoardExamDetailState(
    val data: BoardExamDetailData = BoardExamDetailData(),
    val view: BoardExamResultsView = boardExamResultsOf(BoardExamDetailData()),
    val dialog: BoardExamDialog? = null,
    val query: String = "",
    val filter: BoardExamResultFilter = BoardExamResultFilter.ALL,
    val sort: BoardExamResultSort = BoardExamResultSort.RANK,
    /** The band of averages picked on the histogram (0 to 9), or -1 for none. */
    val band: Int = -1,
    val expandedPart: Long? = null,
    val highlightedPart: Int? = null,
    val problem: String? = null,
) {
    val shownExaminees get() = boardShownExaminees(view.outcomes, filter, band, query, sort)
}

sealed interface BoardExamDetailIntent {
    data object Start : BoardExamDetailIntent
    data class PickFilter(val filter: BoardExamResultFilter) : BoardExamDetailIntent
    data class PickBand(val band: Int) : BoardExamDetailIntent
    data class SetQuery(val text: String) : BoardExamDetailIntent
    data class SetSort(val sort: BoardExamResultSort) : BoardExamDetailIntent
    data class TogglePart(val keyId: Long) : BoardExamDetailIntent
    data class HighlightPart(val index: Int) : BoardExamDetailIntent
    data object MakeWeightsEqual : BoardExamDetailIntent
    data class ChangeWeight(val part: AnswerKey, val delta: Int) : BoardExamDetailIntent
    data class Ask(val dialog: BoardExamDialog) : BoardExamDetailIntent
    data object Dismiss : BoardExamDetailIntent
    data class SaveRule(val rule: dev.jaysonguillen.opticbubbles.data.BoardRule) : BoardExamDetailIntent
    data class ConfirmName(val name: String) : BoardExamDetailIntent
    data object ConfirmDelete : BoardExamDetailIntent
}

sealed interface BoardExamDetailResult {
    data class Loaded(val data: BoardExamDetailData) : BoardExamDetailResult
    data class FilterPicked(val filter: BoardExamResultFilter) : BoardExamDetailResult
    data class BandPicked(val band: Int) : BoardExamDetailResult
    data class QuerySet(val text: String) : BoardExamDetailResult
    data class SortSet(val sort: BoardExamResultSort) : BoardExamDetailResult
    data class PartToggled(val keyId: Long) : BoardExamDetailResult
    data class PartHighlighted(val index: Int) : BoardExamDetailResult
    data class DialogAsked(val dialog: BoardExamDialog) : BoardExamDetailResult
    data object Dismissed : BoardExamDetailResult
    data class Failed(val message: String) : BoardExamDetailResult
}

fun reduceBoardExamDetail(state: BoardExamDetailState, result: BoardExamDetailResult): BoardExamDetailState = when (result) {
    is BoardExamDetailResult.Loaded -> state.copy(data = result.data, view = boardExamResultsOf(result.data))
    // A new status filter drops the band, as the filter chips and the ring's counts always did.
    is BoardExamDetailResult.FilterPicked -> state.copy(filter = result.filter, band = -1)
    // Picking a band shows everyone in it, whatever the status filter was.
    is BoardExamDetailResult.BandPicked -> state.copy(band = result.band, filter = if (result.band >= 0) BoardExamResultFilter.ALL else state.filter)
    is BoardExamDetailResult.QuerySet -> state.copy(query = result.text)
    is BoardExamDetailResult.SortSet -> state.copy(sort = result.sort)
    is BoardExamDetailResult.PartToggled -> state.copy(expandedPart = if (state.expandedPart == result.keyId) null else result.keyId)
    is BoardExamDetailResult.PartHighlighted -> state.copy(highlightedPart = if (state.highlightedPart == result.index) null else result.index)
    is BoardExamDetailResult.DialogAsked -> state.copy(dialog = result.dialog)
    BoardExamDetailResult.Dismissed -> state.copy(dialog = null)
    is BoardExamDetailResult.Failed -> state.copy(problem = result.message)
}

class BoardExamDetailStore(
    private val subjectId: Long,
    private val observeDetail: ObserveBoardExamDetail,
    private val changeRule: ChangeBoardRule,
    private val changeWeight: ChangeBoardPartWeight,
    private val makeWeightsEqual: MakeBoardWeightsEqual,
    private val addBatch: AddBoardBatch,
    private val renameBatch: RenameBoardBatch,
    private val deleteBatch: DeleteBoardBatch,
    private val deletePart: DeleteBoardPart,
    scope: CoroutineScope,
) : MviStore<BoardExamDetailState, BoardExamDetailIntent, BoardExamDetailResult, Nothing>(BoardExamDetailState(), scope) {
    private var started = false

    override fun reduce(state: BoardExamDetailState, result: BoardExamDetailResult) = reduceBoardExamDetail(state, result)

    override fun onIntent(intent: BoardExamDetailIntent) {
        when (intent) {
            BoardExamDetailIntent.Start -> {
                if (started) return
                started = true
                scope.launch { observeDetail(subjectId).collect { dispatch(BoardExamDetailResult.Loaded(it)) } }
            }
            is BoardExamDetailIntent.PickFilter -> dispatch(BoardExamDetailResult.FilterPicked(intent.filter))
            is BoardExamDetailIntent.PickBand -> dispatch(BoardExamDetailResult.BandPicked(intent.band))
            is BoardExamDetailIntent.SetQuery -> dispatch(BoardExamDetailResult.QuerySet(intent.text))
            is BoardExamDetailIntent.SetSort -> dispatch(BoardExamDetailResult.SortSet(intent.sort))
            is BoardExamDetailIntent.TogglePart -> dispatch(BoardExamDetailResult.PartToggled(intent.keyId))
            is BoardExamDetailIntent.HighlightPart -> dispatch(BoardExamDetailResult.PartHighlighted(intent.index))
            BoardExamDetailIntent.MakeWeightsEqual -> perform { makeWeightsEqual(state.value.data.keys) }
            is BoardExamDetailIntent.ChangeWeight -> perform { changeWeight(intent.part, intent.delta) }
            is BoardExamDetailIntent.Ask -> dispatch(BoardExamDetailResult.DialogAsked(intent.dialog))
            BoardExamDetailIntent.Dismiss -> dispatch(BoardExamDetailResult.Dismissed)
            is BoardExamDetailIntent.SaveRule -> { dispatch(BoardExamDetailResult.Dismissed); perform { changeRule(subjectId, intent.rule) } }
            is BoardExamDetailIntent.ConfirmName -> {
                val dialog = state.value.dialog
                dispatch(BoardExamDetailResult.Dismissed)
                when (dialog) {
                    BoardExamDialog.AddBatch -> perform { addBatch(subjectId, intent.name) }
                    is BoardExamDialog.RenameBatch -> perform { renameBatch(dialog.batch.id, intent.name) }
                    else -> Unit
                }
            }
            BoardExamDetailIntent.ConfirmDelete -> {
                val dialog = state.value.dialog
                dispatch(BoardExamDetailResult.Dismissed)
                when (dialog) {
                    is BoardExamDialog.DeleteBatch -> perform { deleteBatch(dialog.batch.id) }
                    is BoardExamDialog.DeletePart -> perform { deletePart(dialog.part.id) }
                    else -> Unit
                }
            }
        }
    }

    private fun perform(action: suspend () -> SchoolOutcome<Unit>) {
        scope.launch {
            val outcome = action()
            if (outcome is SchoolOutcome.Failure) dispatch(BoardExamDetailResult.Failed(outcome.message))
        }
    }
}
