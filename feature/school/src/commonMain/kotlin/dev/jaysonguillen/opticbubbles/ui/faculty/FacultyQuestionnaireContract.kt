package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Questionnaire screen.

data class FacultyQuestionnaireState(
    val loading: Boolean = true,
    val questionnaire: FacultyQuestionnaire? = null,
    /** The item editor while it is open. */
    val draft: FacultyQuestionnaireDraft? = null,
    /** What stops the item from being saved or a picture from being sent (the server's words, or the size check); it shows inside the editor. */
    val draftProblem: String? = null,
    val saving: Boolean = false,
    /** The pictures being sent or removed right now, each shown with a spinner. */
    val busyPictures: Set<FacultyQuestionnaireTarget> = emptySet(),
    /** The bytes of pictures already read, by picture id, so each is fetched once. */
    val pictures: Map<String, ByteArray> = emptyMap(),
    /** Pictures already asked for (also the ones that could not be read, which are not asked for again). */
    val picturesAsked: Set<String> = emptySet(),
    val notice: String? = null,
    val problem: String? = null,
)

sealed interface FacultyQuestionnaireIntent {
    data object Start : FacultyQuestionnaireIntent
    data class OpenItem(val itemNo: Int) : FacultyQuestionnaireIntent
    data class ChangeDraft(val draft: FacultyQuestionnaireDraft) : FacultyQuestionnaireIntent
    /** Saves the text of the item and closes the editor. */
    data object Save : FacultyQuestionnaireIntent
    data object Close : FacultyQuestionnaireIntent
    /** Goes to another item of the editor, saving what was typed first when it changed. -1 is the previous item, 1 the next. */
    data class Move(val delta: Int) : FacultyQuestionnaireIntent
    data class JumpTo(val itemNo: Int) : FacultyQuestionnaireIntent
    data class AddPicture(val target: FacultyQuestionnaireTarget, val picture: FacultyQuestionnairePicture) : FacultyQuestionnaireIntent
    data class RemovePicture(val target: FacultyQuestionnaireTarget) : FacultyQuestionnaireIntent
    /** A thumbnail on screen needs the bytes of this picture. */
    data class LoadPicture(val imageId: String) : FacultyQuestionnaireIntent
}

sealed interface FacultyQuestionnaireResult {
    data class Loaded(val questionnaire: FacultyQuestionnaire) : FacultyQuestionnaireResult
    data class Failed(val message: String) : FacultyQuestionnaireResult
    data class Told(val message: String) : FacultyQuestionnaireResult
    data object Saving : FacultyQuestionnaireResult
    data class SaveRefused(val message: String) : FacultyQuestionnaireResult
    data class DraftOpened(val draft: FacultyQuestionnaireDraft) : FacultyQuestionnaireResult
    data class DraftChanged(val draft: FacultyQuestionnaireDraft) : FacultyQuestionnaireResult
    data object DraftClosed : FacultyQuestionnaireResult
    data class PictureBusy(val target: FacultyQuestionnaireTarget, val busy: Boolean) : FacultyQuestionnaireResult
    data class PictureRefused(val message: String) : FacultyQuestionnaireResult
    data class PictureAsked(val imageId: String) : FacultyQuestionnaireResult
    data class PictureRead(val imageId: String, val bytes: ByteArray?) : FacultyQuestionnaireResult
}

fun reduceFacultyQuestionnaire(state: FacultyQuestionnaireState, result: FacultyQuestionnaireResult): FacultyQuestionnaireState = when (result) {
    is FacultyQuestionnaireResult.Loaded -> state.copy(loading = false, questionnaire = result.questionnaire, draft = state.draft?.let { refreshedPictures(it, result.questionnaire) }, saving = false, problem = null)
    is FacultyQuestionnaireResult.Failed -> state.copy(loading = false, saving = false, problem = result.message, notice = null)
    is FacultyQuestionnaireResult.Told -> state.copy(notice = result.message, problem = null)
    FacultyQuestionnaireResult.Saving -> state.copy(saving = true, draftProblem = null, problem = null, notice = null)
    is FacultyQuestionnaireResult.SaveRefused -> state.copy(saving = false, draftProblem = result.message)
    is FacultyQuestionnaireResult.DraftOpened -> state.copy(draft = result.draft, draftProblem = null, problem = null, notice = null)
    is FacultyQuestionnaireResult.DraftChanged -> state.copy(draft = result.draft, draftProblem = null)
    FacultyQuestionnaireResult.DraftClosed -> state.copy(draft = null, draftProblem = null)
    is FacultyQuestionnaireResult.PictureBusy -> state.copy(
        busyPictures = if (result.busy) state.busyPictures + result.target else state.busyPictures - result.target,
        draftProblem = if (result.busy) null else state.draftProblem,
    )
    is FacultyQuestionnaireResult.PictureRefused -> state.copy(draftProblem = result.message)
    is FacultyQuestionnaireResult.PictureAsked -> state.copy(picturesAsked = state.picturesAsked + result.imageId)
    is FacultyQuestionnaireResult.PictureRead -> if (result.bytes == null) state else state.copy(pictures = state.pictures + (result.imageId to result.bytes))
}

