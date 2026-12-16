package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the teacher's online assessments: one State, the Intents a person gives, the Results the use cases lead to, the pure reducer and the Store.

/** The "New assessment" box: what is filled in so far, and what the school offered to choose from. [keys] is null until the chosen subject's keys have been read. */
data class FacultyAssessmentsNew(
    val draft: FacultyAssessmentsDraft = FacultyAssessmentsDraft(),
    val setup: FacultyAssessmentsSetup? = null,
    val keys: List<ReadyKey>? = null,
    val problem: String? = null,
    /** Set once the batch has run: the box then shows one row per class instead of the form. */
    val results: List<FacultyAssessmentsBatchRow>? = null,
) {
    /** The ticked classes of the chosen subject that can be made, in the order the picker shows them. */
    fun chosenClasses(blocked: Set<String>): List<ClassEntry> =
        setup?.classesOf(draft.subjectId).orEmpty().filter { it.id in draft.classIds && it.id !in blocked }

    val keyName: String? get() = keys?.firstOrNull { it.id == draft.keyId }?.name

    /** The first thing keeping Create off, or null when it can be pressed. */
    val blocker: String? get() = facultyAssessmentsProblem(draft, keyName)
}

/** The link just made, shown with the instruction students need. */
data class FacultyAssessmentsLinkView(val title: String, val url: String)

data class FacultyAssessmentsState(
    val loading: Boolean = true,
    val items: List<FacultyAssessmentsItem>? = null,
    val filter: FacultyAssessmentsFilter = FacultyAssessmentsFilter.All,
    /** What is on its way to the school: an assessment's id, or [CREATING]. Its buttons wait. */
    val working: String? = null,
    val message: String? = null,
    val problem: String? = null,
    val newAssessment: FacultyAssessmentsNew? = null,
    val linkView: FacultyAssessmentsLinkView? = null,
    /** How much of each key's questionnaire is written, by key id: what the draft cards and the box show. A key not read yet has no entry. */
    val progress: Map<String, FacultyAssessmentsProgress> = emptyMap(),
) {
    val visible: List<FacultyAssessmentsItem> get() = items.orEmpty().under(filter)

    /** Classes of the box's chosen key that already have a draft or open assessment, from the loaded list. */
    val blockedClassIds: Set<String> get() = facultyAssessmentsBlockedClasses(items.orEmpty(), newAssessment?.draft?.keyId)

    companion object {
        const val CREATING = "create"
    }
}

sealed interface FacultyAssessmentsIntent {
    data object Start : FacultyAssessmentsIntent
    data class PickFilter(val filter: FacultyAssessmentsFilter) : FacultyAssessmentsIntent
    data object OpenNew : FacultyAssessmentsIntent
    data object CancelNew : FacultyAssessmentsIntent
    data class PickSubject(val subjectId: String) : FacultyAssessmentsIntent
    /** Ticks or unticks one class. */
    data class ToggleClass(val classId: String) : FacultyAssessmentsIntent
    /** The "All classes" switch. */
    data object ToggleAllClasses : FacultyAssessmentsIntent
    data class SetOpenNow(val openNow: Boolean) : FacultyAssessmentsIntent
    /** Separate rooms or one shared room, once two or more classes are ticked. */
    data class PickRoomMode(val roomMode: FacultyAssessmentsRoomMode) : FacultyAssessmentsIntent
    data class PickKey(val keyId: String) : FacultyAssessmentsIntent
    data class SetTitle(val title: String) : FacultyAssessmentsIntent
    data class SetMinutes(val minutes: Int) : FacultyAssessmentsIntent
    /** One five-minute step: +1 up, -1 down. */
    data class StepMinutes(val direction: Int) : FacultyAssessmentsIntent
    data class PickStartMode(val startMode: String) : FacultyAssessmentsIntent
    data class PickGiveBack(val minutes: Int) : FacultyAssessmentsIntent
    data class SetShuffle(val shuffle: Boolean) : FacultyAssessmentsIntent
    data object Create : FacultyAssessmentsIntent
    /** Open it for students and show the link. */
    data class OpenForStudents(val assessmentId: String) : FacultyAssessmentsIntent
    /** Ask the school for an open assessment's link and show it. */
    data class ShowLink(val assessmentId: String) : FacultyAssessmentsIntent
    data object CloseLink : FacultyAssessmentsIntent
    data class CloseAssessment(val assessmentId: String) : FacultyAssessmentsIntent
    data class Delete(val assessmentId: String) : FacultyAssessmentsIntent
}

