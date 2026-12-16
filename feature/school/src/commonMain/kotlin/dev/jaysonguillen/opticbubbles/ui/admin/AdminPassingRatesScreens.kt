package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.ui.theme.status

/**
 * The school's passing rate. One rate for every kind of exam, set for each school year and, if wanted, for a single term of it. A year that has ended is frozen, so
 * changing a rate only changes the records of that year, never an earlier one. An admin or the superadmin sets it; teachers never see this.
 */
@Composable
fun AdminPassingRatesHost(api: SchoolApi, onBack: () -> Unit) {
    val store = rememberScreenStore("adminPassingRates") { scope ->
        val repository = AdminPassingRatesServerRepository(api)
        AdminPassingRatesStore(LoadPassingRates(repository), ChangeYearPassingRate(repository), ChangeTermPassingRate(repository), ChangeDefaultPassingRate(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(AdminPassingRatesIntent.Start) }
    AdminPassingRatesScreen(state, store::onIntent, onBack)
}

@Composable
fun AdminPassingRatesScreen(state: AdminPassingRatesState, onIntent: (AdminPassingRatesIntent) -> Unit, onBack: () -> Unit) {
    ScreenColumn("Passing rates", "One rate for every exam", onBack) {
        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val data = state.data
        if (data == null && state.problem == null) Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (data != null) {
            val busy = state.working != null
            val years = adminPassingRatesInOrder(data.years)
            AdminPassingRatesHeader(data.currentYear)
            Text(
                "Changing a rate only changes the records of that year, never an earlier year.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AdminPassingRatesDefaultCard(data.defaultMark, busy, onIntent)
            if (years.size > 1) AdminPassingRatesTrendCard(adminPassingRatesTrend(years))
            if (years.isEmpty()) Text("There are no school years yet. Add one under Calendar.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (year in years) AdminPassingRatesYearCard(year, busy, onIntent)
        }
        state.termDraft?.let { draft -> AdminPassingRatesTermDialog(draft, state.working != null, onIntent) }
    }
}

/** The current year's rate, big, in a ring. */
@Composable
private fun AdminPassingRatesHeader(year: AdminPassingRateYear?) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            AdminPassingRatesGauge(year?.passingMark ?: 0)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (year == null) "No school year is current." else year.label,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** A ring that fills as far as the rate: the track is the full 100%. */
@Composable
private fun AdminPassingRatesGauge(rate: Int) {
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val fill = MaterialTheme.status.good
    Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(112.dp)) {
            val thickness = 12.dp.toPx()
            val inset = thickness / 2
            val arcSize = Size(size.width - thickness, size.height - thickness)
            // A three-quarter ring that opens at the bottom, so the rate reads like a dial.
            drawArc(track, 135f, 270f, false, Offset(inset, inset), arcSize, style = Stroke(thickness, cap = StrokeCap.Round))
            drawArc(fill, 135f, 270f * rate.coerceIn(0, 100) / 100f, false, Offset(inset, inset), arcSize, style = Stroke(thickness, cap = StrokeCap.Round))
        }
        Text("$rate%", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("rate:gauge"))
    }
}

@Composable
private fun AdminPassingRatesDefaultCard(mark: Int, busy: Boolean, onIntent: (AdminPassingRatesIntent) -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Default for new years", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("A school year you add later starts with this rate.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AdminPassingRatesStepper(mark, enabled = !busy, tag = "rate:default") { newMark -> onIntent(AdminPassingRatesIntent.ChangeDefault(newMark)) }
        }
    }
}

/** The years side by side as bars, oldest to newest, so a change from year to year is easy to see. */
@Composable
private fun AdminPassingRatesTrendCard(trend: List<Pair<String, Int>>) {
    val barColor = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainer
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Year by year", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                for ((label, rate) in trend) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("$rate%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Canvas(Modifier.fillMaxWidth().height(60.dp)) {
                        drawRoundRect(track, cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
                        val barHeight = size.height * rate.coerceIn(0, 100) / 100f
                        drawRoundRect(barColor, Offset(0f, size.height - barHeight), Size(size.width, barHeight), androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
                    }
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun AdminPassingRatesYearCard(year: AdminPassingRateYear, busy: Boolean, onIntent: (AdminPassingRatesIntent) -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(adminPassingRateYearLabel(year), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (year.locked) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Ended: its rate is frozen", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                AdminPassingRatesStepper(year.passingMark, enabled = !busy && !year.locked, tag = "rate:year:${year.id}") { newMark ->
                    onIntent(AdminPassingRatesIntent.ChangeYear(year.id, newMark))
                }
            }
            for (term in year.terms) AdminPassingRatesTermRow(term, year.locked, busy, onIntent)
        }
    }
}

@Composable
private fun AdminPassingRatesTermRow(term: AdminPassingRateTerm, yearLocked: Boolean, busy: Boolean, onIntent: (AdminPassingRatesIntent) -> Unit) {
    val frozen = yearLocked || term.locked
    val tappable = !frozen && !busy
    Row(
        Modifier.fillMaxWidth().testTag("rate:term:${term.id}")
            .clickable(enabled = tappable) { onIntent(AdminPassingRatesIntent.OpenTerm(term.id)) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(term.name + if (term.current) " · current" else "", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (adminPassingRateFollowsYear(term)) InfoPill("Same as the year · ${term.effective}%") else GoodPill("${term.passingMark}%")
        if (frozen) Icon(Icons.Rounded.Lock, "Frozen", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Minus, the rate, plus. A tap sends the new rate at once; at 1 or 100 the button that would go past it is off. */
@Composable
private fun AdminPassingRatesStepper(rate: Int, enabled: Boolean, tag: String, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onChange(adminPassingRateStep(rate, -1)) }, enabled = enabled && rate > ADMIN_PASSING_RATE_MIN, modifier = Modifier.testTag("$tag:minus")) {
            Icon(Icons.Rounded.Remove, "Lower the rate")
        }
        Text("$rate%", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        IconButton({ onChange(adminPassingRateStep(rate, +1)) }, enabled = enabled && rate < ADMIN_PASSING_RATE_MAX, modifier = Modifier.testTag("$tag:plus")) {
            Icon(Icons.Rounded.Add, "Raise the rate")
        }
    }
}

/** Choose a term's own rate, or let it follow its year again. */
@Composable
private fun AdminPassingRatesTermDialog(draft: AdminPassingRatesTermDraft, busy: Boolean, onIntent: (AdminPassingRatesIntent) -> Unit) {
    AlertDialog(
        onDismissRequest = { onIntent(AdminPassingRatesIntent.CloseTerm) },
        title = { Text("Rate for this term") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                AdminPassingRatesStepper(draft.mark, enabled = !busy, tag = "rate:termdraft") { newMark -> onIntent(AdminPassingRatesIntent.StepTermDraft(newMark)) }
                OutlinedButton({ onIntent(AdminPassingRatesIntent.FollowYear(draft.termId)) }, enabled = !busy, modifier = Modifier.testTag("rate:termfollow")) { Text("Same as the year") }
            }
        },
        confirmButton = { Button({ onIntent(AdminPassingRatesIntent.SaveTermDraft) }, enabled = !busy, modifier = Modifier.testTag("rate:termsave")) { Text("Save") } },
        dismissButton = { TextButton({ onIntent(AdminPassingRatesIntent.CloseTerm) }) { Text("Cancel") } },
    )
}