/** After a reload the draft keeps what was typed but takes the pictures the server now has (one just sent or removed). */
private fun refreshedPictures(draft: FacultyQuestionnaireDraft, questionnaire: FacultyQuestionnaire): FacultyQuestionnaireDraft {
    val stored = questionnaire.items.firstOrNull { it.itemNo == draft.itemNo } ?: return draft
    fun altOf(typed: String, picture: FacultyQuestionnairePictureRef?) = if (picture == null) "" else typed.ifBlank { picture.alt }
    return draft.copy(
        image = stored.image, imageAlt = altOf(draft.imageAlt, stored.image),
        choices = draft.choices.mapIndexed { index, choice ->
            val storedImage = stored.choices.getOrNull(index)?.image
            choice.copy(image = storedImage, imageAlt = altOf(choice.imageAlt, storedImage))
        },
    )
}

class FacultyQuestionnaireStore(
    private val loadQuestionnaire: FacultyQuestionnaireLoad,
    private val saveItem: FacultyQuestionnaireSaveItem,
    private val attachPicture: FacultyQuestionnaireAttachPicture,
    private val removePicture: FacultyQuestionnaireRemovePicture,
    private val fetchPicture: FacultyQuestionnaireFetchPicture,
    scope: CoroutineScope,
) : MviStore<FacultyQuestionnaireState, FacultyQuestionnaireIntent, FacultyQuestionnaireResult, Nothing>(FacultyQuestionnaireState(), scope) {

    override fun reduce(state: FacultyQuestionnaireState, result: FacultyQuestionnaireResult) = reduceFacultyQuestionnaire(state, result)

    override fun onIntent(intent: FacultyQuestionnaireIntent) {
        when (intent) {
            FacultyQuestionnaireIntent.Start -> scope.launch { reload() }
            is FacultyQuestionnaireIntent.OpenItem -> openItem(intent.itemNo)
            is FacultyQuestionnaireIntent.ChangeDraft -> dispatch(FacultyQuestionnaireResult.DraftChanged(intent.draft))
            FacultyQuestionnaireIntent.Save -> save(thenOpen = null)
            FacultyQuestionnaireIntent.Close -> dispatch(FacultyQuestionnaireResult.DraftClosed)
            is FacultyQuestionnaireIntent.Move -> state.value.draft?.let { leaveFor(it.itemNo + intent.delta) }
            is FacultyQuestionnaireIntent.JumpTo -> leaveFor(intent.itemNo)
            is FacultyQuestionnaireIntent.AddPicture -> addPicture(intent.target, intent.picture)
            is FacultyQuestionnaireIntent.RemovePicture -> removePictureOf(intent.target)
            is FacultyQuestionnaireIntent.LoadPicture -> loadPicture(intent.imageId)
        }
    }

    private fun openItem(itemNo: Int) {
        val questionnaire = state.value.questionnaire ?: return
        if (itemNo !in 1..questionnaire.key.questions) return
        val item = questionnaire.items.firstOrNull { it.itemNo == itemNo } ?: facultyQuestionnaireBlankItem(itemNo, questionnaire.key.choices)
        dispatch(FacultyQuestionnaireResult.DraftOpened(facultyQuestionnaireDraftOf(item, questionnaire.key.choices)))
    }

    /** Moving to another item never loses typing: a changed item is saved first, and one that cannot be saved yet keeps the editor where it is with the reason. */
    private fun leaveFor(itemNo: Int) {
        val questionnaire = state.value.questionnaire ?: return
        val draft = state.value.draft
        if (itemNo !in 1..questionnaire.key.questions || state.value.saving) return
        val stored = draft?.let { open -> questionnaire.items.firstOrNull { it.itemNo == open.itemNo } ?: facultyQuestionnaireBlankItem(open.itemNo, questionnaire.key.choices) }
        if (draft == null || stored == null || !facultyQuestionnaireDraftChanged(draft, stored)) return openItem(itemNo)
        save(thenOpen = itemNo)
    }

    /** Saves the text, reads the questionnaire again, then closes the editor or opens [thenOpen]. A refusal keeps the editor open with the reason. */
    private fun save(thenOpen: Int?) {
        val draft = state.value.draft ?: return
        if (state.value.saving) return
        dispatch(FacultyQuestionnaireResult.Saving)
        scope.launch {
            when (val outcome = saveItem(draft)) {
                is SchoolOutcome.Success -> {
                    dispatch(FacultyQuestionnaireResult.Told("Saved item ${draft.itemNo}."))
                    reload(keepNotice = true)
                    if (thenOpen == null) dispatch(FacultyQuestionnaireResult.DraftClosed) else openItem(thenOpen)
                }
                is SchoolOutcome.Failure -> dispatch(FacultyQuestionnaireResult.SaveRefused(outcome.message))
            }
        }
    }

    private fun addPicture(target: FacultyQuestionnaireTarget, picture: FacultyQuestionnairePicture) {
        val draft = state.value.draft ?: return
        if (target in state.value.busyPictures) return
        val alt = when (target) {
            FacultyQuestionnaireTarget.Question -> draft.imageAlt
            is FacultyQuestionnaireTarget.Choice -> draft.choices.firstOrNull { it.position == target.position }?.imageAlt.orEmpty()
        }
        dispatch(FacultyQuestionnaireResult.PictureBusy(target, true))
        scope.launch {
            when (val outcome = attachPicture(draft.itemNo, target, picture, alt)) {
                is SchoolOutcome.Success -> {
                    reload(keepNotice = true)
                    // The bytes are already here, so the new thumbnail needs no download.
                    pictureOf(draft.itemNo, target)?.let { dispatch(FacultyQuestionnaireResult.PictureRead(it.id, picture.bytes)) }
                }
                is SchoolOutcome.Failure -> dispatch(FacultyQuestionnaireResult.PictureRefused(outcome.message))
            }
            dispatch(FacultyQuestionnaireResult.PictureBusy(target, false))
        }
    }

    private fun removePictureOf(target: FacultyQuestionnaireTarget) {
        val draft = state.value.draft ?: return
        if (target in state.value.busyPictures) return
        dispatch(FacultyQuestionnaireResult.PictureBusy(target, true))
        scope.launch {
            when (val outcome = removePicture(draft.itemNo, target)) {
                is SchoolOutcome.Success -> reload(keepNotice = true)
                is SchoolOutcome.Failure -> dispatch(FacultyQuestionnaireResult.PictureRefused(outcome.message))
            }
            dispatch(FacultyQuestionnaireResult.PictureBusy(target, false))
        }
    }

    private fun pictureOf(itemNo: Int, target: FacultyQuestionnaireTarget): FacultyQuestionnairePictureRef? {
        val item = state.value.questionnaire?.items?.firstOrNull { it.itemNo == itemNo } ?: return null
        return when (target) {
            FacultyQuestionnaireTarget.Question -> item.image
            is FacultyQuestionnaireTarget.Choice -> item.choices.firstOrNull { it.position == target.position }?.image
        }
    }

    private fun loadPicture(imageId: String) {
        if (imageId in state.value.picturesAsked) return
        dispatch(FacultyQuestionnaireResult.PictureAsked(imageId))
        scope.launch {
            val bytes = (fetchPicture(imageId) as? SchoolOutcome.Success)?.value
            dispatch(FacultyQuestionnaireResult.PictureRead(imageId, bytes))
        }
    }

    private suspend fun reload(keepNotice: Boolean = false) {
        val notice = state.value.notice
        when (val outcome = loadQuestionnaire()) {
            is SchoolOutcome.Success -> {
                dispatch(FacultyQuestionnaireResult.Loaded(outcome.value))
                if (keepNotice && notice != null) dispatch(FacultyQuestionnaireResult.Told(notice))
            }
            is SchoolOutcome.Failure -> dispatch(FacultyQuestionnaireResult.Failed(outcome.message))
        }
    }
}
