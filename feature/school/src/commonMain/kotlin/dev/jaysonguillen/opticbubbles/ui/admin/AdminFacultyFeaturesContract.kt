package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Faculty features screen.

data class AdminFacultyFeaturesState(
    val loading: Boolean = true,
    val data: AdminFacultyFeaturesData? = null,
    /** Which switch is on its way to the school (a feature code or a teacher's id): it waits until the answer comes. */
    val working: String? = null,
    val problem: String? = null,
)

sealed interface AdminFacultyFeaturesIntent {
    data object Start : AdminFacultyFeaturesIntent
    data class ToggleFeature(val code: String, val allowed: Boolean) : AdminFacultyFeaturesIntent
    data class ToggleTeacher(val teacherId: String, val allowed: Boolean) : AdminFacultyFeaturesIntent
}

sealed interface AdminFacultyFeaturesResult {
    data class Loaded(val data: AdminFacultyFeaturesData) : AdminFacultyFeaturesResult
    data class Working(val key: String) : AdminFacultyFeaturesResult
    data class Failed(val message: String) : AdminFacultyFeaturesResult
}

fun reduceAdminFacultyFeatures(state: AdminFacultyFeaturesState, result: AdminFacultyFeaturesResult): AdminFacultyFeaturesState = when (result) {
    is AdminFacultyFeaturesResult.Loaded -> state.copy(loading = false, data = result.data, working = null, problem = null)
    is AdminFacultyFeaturesResult.Working -> state.copy(working = result.key, problem = null)
    is AdminFacultyFeaturesResult.Failed -> state.copy(loading = false, working = null, problem = result.message)
}

class AdminFacultyFeaturesStore(
    private val loadFeatures: LoadFacultyFeatures,
    private val changeFeature: ChangeFacultyFeature,
    private val changeTeacherScanning: ChangeTeacherScanning,
    scope: CoroutineScope,
) : MviStore<AdminFacultyFeaturesState, AdminFacultyFeaturesIntent, AdminFacultyFeaturesResult, Nothing>(AdminFacultyFeaturesState(), scope) {

    override fun reduce(state: AdminFacultyFeaturesState, result: AdminFacultyFeaturesResult) = reduceAdminFacultyFeatures(state, result)

    override fun onIntent(intent: AdminFacultyFeaturesIntent) {
        when (intent) {
            AdminFacultyFeaturesIntent.Start -> scope.launch { reload() }
            is AdminFacultyFeaturesIntent.ToggleFeature -> change(intent.code) { changeFeature(intent.code, intent.allowed) }
            is AdminFacultyFeaturesIntent.ToggleTeacher -> change(intent.teacherId) { changeTeacherScanning(intent.teacherId, intent.allowed) }
        }
    }

    /** Sends one switch, then reads everything again so the screen shows what the school now says (a refused change just comes back as it was). */
    private fun change(key: String, send: suspend () -> SchoolOutcome<Unit>) {
        if (state.value.working != null) return
        dispatch(AdminFacultyFeaturesResult.Working(key))
        scope.launch {
            when (val outcome = send()) {
                is SchoolOutcome.Success -> reload()
                is SchoolOutcome.Failure -> { dispatch(AdminFacultyFeaturesResult.Failed(outcome.message)); reload(keepProblem = true) }
            }
        }
    }

    private suspend fun reload(keepProblem: Boolean = false) {
        val problem = state.value.problem
        when (val outcome = loadFeatures()) {
            is SchoolOutcome.Success -> {
                dispatch(AdminFacultyFeaturesResult.Loaded(outcome.value))
                if (keepProblem && problem != null) dispatch(AdminFacultyFeaturesResult.Failed(problem))
            }
            is SchoolOutcome.Failure -> dispatch(AdminFacultyFeaturesResult.Failed(outcome.message))
        }
    }
}
