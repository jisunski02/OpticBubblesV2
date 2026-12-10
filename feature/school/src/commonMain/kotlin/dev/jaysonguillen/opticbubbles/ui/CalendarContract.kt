package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Calendar screen: school years and terms, and which is current.

sealed interface CalendarDialog {
    data object NewYear : CalendarDialog
    data class NewTerm(val year: YearEntry) : CalendarDialog
}

data class CalendarState(
    val loading: Boolean = true,
    val years: List<YearEntry>? = null,
    val dialog: CalendarDialog? = null,
    val problem: String? = null,
)

sealed interface CalendarIntent {
    data object Start : CalendarIntent
    data object AskNewYear : CalendarIntent
    data class AskNewTerm(val year: YearEntry) : CalendarIntent
    data object Dismiss : CalendarIntent
    data class CreateYear(val label: String, val startsOn: String, val endsOn: String) : CalendarIntent
    data class CreateTerm(val year: YearEntry, val name: String, val startsOn: String, val endsOn: String) : CalendarIntent
    data class MakeTermCurrent(val termId: String) : CalendarIntent
    data class MakeYearCurrent(val yearId: String) : CalendarIntent
}

sealed interface CalendarResult {
    data class Loaded(val years: List<YearEntry>) : CalendarResult
    data class Asked(val dialog: CalendarDialog) : CalendarResult
    data object Dismissed : CalendarResult
    data class Failed(val message: String) : CalendarResult
}

fun reduceCalendar(state: CalendarState, result: CalendarResult): CalendarState = when (result) {
    is CalendarResult.Loaded -> state.copy(loading = false, years = result.years, problem = null)
    is CalendarResult.Asked -> state.copy(dialog = result.dialog)
    CalendarResult.Dismissed -> state.copy(dialog = null)
    is CalendarResult.Failed -> state.copy(loading = false, problem = result.message)
}

class CalendarStore(
    private val loadCalendar: LoadCalendar,
    private val createYear: CreateSchoolYear,
    private val addTerm: AddSchoolTerm,
    private val makeTermCurrent: MakeTermCurrent,
    private val makeYearCurrent: MakeYearCurrent,
    scope: CoroutineScope,
) : MviStore<CalendarState, CalendarIntent, CalendarResult, Nothing>(CalendarState(), scope) {

    override fun reduce(state: CalendarState, result: CalendarResult) = reduceCalendar(state, result)

    override fun onIntent(intent: CalendarIntent) {
        when (intent) {
            CalendarIntent.Start -> scope.launch { reload() }
            CalendarIntent.AskNewYear -> dispatch(CalendarResult.Asked(CalendarDialog.NewYear))
            is CalendarIntent.AskNewTerm -> dispatch(CalendarResult.Asked(CalendarDialog.NewTerm(intent.year)))
            CalendarIntent.Dismiss -> dispatch(CalendarResult.Dismissed)
            is CalendarIntent.CreateYear -> { dispatch(CalendarResult.Dismissed); scope.launch { thenReload(createYear(intent.label, intent.startsOn, intent.endsOn)) } }
            is CalendarIntent.CreateTerm -> { dispatch(CalendarResult.Dismissed); scope.launch { thenReload(addTerm(intent.year, intent.name, intent.startsOn, intent.endsOn)) } }
            is CalendarIntent.MakeTermCurrent -> scope.launch { thenReload(makeTermCurrent(intent.termId)) }
            is CalendarIntent.MakeYearCurrent -> scope.launch { thenReload(makeYearCurrent(intent.yearId)) }
        }
    }

    private suspend fun thenReload(outcome: SchoolOutcome<Unit>) {
        when (outcome) {
            is SchoolOutcome.Success -> reload()
            is SchoolOutcome.Failure -> dispatch(CalendarResult.Failed(outcome.message))
        }
    }

    private suspend fun reload() {
        when (val outcome = loadCalendar()) {
            is SchoolOutcome.Success -> dispatch(CalendarResult.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(CalendarResult.Failed(outcome.message))
        }
    }
}
