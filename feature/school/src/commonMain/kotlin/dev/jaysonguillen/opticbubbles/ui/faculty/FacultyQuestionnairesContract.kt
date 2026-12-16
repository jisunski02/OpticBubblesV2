package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

// MVI for the questionnaire library: one State, the Intents a person gives, the Results, the pure reducer and the Store.

data class FacultyQuestionnairesState(
    val loading: Boolean = true,
    val subjects: List<SubjectRef> = emptyList(),
    /** Every usable answer key with what has been read of its questionnaire so far. */
    val keys: List<FacultyQuestionnairesKey> = emptyList(),
    val loaded: Boolean = false,
    val filter: FacultyQuestionnairesFilter = FacultyQuestionnairesFilter.All,
    val search: String = "",
    /** Subject ids the teacher has folded away. A search shows every match whatever is folded. */
    val collapsed: Set<String> = emptySet(),
    val problem: String? = null,
) {
    val counts: FacultyQuestionnairesCounts get() = facultyQuestionnairesCounts(keys)
    val groups: List<FacultyQuestionnairesGroup> get() = facultyQuestionnairesGroups(subjects, keys, filter, search)

    fun isOpen(subjectId: String): Boolean = search.isNotBlank() || subjectId !in collapsed
}

sealed interface FacultyQuestionnairesIntent {
    data object Start : FacultyQuestionnairesIntent
    data class PickFilter(val filter: FacultyQuestionnairesFilter) : FacultyQuestionnairesIntent
    data class Search(val text: String) : FacultyQuestionnairesIntent
    data class ToggleSubject(val subjectId: String) : FacultyQuestionnairesIntent
    /** Read one key's questionnaire again after it could not be read. */
    data class Retry(val keyId: String) : FacultyQuestionnairesIntent
}

sealed interface FacultyQuestionnairesResult {
    data class Loaded(val library: FacultyQuestionnairesLibrary) : FacultyQuestionnairesResult
    data class Failed(val message: String) : FacultyQuestionnairesResult
    data class ProgressRead(val progress: FacultyAssessmentsProgress) : FacultyQuestionnairesResult
    data class Unreadable(val keyId: String) : FacultyQuestionnairesResult
    data class Filtered(val filter: FacultyQuestionnairesFilter) : FacultyQuestionnairesResult
    data class Searched(val text: String) : FacultyQuestionnairesResult
    data class Toggled(val subjectId: String) : FacultyQuestionnairesResult
}

fun reduceFacultyQuestionnaires(state: FacultyQuestionnairesState, result: FacultyQuestionnairesResult): FacultyQuestionnairesState = when (result) {
    // A refresh keeps what was already read of each key, so the counts do not blink while they are read again.
    is FacultyQuestionnairesResult.Loaded -> {
        val before = state.keys.associateBy { it.id }
        state.copy(
            loading = false, loaded = true, problem = null, subjects = result.library.subjects,
            keys = result.library.keys.map { key -> before[key.id]?.let { old -> key.copy(progress = old.progress, unreadable = old.unreadable) } ?: key },
        )
    }
    // A failure keeps the list on screen and only changes the line.
    is FacultyQuestionnairesResult.Failed -> state.copy(loading = false, problem = result.message)
    is FacultyQuestionnairesResult.ProgressRead -> state.copy(keys = state.keys.map { key -> if (key.id == result.progress.keyId) key.copy(progress = result.progress, unreadable = false) else key })
    is FacultyQuestionnairesResult.Unreadable -> state.copy(keys = state.keys.map { key -> if (key.id == result.keyId) key.copy(unreadable = true) else key })
    is FacultyQuestionnairesResult.Filtered -> state.copy(filter = result.filter)
    is FacultyQuestionnairesResult.Searched -> state.copy(search = result.text)
    is FacultyQuestionnairesResult.Toggled ->
        state.copy(collapsed = if (result.subjectId in state.collapsed) state.collapsed - result.subjectId else state.collapsed + result.subjectId)
}

/** How many questionnaires are asked for at once. */
const val FACULTY_QUESTIONNAIRES_PARALLEL_READS = 4

class FacultyQuestionnairesStore(
    private val loadLibrary: LoadFacultyQuestionnairesLibrary,
    private val readProgress: ReadFacultyQuestionnairesProgress,
    scope: CoroutineScope,
) : MviStore<FacultyQuestionnairesState, FacultyQuestionnairesIntent, FacultyQuestionnairesResult, Nothing>(FacultyQuestionnairesState(), scope) {
    private var loadJob: Job? = null

    override fun reduce(state: FacultyQuestionnairesState, result: FacultyQuestionnairesResult) = reduceFacultyQuestionnaires(state, result)

    override fun onIntent(intent: FacultyQuestionnairesIntent) {
        when (intent) {
            // Every time the screen is shown: coming back from the editor reads the counts again. What is on screen stays until the new numbers arrive.
            FacultyQuestionnairesIntent.Start -> {
                loadJob?.cancel()
                loadJob = scope.launch { load() }
            }
            is FacultyQuestionnairesIntent.PickFilter -> dispatch(FacultyQuestionnairesResult.Filtered(intent.filter))
            is FacultyQuestionnairesIntent.Search -> dispatch(FacultyQuestionnairesResult.Searched(intent.text.take(80)))
            is FacultyQuestionnairesIntent.ToggleSubject -> dispatch(FacultyQuestionnairesResult.Toggled(intent.subjectId))
            is FacultyQuestionnairesIntent.Retry -> scope.launch { read(intent.keyId) }
        }
    }

    private suspend fun load() {
        when (val outcome = loadLibrary()) {
            is SchoolOutcome.Failure -> dispatch(FacultyQuestionnairesResult.Failed(outcome.message))
            is SchoolOutcome.Success -> {
                dispatch(FacultyQuestionnairesResult.Loaded(outcome.value))
                // Each key is shown the moment its count arrives, a few at a time.
                val limit = Semaphore(FACULTY_QUESTIONNAIRES_PARALLEL_READS)
                coroutineScope { outcome.value.keys.map { key -> async { limit.withPermit { read(key.id) } } }.awaitAll() }
            }
        }
    }

    private suspend fun read(keyId: String) {
        when (val outcome = readProgress(keyId)) {
            is SchoolOutcome.Success -> dispatch(FacultyQuestionnairesResult.ProgressRead(outcome.value))
            is SchoolOutcome.Failure -> dispatch(FacultyQuestionnairesResult.Unreadable(keyId))
        }
    }
}
