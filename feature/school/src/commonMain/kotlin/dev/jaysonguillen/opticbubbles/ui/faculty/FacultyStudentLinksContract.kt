package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Student links screen (the list) and for the two link dialogs that open from it.

/** The box that is open over the list, if any. */
sealed interface FacultyStudentLinksDialog {
    data class Scores(val picked: StudentLinksPicked) : FacultyStudentLinksDialog
    data class StudentLink(val picked: StudentLinksPicked) : FacultyStudentLinksDialog
    data class SubjectLink(val subject: SubjectRef) : FacultyStudentLinksDialog
}

data class FacultyStudentLinksState(
    val loading: Boolean = true,
    val subjects: List<SubjectResults>? = null,
    val search: String = "",
    /** Subject ids and class ids the person has opened. */
    val opened: Set<String> = emptySet(),
    val dialog: FacultyStudentLinksDialog? = null,
    val problem: String? = null,
) {
    val visible: List<StudentLinksVisibleSubject> get() = studentLinksVisible(subjects.orEmpty(), search, opened)
}

sealed interface FacultyStudentLinksIntent {
    data object Start : FacultyStudentLinksIntent
    data class Search(val text: String) : FacultyStudentLinksIntent
    data class ToggleSubject(val subjectId: String) : FacultyStudentLinksIntent
    data class ToggleClass(val classId: String) : FacultyStudentLinksIntent
    data class ViewScores(val picked: StudentLinksPicked) : FacultyStudentLinksIntent
    data class OpenStudentLink(val picked: StudentLinksPicked) : FacultyStudentLinksIntent
    data class OpenSubjectLink(val subject: SubjectRef) : FacultyStudentLinksIntent
    data object CloseDialog : FacultyStudentLinksIntent
}

sealed interface FacultyStudentLinksResult {
    data class Loaded(val subjects: List<SubjectResults>) : FacultyStudentLinksResult
    data class Failed(val message: String) : FacultyStudentLinksResult
    data class Searched(val text: String) : FacultyStudentLinksResult
    data class Toggled(val id: String) : FacultyStudentLinksResult
    data class DialogOpened(val dialog: FacultyStudentLinksDialog) : FacultyStudentLinksResult
    data object DialogClosed : FacultyStudentLinksResult
}

fun reduceFacultyStudentLinks(state: FacultyStudentLinksState, result: FacultyStudentLinksResult): FacultyStudentLinksState = when (result) {
    is FacultyStudentLinksResult.Loaded -> state.copy(loading = false, subjects = result.subjects, problem = null)
    is FacultyStudentLinksResult.Failed -> state.copy(loading = false, subjects = null, problem = result.message)
    is FacultyStudentLinksResult.Searched -> state.copy(search = result.text)
    is FacultyStudentLinksResult.Toggled -> state.copy(opened = if (result.id in state.opened) state.opened - result.id else state.opened + result.id)
    is FacultyStudentLinksResult.DialogOpened -> state.copy(dialog = result.dialog)
    FacultyStudentLinksResult.DialogClosed -> state.copy(dialog = null)
}

class FacultyStudentLinksStore(private val loadStudentResults: LoadStudentResults, scope: CoroutineScope) :
    MviStore<FacultyStudentLinksState, FacultyStudentLinksIntent, FacultyStudentLinksResult, Nothing>(FacultyStudentLinksState(), scope) {

    override fun reduce(state: FacultyStudentLinksState, result: FacultyStudentLinksResult) = reduceFacultyStudentLinks(state, result)

    override fun onIntent(intent: FacultyStudentLinksIntent) {
        when (intent) {
            FacultyStudentLinksIntent.Start -> scope.launch {
                when (val outcome = loadStudentResults()) {
                    is SchoolOutcome.Success -> dispatch(FacultyStudentLinksResult.Loaded(outcome.value))
                    is SchoolOutcome.Failure -> dispatch(FacultyStudentLinksResult.Failed(outcome.message))
                }
            }
            is FacultyStudentLinksIntent.Search -> dispatch(FacultyStudentLinksResult.Searched(intent.text))
            is FacultyStudentLinksIntent.ToggleSubject -> dispatch(FacultyStudentLinksResult.Toggled(intent.subjectId))
            is FacultyStudentLinksIntent.ToggleClass -> dispatch(FacultyStudentLinksResult.Toggled(intent.classId))
            is FacultyStudentLinksIntent.ViewScores -> dispatch(FacultyStudentLinksResult.DialogOpened(FacultyStudentLinksDialog.Scores(intent.picked)))
            is FacultyStudentLinksIntent.OpenStudentLink -> dispatch(FacultyStudentLinksResult.DialogOpened(FacultyStudentLinksDialog.StudentLink(intent.picked)))
            is FacultyStudentLinksIntent.OpenSubjectLink -> dispatch(FacultyStudentLinksResult.DialogOpened(FacultyStudentLinksDialog.SubjectLink(intent.subject)))
            FacultyStudentLinksIntent.CloseDialog -> dispatch(FacultyStudentLinksResult.DialogClosed)
        }
    }
}

