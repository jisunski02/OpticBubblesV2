package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Student links screen (the list) and for the two link dialogs that open from it.

/** The box that is open over the list, if any. */
sealed interface StudentLinksDialog {
    data class Scores(val picked: StudentLinksPicked) : StudentLinksDialog
    data class StudentLink(val picked: StudentLinksPicked) : StudentLinksDialog
    data class SubjectLink(val subject: SubjectRef) : StudentLinksDialog
}

data class StudentLinksState(
    val loading: Boolean = true,
    val subjects: List<SubjectResults>? = null,
    val search: String = "",
    /** Subject ids and class ids the person has opened. */
    val opened: Set<String> = emptySet(),
    val dialog: StudentLinksDialog? = null,
    val problem: String? = null,
) {
    val visible: List<StudentLinksVisibleSubject> get() = studentLinksVisible(subjects.orEmpty(), search, opened)
}

sealed interface StudentLinksIntent {
    data object Start : StudentLinksIntent
    data class Search(val text: String) : StudentLinksIntent
    data class ToggleSubject(val subjectId: String) : StudentLinksIntent
    data class ToggleClass(val classId: String) : StudentLinksIntent
    data class ViewScores(val picked: StudentLinksPicked) : StudentLinksIntent
    data class OpenStudentLink(val picked: StudentLinksPicked) : StudentLinksIntent
    data class OpenSubjectLink(val subject: SubjectRef) : StudentLinksIntent
    data object CloseDialog : StudentLinksIntent
}

sealed interface StudentLinksResult {
    data class Loaded(val subjects: List<SubjectResults>) : StudentLinksResult
    data class Failed(val message: String) : StudentLinksResult
    data class Searched(val text: String) : StudentLinksResult
    data class Toggled(val id: String) : StudentLinksResult
    data class DialogOpened(val dialog: StudentLinksDialog) : StudentLinksResult
    data object DialogClosed : StudentLinksResult
}

fun reduceStudentLinks(state: StudentLinksState, result: StudentLinksResult): StudentLinksState = when (result) {
    is StudentLinksResult.Loaded -> state.copy(loading = false, subjects = result.subjects, problem = null)
    is StudentLinksResult.Failed -> state.copy(loading = false, subjects = null, problem = result.message)
    is StudentLinksResult.Searched -> state.copy(search = result.text)
    is StudentLinksResult.Toggled -> state.copy(opened = if (result.id in state.opened) state.opened - result.id else state.opened + result.id)
    is StudentLinksResult.DialogOpened -> state.copy(dialog = result.dialog)
    StudentLinksResult.DialogClosed -> state.copy(dialog = null)
}

class StudentLinksStore(private val loadStudentResults: LoadStudentResults, scope: CoroutineScope) :
    MviStore<StudentLinksState, StudentLinksIntent, StudentLinksResult, Nothing>(StudentLinksState(), scope) {

    override fun reduce(state: StudentLinksState, result: StudentLinksResult) = reduceStudentLinks(state, result)

    override fun onIntent(intent: StudentLinksIntent) {
        when (intent) {
            StudentLinksIntent.Start -> scope.launch {
                when (val outcome = loadStudentResults()) {
                    is SchoolOutcome.Success -> dispatch(StudentLinksResult.Loaded(outcome.value))
                    is SchoolOutcome.Failure -> dispatch(StudentLinksResult.Failed(outcome.message))
                }
            }
            is StudentLinksIntent.Search -> dispatch(StudentLinksResult.Searched(intent.text))
            is StudentLinksIntent.ToggleSubject -> dispatch(StudentLinksResult.Toggled(intent.subjectId))
            is StudentLinksIntent.ToggleClass -> dispatch(StudentLinksResult.Toggled(intent.classId))
            is StudentLinksIntent.ViewScores -> dispatch(StudentLinksResult.DialogOpened(StudentLinksDialog.Scores(intent.picked)))
            is StudentLinksIntent.OpenStudentLink -> dispatch(StudentLinksResult.DialogOpened(StudentLinksDialog.StudentLink(intent.picked)))
            is StudentLinksIntent.OpenSubjectLink -> dispatch(StudentLinksResult.DialogOpened(StudentLinksDialog.SubjectLink(intent.subject)))
            StudentLinksIntent.CloseDialog -> dispatch(StudentLinksResult.DialogClosed)
        }
    }
}

