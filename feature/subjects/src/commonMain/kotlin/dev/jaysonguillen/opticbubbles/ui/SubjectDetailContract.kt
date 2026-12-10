package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ClassSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for one subject's screen: its classes and answer keys.

sealed interface SubjectDetailDialog {
    data object SettingMark : SubjectDetailDialog
    data object AddingClass : SubjectDetailDialog
    data class RenamingClass(val schoolClass: ClassSummary) : SubjectDetailDialog
    data class DeletingClass(val schoolClass: ClassSummary) : SubjectDetailDialog
}

data class SubjectDetailState(
    val content: SubjectDetailContent = SubjectDetailContent(),
    /** Keys whose delete is waiting behind an Undo. */
    val hiddenKeyIds: Set<Long> = emptySet(),
    val dialog: SubjectDetailDialog? = null,
    val notice: String? = null,
) {
    val classes: List<ClassSummary> get() = content.classes
    val keys: List<AnswerKey> get() = subjectDetailVisibleKeys(content.keys, hiddenKeyIds)
}

sealed interface SubjectDetailIntent {
    data object Start : SubjectDetailIntent
    data class HideKey(val keyId: Long) : SubjectDetailIntent
    data class RestoreKey(val keyId: Long) : SubjectDetailIntent
    data class DeleteKey(val keyId: Long) : SubjectDetailIntent
    data object AskSetMark : SubjectDetailIntent
    data object AskAddClass : SubjectDetailIntent
    data class AskRenameClass(val schoolClass: ClassSummary) : SubjectDetailIntent
    data class AskDeleteClass(val schoolClass: ClassSummary) : SubjectDetailIntent
    data object Dismiss : SubjectDetailIntent
    data class SaveMark(val percent: Int?) : SubjectDetailIntent
    data class AddClass(val name: String) : SubjectDetailIntent
    data class RenameClass(val schoolClass: ClassSummary, val name: String) : SubjectDetailIntent
    data class DeleteClass(val schoolClass: ClassSummary) : SubjectDetailIntent
    data object NoticeShown : SubjectDetailIntent
}

sealed interface SubjectDetailResult {
    data class Loaded(val content: SubjectDetailContent) : SubjectDetailResult
    data class KeyHidden(val keyId: Long) : SubjectDetailResult
    data class KeyRestored(val keyId: Long) : SubjectDetailResult
    data class Asked(val dialog: SubjectDetailDialog) : SubjectDetailResult
    data object Dismissed : SubjectDetailResult
    data class Failed(val message: String) : SubjectDetailResult
    data object NoticeCleared : SubjectDetailResult
}

fun reduceSubjectDetail(state: SubjectDetailState, result: SubjectDetailResult): SubjectDetailState = when (result) {
    is SubjectDetailResult.Loaded -> state.copy(content = result.content)
    is SubjectDetailResult.KeyHidden -> state.copy(hiddenKeyIds = state.hiddenKeyIds + result.keyId)
    is SubjectDetailResult.KeyRestored -> state.copy(hiddenKeyIds = state.hiddenKeyIds - result.keyId)
    is SubjectDetailResult.Asked -> state.copy(dialog = result.dialog)
    SubjectDetailResult.Dismissed -> state.copy(dialog = null)
    is SubjectDetailResult.Failed -> state.copy(notice = result.message)
    SubjectDetailResult.NoticeCleared -> state.copy(notice = null)
}

class SubjectDetailStore(
    private val subjectId: Long,
    private val observeDetail: ObserveSubjectDetail,
    private val setMark: SetSubjectPassingMark,
    private val addClass: AddSubjectClass,
    private val renameClass: RenameSubjectClass,
    private val deleteClass: DeleteSubjectClass,
    private val deleteKey: DeleteSubjectKey,
    scope: CoroutineScope,
) : MviStore<SubjectDetailState, SubjectDetailIntent, SubjectDetailResult, Nothing>(SubjectDetailState(), scope) {
    private var observing: Job? = null

    override fun reduce(state: SubjectDetailState, result: SubjectDetailResult) = reduceSubjectDetail(state, result)

    override fun onIntent(intent: SubjectDetailIntent) {
        when (intent) {
            // Shown again after another screen was on top: already watching, so nothing is blanked or reloaded.
            SubjectDetailIntent.Start -> if (observing == null) observing = scope.launch { observeDetail(subjectId).collect { content -> dispatch(SubjectDetailResult.Loaded(content)) } }
            is SubjectDetailIntent.HideKey -> dispatch(SubjectDetailResult.KeyHidden(intent.keyId))
            is SubjectDetailIntent.RestoreKey -> dispatch(SubjectDetailResult.KeyRestored(intent.keyId))
            is SubjectDetailIntent.DeleteKey -> scope.launch { report(deleteKey(intent.keyId)) }
            SubjectDetailIntent.AskSetMark -> dispatch(SubjectDetailResult.Asked(SubjectDetailDialog.SettingMark))
            SubjectDetailIntent.AskAddClass -> dispatch(SubjectDetailResult.Asked(SubjectDetailDialog.AddingClass))
            is SubjectDetailIntent.AskRenameClass -> dispatch(SubjectDetailResult.Asked(SubjectDetailDialog.RenamingClass(intent.schoolClass)))
            is SubjectDetailIntent.AskDeleteClass -> dispatch(SubjectDetailResult.Asked(SubjectDetailDialog.DeletingClass(intent.schoolClass)))
            SubjectDetailIntent.Dismiss -> dispatch(SubjectDetailResult.Dismissed)
            is SubjectDetailIntent.SaveMark -> { dispatch(SubjectDetailResult.Dismissed); scope.launch { report(setMark(subjectId, intent.percent)) } }
            is SubjectDetailIntent.AddClass -> { dispatch(SubjectDetailResult.Dismissed); scope.launch { report(addClass(subjectId, intent.name)) } }
            is SubjectDetailIntent.RenameClass -> { dispatch(SubjectDetailResult.Dismissed); scope.launch { report(renameClass(intent.schoolClass.id, intent.name)) } }
            is SubjectDetailIntent.DeleteClass -> { dispatch(SubjectDetailResult.Dismissed); scope.launch { report(deleteClass(intent.schoolClass.id)) } }
            SubjectDetailIntent.NoticeShown -> dispatch(SubjectDetailResult.NoticeCleared)
        }
    }

    private fun report(outcome: SchoolOutcome<Unit>) {
        if (outcome is SchoolOutcome.Failure) dispatch(SubjectDetailResult.Failed(outcome.message))
    }
}
