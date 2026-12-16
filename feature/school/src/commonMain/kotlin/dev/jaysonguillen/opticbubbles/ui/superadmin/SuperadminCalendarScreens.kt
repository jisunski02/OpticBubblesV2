package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Makes the calendar store and collects it; the screen itself is stateless. */
@Composable
fun SuperadminCalendarHost(api: SchoolApi, onBack: () -> Unit) {
    val store = rememberScreenStore("calendar") { scope ->
        val repository = SuperadminCalendarServerRepository(api)
        SuperadminCalendarStore(LoadCalendar(repository), CreateSchoolYear(repository), AddSchoolTerm(repository), MakeTermCurrent(repository), MakeYearCurrent(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(SuperadminCalendarIntent.Start) }
    SuperadminCalendarScreen(state, store::onIntent, onBack)
}

/** The school year and its terms. Dates are written year-month-day, for example 2026-06-01. */
@Composable
fun SuperadminCalendarScreen(state: SuperadminCalendarState, onIntent: (SuperadminCalendarIntent) -> Unit, onBack: () -> Unit) {
    ScreenColumn("School year and terms", "Dates as 2026-06-01", onBack) {
        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = { onIntent(SuperadminCalendarIntent.AskNewYear) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("New school year") }
        if (state.years == null && state.problem == null) Text("Loading…")
        for (year in state.years.orEmpty()) AppCard {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(year.label + if (year.isCurrent) "  · current" else "", style = MaterialTheme.typography.titleMedium)
                Text("${year.startsOn} to ${year.endsOn}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                for (term in year.terms) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(term.name + if (term.isCurrent) "  · current" else "", Modifier.weight(1f))
                    if (!term.isCurrent && year.isCurrent) TextButton(onClick = { onIntent(SuperadminCalendarIntent.MakeTermCurrent(term.id)) }) { Text("Make current") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onIntent(SuperadminCalendarIntent.AskNewTerm(year)) }) { Text("Add a term") }
                    if (!year.isCurrent) OutlinedButton(onClick = { onIntent(SuperadminCalendarIntent.MakeYearCurrent(year.id)) }) { Text("Make current") }
                }
            }
        }
    }
    when (val dialog = state.dialog) {
        null -> Unit
        SuperadminCalendarDialog.NewYear -> TextDialog(
            "New school year", listOf("Label, for example 2026-2027", "Starts on", "Ends on"), "Create", { onIntent(SuperadminCalendarIntent.Dismiss) },
            { values -> onIntent(SuperadminCalendarIntent.CreateYear(values[0], values[1], values[2])) },
        )
        is SuperadminCalendarDialog.NewTerm -> TextDialog(
            "Add a term to ${dialog.year.label}", listOf("Name, for example 1st Semester", "Starts on", "Ends on"), "Add", { onIntent(SuperadminCalendarIntent.Dismiss) },
            { values -> onIntent(SuperadminCalendarIntent.CreateTerm(dialog.year, values[0], values[1], values[2])) },
        )
    }
}