sealed interface FacultyAssessmentsUpdate {
    data class Loaded(val items: List<FacultyAssessmentsItem>) : FacultyAssessmentsUpdate
    data class Failed(val message: String) : FacultyAssessmentsUpdate
    data class Filtered(val filter: FacultyAssessmentsFilter) : FacultyAssessmentsUpdate
    data class Working(val key: String) : FacultyAssessmentsUpdate
    data class ProgressRead(val progress: List<FacultyAssessmentsProgress>) : FacultyAssessmentsUpdate
    data object NewOpened : FacultyAssessmentsUpdate
    data object NewCancelled : FacultyAssessmentsUpdate
    data class SetupLoaded(val setup: FacultyAssessmentsSetup) : FacultyAssessmentsUpdate
    data class NewFailed(val message: String) : FacultyAssessmentsUpdate
    data class SubjectPicked(val subjectId: String) : FacultyAssessmentsUpdate
    data class ClassToggled(val classId: String) : FacultyAssessmentsUpdate
    data object AllClassesToggled : FacultyAssessmentsUpdate
    data class KeysLoaded(val subjectId: String, val keys: List<ReadyKey>) : FacultyAssessmentsUpdate
    data class KeyPicked(val keyId: String) : FacultyAssessmentsUpdate
    data class DraftChanged(val draft: FacultyAssessmentsDraft) : FacultyAssessmentsUpdate
    data class BatchFinished(val rows: List<FacultyAssessmentsBatchRow>) : FacultyAssessmentsUpdate
    data class LinkShown(val view: FacultyAssessmentsLinkView) : FacultyAssessmentsUpdate
    data object LinkClosed : FacultyAssessmentsUpdate
    data class Done(val message: String) : FacultyAssessmentsUpdate
}