// ---- The link dialogs ------------------------------------------------------------------------------------------------------

data class StudentLinkDialogState(
    /** What the link is now; null until the server has answered (the dialog says "Checking…"). */
    val view: StudentLinkView? = null,
    val working: Boolean = false,
    val message: String? = null,
    val problem: String? = null,
)

sealed interface StudentLinkDialogIntent {
    data object Start : StudentLinkDialogIntent
    data object Copy : StudentLinkDialogIntent
    data object CopyPin : StudentLinkDialogIntent
    data object TakeBack : StudentLinkDialogIntent
}

sealed interface StudentLinkDialogResult {
    data class Loaded(val view: StudentLinkView) : StudentLinkDialogResult
    /** The status could not be read: the dialog goes back to "Checking…" and says why. */
    data class StatusFailed(val message: String) : StudentLinkDialogResult
    data object Working : StudentLinkDialogResult
    data class Done(val message: String) : StudentLinkDialogResult
    data class Failed(val message: String) : StudentLinkDialogResult
    data class Said(val message: String) : StudentLinkDialogResult
}

/** One-off: put this text on the clipboard (the clipboard belongs to the UI). */
sealed interface StudentLinkDialogEffect {
    data class CopyToClipboard(val text: String) : StudentLinkDialogEffect
}

fun reduceStudentLinkDialog(state: StudentLinkDialogState, result: StudentLinkDialogResult): StudentLinkDialogState = when (result) {
    is StudentLinkDialogResult.Loaded -> state.copy(view = result.view, working = false, problem = null)
    is StudentLinkDialogResult.StatusFailed -> state.copy(view = null, working = false, problem = result.message)
    StudentLinkDialogResult.Working -> state.copy(working = true, message = null)
    is StudentLinkDialogResult.Done -> state.copy(working = false, message = result.message, problem = null)
    is StudentLinkDialogResult.Failed -> state.copy(working = false, problem = result.message)
    is StudentLinkDialogResult.Said -> state.copy(message = result.message)
}

class StudentLinkDialogStore(
    private val loadStatus: LoadStudentLinkStatus,
    private val copyLink: CopyStudentLink,
    private val takeBackLink: TakeBackStudentLink,
    scope: CoroutineScope,
) : MviStore<StudentLinkDialogState, StudentLinkDialogIntent, StudentLinkDialogResult, StudentLinkDialogEffect>(StudentLinkDialogState(), scope) {

    override fun reduce(state: StudentLinkDialogState, result: StudentLinkDialogResult) = reduceStudentLinkDialog(state, result)

    override fun onIntent(intent: StudentLinkDialogIntent) {
        when (intent) {
            StudentLinkDialogIntent.Start -> scope.launch { reload() }
            StudentLinkDialogIntent.Copy -> {
                if (state.value.working) return
                dispatch(StudentLinkDialogResult.Working)
                scope.launch {
                    when (val outcome = copyLink()) {
                        is SchoolOutcome.Success -> {
                            send(StudentLinkDialogEffect.CopyToClipboard(outcome.value.url))
                            dispatch(StudentLinkDialogResult.Done(if (outcome.value.madeNew) "New link made and copied." else "Copied."))
                            if (outcome.value.madeNew) reload()
                        }
                        is SchoolOutcome.Failure -> dispatch(StudentLinkDialogResult.Failed(outcome.message))
                    }
                }
            }
            StudentLinkDialogIntent.CopyPin -> state.value.view?.pin?.let { pin ->
                send(StudentLinkDialogEffect.CopyToClipboard(pin))
                dispatch(StudentLinkDialogResult.Said("PIN copied."))
            }
            StudentLinkDialogIntent.TakeBack -> {
                if (state.value.working) return
                dispatch(StudentLinkDialogResult.Working)
                scope.launch {
                    when (val outcome = takeBackLink()) {
                        is SchoolOutcome.Success -> reload()
                        is SchoolOutcome.Failure -> dispatch(StudentLinkDialogResult.Failed(outcome.message))
                    }
                }
            }
        }
    }

    private suspend fun reload() {
        when (val outcome = loadStatus()) {
            is SchoolOutcome.Success -> dispatch(StudentLinkDialogResult.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(StudentLinkDialogResult.StatusFailed(outcome.message))
        }
    }
}
