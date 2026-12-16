package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Calendar screen: school years and terms, and which is current.

sealed interface SuperadminCalendarDialog {
    data object NewYear : SuperadminCalendarDialog
    data class NewTerm(val year: YearEntry) : SuperadminCalendarDialog
}

data class SuperadminCalendarState(
    val loading: Boolean = true,
    val years: List<YearEntry>? = null,
    val dialog: SuperadminCalendarDialog? = null,
    val problem: String? = null,
)

sealed interface SuperadminCalendarIntent {
    data object Start : SuperadminCalendarIntent
    data object AskNewYear : SuperadminCalendarIntent
    data class AskNewTerm(val year: YearEntry) : SuperadminCalendarIntent
    data object Dismiss : SuperadminCalendarIntent
    data class CreateYear(val label: String, val startsOn: String, val endsOn: String) : SuperadminCalendarIntent
    data class CreateTerm(val year: YearEntry, val name: String, val startsOn: String, val endsOn: String) : SuperadminCalendarIntent
    data class MakeTermCurrent(val termId: String) : SuperadminCalendarIntent
    data class MakeYearCurrent(val yearId: String) : SuperadminCalendarIntent
}

sealed interface SuperadminCalendarResult {
    data class Loaded(val years: List<YearEntry>) : SuperadminCalendarResult
    data class Asked(val dialog: SuperadminCalendarDialog) : SuperadminCalendarResult
    data object Dismissed : SuperadminCalendarResult
    data class Failed(val message: String) : SuperadminCalendarResult
}

fun reduceSuperadminCalendar(state: SuperadminCalendarState, result: SuperadminCalendarResult): SuperadminCalendarState = when (result) {
    is SuperadminCalendarResult.Loaded -> state.copy(loading = false, years = result.years, problem = null)
    is SuperadminCalendarResult.Asked -> state.copy(dialog = result.dialog)
    SuperadminCalendarResult.Dismissed -> state.copy(dialog = null)
    is SuperadminCalendarResult.Failed -> state.copy(loading = false, problem = result.message)
}

class SuperadminCalendarStore(
    private val loadCalendar: LoadCalendar,
    private val createYear: CreateSchoolYear,
    private val addTerm: AddSchoolTerm,
    private val makeTermCurrent: MakeTermCurrent,
    private val makeYearCurrent: MakeYearCurrent,
    scope: CoroutineScope,
) : MviStore<SuperadminCalendarState, SuperadminCalendarIntent, SuperadminCalendarResult, Nothing>(SuperadminCalendarState(), scope) {

    override fun reduce(state: SuperadminCalendarState, result: SuperadminCalendarResult) = reduceSuperadminCalendar(state, result)

    override fun onIntent(intent: SuperadminCalendarIntent) {
        when (intent) {
            SuperadminCalendarIntent.Start -> scope.launch { reload() }
            SuperadminCalendarIntent.AskNewYear -> dispatch(SuperadminCalendarResult.Asked(SuperadminCalendarDialog.NewYear))
            is SuperadminCalendarIntent.AskNewTerm -> dispatch(SuperadminCalendarResult.Asked(SuperadminCalendarDialog.NewTerm(intent.year)))
            SuperadminCalendarIntent.Dismiss -> dispatch(SuperadminCalendarResult.Dismissed)
            is SuperadminCalendarIntent.CreateYear -> { dispatch(SuperadminCalendarResult.Dismissed); scope.launch { thenReload(createYear(intent.label, intent.startsOn, intent.endsOn)) } }
            is SuperadminCalendarIntent.CreateTerm -> { dispatch(SuperadminCalendarResult.Dismissed); scope.launch { thenReload(addTerm(intent.year, intent.name, intent.startsOn, intent.endsOn)) } }
            is SuperadminCalendarIntent.MakeTermCurrent -> scope.launch { thenReload(makeTermCurrent(intent.termId)) }
            is SuperadminCalendarIntent.MakeYearCurrent -> scope.launch { thenReload(makeYearCurrent(intent.yearId)) }
        }
    }

    private suspend fun thenReload(outcome: SchoolOutcome<Unit>) {
        when (outcome) {
            is SchoolOutcome.Success -> reload()
            is SchoolOutcome.Failure -> dispatch(SuperadminCalendarResult.Failed(outcome.message))
        }
    }

    private suspend fun reload() {
        when (val outcome = loadCalendar()) {
            is SchoolOutcome.Success -> dispatch(SuperadminCalendarResult.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(SuperadminCalendarResult.Failed(outcome.message))
        }
    }
}