fun reduceFacultyAssessments(state: FacultyAssessmentsState, result: FacultyAssessmentsUpdate): FacultyAssessmentsState = when (result) {
    is FacultyAssessmentsUpdate.Loaded -> state.copy(loading = false, items = result.items, problem = null)
    // A failure keeps what is on screen: the list stays, the box stays, only the line changes.
    is FacultyAssessmentsUpdate.Failed -> state.copy(loading = false, working = null, problem = result.message)
    is FacultyAssessmentsUpdate.Filtered -> state.copy(filter = result.filter)
    is FacultyAssessmentsUpdate.Working -> state.copy(working = result.key, message = null, problem = null)
    is FacultyAssessmentsUpdate.ProgressRead -> state.copy(progress = state.progress + result.progress.associateBy { it.keyId })
    FacultyAssessmentsUpdate.NewOpened -> state.copy(newAssessment = FacultyAssessmentsNew(), message = null, problem = null)
    FacultyAssessmentsUpdate.NewCancelled -> state.copy(newAssessment = null, working = null)
    is FacultyAssessmentsUpdate.SetupLoaded -> state.copy(newAssessment = state.newAssessment?.copy(setup = result.setup))
    is FacultyAssessmentsUpdate.NewFailed -> state.copy(working = null, newAssessment = state.newAssessment?.copy(problem = result.message))
    // Choosing another subject throws away the classes and key chosen under the old one; a subject with exactly one class has it ticked already.
    is FacultyAssessmentsUpdate.SubjectPicked -> state.copy(
        newAssessment = state.newAssessment?.let { box ->
            val onlyClass = box.setup?.classesOf(result.subjectId)?.singleOrNull()
            box.copy(draft = box.draft.copy(subjectId = result.subjectId, classIds = setOfNotNull(onlyClass?.id), keyId = null), keys = null, problem = null)
        },
    )
    is FacultyAssessmentsUpdate.ClassToggled -> state.copy(
        newAssessment = state.newAssessment?.let { box ->
            box.copy(draft = box.draft.copy(classIds = facultyAssessmentsToggleClass(box.draft.classIds, result.classId, state.blockedClassIds)), problem = null)
        },
    )
    is FacultyAssessmentsUpdate.AllClassesToggled -> state.copy(
        newAssessment = state.newAssessment?.let { box ->
            val classIds = box.setup?.classesOf(box.draft.subjectId).orEmpty().map { it.id }
            box.copy(draft = box.draft.copy(classIds = facultyAssessmentsToggleAll(classIds, box.draft.classIds, state.blockedClassIds)), problem = null)
        },
    )
    is FacultyAssessmentsUpdate.KeysLoaded ->
        if (state.newAssessment?.draft?.subjectId != result.subjectId) state else state.copy(newAssessment = state.newAssessment?.copy(keys = result.keys))
    // Another key may already have a draft or open assessment in some ticked class: those are unticked so a blocked class is never made.
    is FacultyAssessmentsUpdate.KeyPicked -> state.copy(
        newAssessment = state.newAssessment?.let { box ->
            val blocked = facultyAssessmentsBlockedClasses(state.items.orEmpty(), result.keyId)
            box.copy(draft = box.draft.copy(keyId = result.keyId, classIds = box.draft.classIds - blocked), problem = null)
        },
    )
    is FacultyAssessmentsUpdate.DraftChanged -> state.copy(newAssessment = state.newAssessment?.copy(draft = result.draft, problem = null))
    // Drafts that all went through close the box with a line; anything else (links to hand out, or a class that failed) stays in the box as the result list.
    is FacultyAssessmentsUpdate.BatchFinished -> {
        val openNow = state.newAssessment?.draft?.openNow ?: false
        val allDrafted = !openNow && result.rows.all { it.assessmentId != null && it.problem == null }
        if (allDrafted) state.copy(
            working = null, newAssessment = null, problem = null,
            message = if (result.rows.size == 1) "\"${result.rows.single().title}\" is ready as a draft." else "${result.rows.size} drafts are ready.",
        ) else state.copy(working = null, problem = null, newAssessment = state.newAssessment?.copy(results = result.rows, problem = null))
    }
    is FacultyAssessmentsUpdate.LinkShown -> state.copy(working = null, linkView = result.view, problem = null)
    FacultyAssessmentsUpdate.LinkClosed -> state.copy(linkView = null)
    is FacultyAssessmentsUpdate.Done -> state.copy(working = null, problem = null, message = result.message)
}