// ---- The link dialogs ------------------------------------------------------------------------------------------------------

data class FacultyStudentLinkDialogState(
    /** What the link is now; null until the server has answered (the dialog says "Checking…"). */
    val view: StudentLinkView? = null,
    val working: Boolean = false,
    val message: String? = null,
    val problem: String? = null,
)

sealed interface FacultyStudentLinkDialogIntent {
    data object Start : FacultyStudentLinkDialogIntent
    data object Copy : FacultyStudentLinkDialogIntent
    data object CopyPin : FacultyStudentLinkDialogIntent
    data object TakeBack : FacultyStudentLinkDialogIntent
}

sealed interface FacultyStudentLinkDialogResult {
    data class Loaded(val view: StudentLinkView) : FacultyStudentLinkDialogResult
    /** The status could not be read: the dialog goes back to "Checking…" and says why. */
    data class StatusFailed(val message: String) : FacultyStudentLinkDialogResult
    data object Working : FacultyStudentLinkDialogResult
    data class Done(val message: String) : FacultyStudentLinkDialogResult
    data class Failed(val message: String) : FacultyStudentLinkDialogResult
    data class Said(val message: String) : FacultyStudentLinkDialogResult
}

/** One-off: put this text on the clipboard (the clipboard belongs to the UI). */
sealed interface FacultyStudentLinkDialogEffect {
    data class CopyToClipboard(val text: String) : FacultyStudentLinkDialogEffect
}

fun reduceFacultyStudentLinkDialog(state: FacultyStudentLinkDialogState, result: FacultyStudentLinkDialogResult): FacultyStudentLinkDialogState = when (result) {
    is FacultyStudentLinkDialogResult.Loaded -> state.copy(view = result.view, working = false, problem = null)
    is FacultyStudentLinkDialogResult.StatusFailed -> state.copy(view = null, working = false, problem = result.message)
    FacultyStudentLinkDialogResult.Working -> state.copy(working = true, message = null)
    is FacultyStudentLinkDialogResult.Done -> state.copy(working = false, message = result.message, problem = null)
    is FacultyStudentLinkDialogResult.Failed -> state.copy(working = false, problem = result.message)
    is FacultyStudentLinkDialogResult.Said -> state.copy(message = result.message)
}

class FacultyStudentLinkDialogStore(
    private val loadStatus: LoadStudentLinkStatus,
    private val copyLink: CopyStudentLink,
    private val takeBackLink: TakeBackStudentLink,
    scope: CoroutineScope,
) : MviStore<FacultyStudentLinkDialogState, FacultyStudentLinkDialogIntent, FacultyStudentLinkDialogResult, FacultyStudentLinkDialogEffect>(FacultyStudentLinkDialogState(), scope) {

    override fun reduce(state: FacultyStudentLinkDialogState, result: FacultyStudentLinkDialogResult) = reduceFacultyStudentLinkDialog(state, result)

    override fun onIntent(intent: FacultyStudentLinkDialogIntent) {
        when (intent) {
            FacultyStudentLinkDialogIntent.Start -> scope.launch { reload() }
            FacultyStudentLinkDialogIntent.Copy -> {
                if (state.value.working) return
                dispatch(FacultyStudentLinkDialogResult.Working)
                scope.launch {
                    when (val outcome = copyLink()) {
                        is SchoolOutcome.Success -> {
                            send(FacultyStudentLinkDialogEffect.CopyToClipboard(outcome.value.url))
                            dispatch(FacultyStudentLinkDialogResult.Done(if (outcome.value.madeNew) "New link made and copied." else "Copied."))
                            if (outcome.value.madeNew) reload()
                        }
                        is SchoolOutcome.Failure -> dispatch(FacultyStudentLinkDialogResult.Failed(outcome.message))
                    }
                }
            }
            FacultyStudentLinkDialogIntent.CopyPin -> state.value.view?.pin?.let { pin ->
                send(FacultyStudentLinkDialogEffect.CopyToClipboard(pin))
                dispatch(FacultyStudentLinkDialogResult.Said("PIN copied."))
            }
            FacultyStudentLinkDialogIntent.TakeBack -> {
                if (state.value.working) return
                dispatch(FacultyStudentLinkDialogResult.Working)
                scope.launch {
                    when (val outcome = takeBackLink()) {
                        is SchoolOutcome.Success -> reload()
                        is SchoolOutcome.Failure -> dispatch(FacultyStudentLinkDialogResult.Failed(outcome.message))
                    }
                }
            }
        }
    }

    private suspend fun reload() {
        when (val outcome = loadStatus()) {
            is SchoolOutcome.Success -> dispatch(FacultyStudentLinkDialogResult.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(FacultyStudentLinkDialogResult.StatusFailed(outcome.message))
        }
    }
}