class FacultyAssessmentsStore(
    private val loadAssessments: LoadFacultyAssessments,
    private val loadSetup: LoadFacultyAssessmentsSetup,
    private val loadKeys: LoadFacultyAssessmentsKeys,
    private val loadProgress: LoadFacultyAssessmentsProgress,
    private val createAssessments: CreateFacultyAssessments,
    private val openAssessment: OpenFacultyAssessment,
    private val showLink: ShowFacultyAssessmentLink,
    private val closeAssessment: CloseFacultyAssessment,
    private val deleteAssessment: DeleteFacultyAssessment,
    scope: CoroutineScope,
) : MviStore<FacultyAssessmentsState, FacultyAssessmentsIntent, FacultyAssessmentsUpdate, Nothing>(FacultyAssessmentsState(), scope) {

    override fun reduce(state: FacultyAssessmentsState, result: FacultyAssessmentsUpdate) = reduceFacultyAssessments(state, result)

    override fun onIntent(intent: FacultyAssessmentsIntent) {
        when (intent) {
            FacultyAssessmentsIntent.Start -> scope.launch {
                reload()
                // Coming back from writing the questionnaire: the box that was left open shows the new count.
                state.value.newAssessment?.draft?.keyId?.let { keyId -> readProgress(listOf(keyId)) }
            }
            is FacultyAssessmentsIntent.PickFilter -> dispatch(FacultyAssessmentsUpdate.Filtered(intent.filter))
            FacultyAssessmentsIntent.OpenNew -> {
                dispatch(FacultyAssessmentsUpdate.NewOpened)
                scope.launch {
                    when (val outcome = loadSetup()) {
                        is SchoolOutcome.Success -> dispatch(FacultyAssessmentsUpdate.SetupLoaded(outcome.value))
                        is SchoolOutcome.Failure -> dispatch(FacultyAssessmentsUpdate.NewFailed(outcome.message))
                    }
                }
            }
            FacultyAssessmentsIntent.CancelNew -> dispatch(FacultyAssessmentsUpdate.NewCancelled)
            is FacultyAssessmentsIntent.PickSubject -> {
                dispatch(FacultyAssessmentsUpdate.SubjectPicked(intent.subjectId))
                scope.launch {
                    when (val outcome = loadKeys(intent.subjectId)) {
                        is SchoolOutcome.Success -> dispatch(FacultyAssessmentsUpdate.KeysLoaded(intent.subjectId, outcome.value))
                        is SchoolOutcome.Failure -> dispatch(FacultyAssessmentsUpdate.NewFailed(outcome.message))
                    }
                }
            }
            is FacultyAssessmentsIntent.ToggleClass -> dispatch(FacultyAssessmentsUpdate.ClassToggled(intent.classId))
            FacultyAssessmentsIntent.ToggleAllClasses -> dispatch(FacultyAssessmentsUpdate.AllClassesToggled)
            is FacultyAssessmentsIntent.SetOpenNow -> changeDraft { it.copy(openNow = intent.openNow) }
            is FacultyAssessmentsIntent.PickRoomMode -> changeDraft { it.copy(roomMode = intent.roomMode) }
            is FacultyAssessmentsIntent.PickKey -> {
                dispatch(FacultyAssessmentsUpdate.KeyPicked(intent.keyId))
                scope.launch { readProgress(listOf(intent.keyId)) }
            }
            is FacultyAssessmentsIntent.SetTitle -> changeDraft { it.copy(title = intent.title.take(120)) }
            is FacultyAssessmentsIntent.SetMinutes -> changeDraft { it.copy(minutes = facultyAssessmentsClampMinutes(intent.minutes)) }
            is FacultyAssessmentsIntent.StepMinutes -> changeDraft { it.copy(minutes = facultyAssessmentsStepMinutes(it.minutes, intent.direction)) }
            is FacultyAssessmentsIntent.PickStartMode -> changeDraft { it.copy(startMode = intent.startMode) }
            is FacultyAssessmentsIntent.PickGiveBack -> changeDraft { it.copy(giveBackMinutes = intent.minutes) }
            is FacultyAssessmentsIntent.SetShuffle -> changeDraft { it.copy(shuffleChoices = intent.shuffle) }
            FacultyAssessmentsIntent.Create -> {
                val box = state.value.newAssessment ?: return
                if (state.value.working != null) return
                box.blocker?.let { problem -> dispatch(FacultyAssessmentsUpdate.NewFailed(problem)); return }
                // Blocked classes are left out even if one slipped into the ticks (the list may have changed since).
                val classes = box.chosenClasses(state.value.blockedClassIds)
                if (classes.isEmpty()) { dispatch(FacultyAssessmentsUpdate.NewFailed("Choose at least one class.")); return }
                dispatch(FacultyAssessmentsUpdate.Working(FacultyAssessmentsState.CREATING))
                scope.launch {
                    when (val outcome = createAssessments(box.draft, box.keyName.orEmpty(), classes)) {
                        is SchoolOutcome.Success -> {
                            val onlyRow = outcome.value.singleOrNull()
                            // One class that could not be made keeps the form open with the reason, as a single assessment always did.
                            if (onlyRow != null && onlyRow.assessmentId == null) dispatch(FacultyAssessmentsUpdate.NewFailed(onlyRow.problem.orEmpty()))
                            else dispatch(FacultyAssessmentsUpdate.BatchFinished(outcome.value))
                            reload()
                        }
                        is SchoolOutcome.Failure -> dispatch(FacultyAssessmentsUpdate.NewFailed(outcome.message))
                    }
                }
            }
            is FacultyAssessmentsIntent.OpenForStudents -> act(intent.assessmentId) {
                when (val outcome = openAssessment(intent.assessmentId)) {
                    is SchoolOutcome.Success -> { dispatch(FacultyAssessmentsUpdate.LinkShown(FacultyAssessmentsLinkView(titleOf(intent.assessmentId), outcome.value))); reload() }
                    is SchoolOutcome.Failure -> dispatch(FacultyAssessmentsUpdate.Failed(outcome.message))
                }
            }
            is FacultyAssessmentsIntent.ShowLink -> act(intent.assessmentId) {
                when (val outcome = showLink(intent.assessmentId)) {
                    is SchoolOutcome.Success -> dispatch(FacultyAssessmentsUpdate.LinkShown(FacultyAssessmentsLinkView(titleOf(intent.assessmentId), outcome.value)))
                    is SchoolOutcome.Failure -> dispatch(FacultyAssessmentsUpdate.Failed(outcome.message))
                }
            }
            FacultyAssessmentsIntent.CloseLink -> dispatch(FacultyAssessmentsUpdate.LinkClosed)
            is FacultyAssessmentsIntent.CloseAssessment -> act(intent.assessmentId) {
                when (val outcome = closeAssessment(intent.assessmentId)) {
                    is SchoolOutcome.Success -> { dispatch(FacultyAssessmentsUpdate.Done("Closed. Students can no longer answer.")); reload() }
                    is SchoolOutcome.Failure -> dispatch(FacultyAssessmentsUpdate.Failed(outcome.message))
                }
            }
            is FacultyAssessmentsIntent.Delete -> act(intent.assessmentId) {
                when (val outcome = deleteAssessment(intent.assessmentId)) {
                    is SchoolOutcome.Success -> { dispatch(FacultyAssessmentsUpdate.Done("Deleted.")); reload() }
                    is SchoolOutcome.Failure -> dispatch(FacultyAssessmentsUpdate.Failed(outcome.message))
                }
            }
        }
    }

    /** One action at a time: a second tap while the first is on its way is ignored. */
    private fun act(key: String, work: suspend () -> Unit) {
        if (state.value.working != null) return
        dispatch(FacultyAssessmentsUpdate.Working(key))
        scope.launch { work() }
    }

    private fun changeDraft(change: (FacultyAssessmentsDraft) -> FacultyAssessmentsDraft) {
        val box = state.value.newAssessment ?: return
        dispatch(FacultyAssessmentsUpdate.DraftChanged(change(box.draft)))
    }

    private fun titleOf(assessmentId: String): String = state.value.items.orEmpty().firstOrNull { it.id == assessmentId }?.title.orEmpty()

    /** Reads the list, then how much of each draft's questionnaire is written so a card can say why it cannot be opened yet. */
    private suspend fun reload() {
        when (val outcome = loadAssessments()) {
            is SchoolOutcome.Success -> {
                dispatch(FacultyAssessmentsUpdate.Loaded(outcome.value))
                readProgress(outcome.value.filter { it.status == FacultyAssessmentsStatus.DRAFT }.map { it.key.id }.distinct())
            }
            is SchoolOutcome.Failure -> dispatch(FacultyAssessmentsUpdate.Failed(outcome.message))
        }
    }

    /** A key whose questionnaire cannot be read is left out: its button stays enabled and the school decides when it is pressed. */
    private suspend fun readProgress(keyIds: List<String>) {
        val read = keyIds.mapNotNull { keyId -> (loadProgress(keyId) as? SchoolOutcome.Success)?.value }
        if (read.isNotEmpty()) dispatch(FacultyAssessmentsUpdate.ProgressRead(read))
    }
}
