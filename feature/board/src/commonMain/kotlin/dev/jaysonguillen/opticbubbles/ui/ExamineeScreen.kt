package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.BoardGrading
import dev.jaysonguillen.opticbubbles.data.BoardRule
import dev.jaysonguillen.opticbubbles.data.BoardStatus
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.ui.theme.BoardGradient
import dev.jaysonguillen.opticbubbles.ui.theme.status

/** Makes the examinee store and collects it; the screen itself is stateless. */
@Composable
fun ExamineeHost(repo: Repository, subjectId: Long, studentId: Long, onBack: () -> Unit) {
    val store = rememberScreenStore("examinee") { scope ->
        val repository = ExamineeDatabaseRepository(repo)
        ExamineeStore(subjectId, studentId, ObserveExaminee(repository), SetExamineeNumber(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(ExamineeIntent.Start) }
    ExamineeScreen(state, store::onIntent, onBack)
}

/**
 * One examinee's board result: a gauge of the general average against what is needed, each part's rating against its
 * minimum and what it adds to the average, why they passed or didn't, and a "What if…" to try other ratings.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExamineeScreen(state: ExamineeState, onIntent: (ExamineeIntent) -> Unit, onBack: () -> Unit) {
    val view = state.view
    val rule = view?.rule ?: BoardRule()
    val parts = view?.parts.orEmpty()
    val outcome = view?.outcome
    val student = view?.student
    val tried = state.tried
    val sweep by animatedFraction(1f, millis = 1000)
    val grow by animatedFraction(1f, millis = 800, delayMillis = 120)
    val haptic = LocalHapticFeedback.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OpticTopBar(
                student?.name ?: "Examinee",
                subtitle = listOfNotNull(student?.examineeNo?.takeIf { it.isNotBlank() }, outcome?.className?.takeIf { it.isNotBlank() }).joinToString(" · ").ifEmpty { null },
                onBack = onBack, brush = BoardGradient,
                actions = { if (student != null) IconButton(onClick = { onIntent(ExamineeIntent.AskEditNumber) }) { Icon(Icons.Rounded.Edit, contentDescription = "Edit the examinee number", tint = Color.White) } },
            )
        },
    ) { padding ->
        val o = outcome ?: return@Scaffold
        val sim = examineeSimulation(view!!, tried, o)
        val changed = tried.isNotEmpty()
        val shownStatus = if (changed) sim.status else o.status
        val shownAverage = if (changed) sim.average else o.average
        val good = MaterialTheme.status.good
        val bad = MaterialTheme.colorScheme.error
        val gaugeColor by animateColorAsState(
            when (shownStatus) { BoardStatus.PASSED -> good; BoardStatus.INCOMPLETE -> MaterialTheme.colorScheme.primary; else -> bad }, label = "gauge",
        )
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 20.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            ScoreGauge(
                                value = shownAverage, required = rule.generalAverage, color = gaugeColor,
                                centerText = shownAverage?.let { BoardGrading.format(it * sweep) } ?: "—",
                                caption = if (changed) "what if" else if (shownStatus == BoardStatus.INCOMPLETE && shownAverage != null) "so far" else "general average",
                                progress = sweep, size = 148.dp, stroke = 15.dp,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                BoardStatusPill(shownStatus)
                                Text("Needs ${rule.generalAverage}% overall", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (rule.partMinimum >= rule.generalAverage) "and every part passed" else "and no part below ${rule.partMinimum}%",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            if (changed) "With these ratings: " + examineeWhatIfSentence(rule, sim) else BoardGrading.explain(rule, o),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            item { Text("Parts", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp)) }
            val shares = BoardGrading.shares(parts.map { it.weight })
            val totalWeight = parts.sumOf { it.weight.coerceAtLeast(1) }.coerceAtLeast(1)
            items(o.ratings.size, key = { o.ratings[it].part.keyId }) { ratingIndex ->
                val rating = o.ratings[ratingIndex]
                val color = partColor(ratingIndex)
                val shownPct = tried[rating.part.keyId]?.toDouble() ?: rating.percent
                val below = shownPct != null && shownPct + BoardGrading.EPSILON < rating.part.minimum
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.size(12.dp).clip(CircleShape).background(color))
                            Column(Modifier.weight(1f)) {
                                Text(rating.part.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${shares[parts.indexOfFirst { it.keyId == rating.part.keyId }]}% of the average · minimum ${rating.part.minimum}%",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(shownPct?.let { BoardGrading.format(it) + "%" } ?: "—", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (below) bad else MaterialTheme.colorScheme.onSurface)
                                when {
                                    shownPct == null -> InfoPill("Not scanned")
                                    below -> Pill("Below minimum", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Rounded.Close)
                                    else -> GoodPill("Reached", Icons.Rounded.Check)
                                }
                            }
                        }
                        RatingBar(shownPct?.toFloat(), rating.part.minimum, color, grow)
                        if (shownPct != null) Text(
                            "Adds ${BoardGrading.format(shownPct * rating.part.weight / totalWeight)} points to the average" +
                                (if (tried.containsKey(rating.part.keyId)) " (tried)" else rating.result?.let { " · ${it.score} of ${it.total} correct" }.orEmpty()),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (parts.isNotEmpty()) item {
                AppCard(Modifier.fillMaxWidth(), container = MaterialTheme.colorScheme.surfaceContainer, border = null) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("What if…", style = MaterialTheme.typography.titleMedium)
                                Text("Pick a part and slide its rating to see the result change. Nothing is saved.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (changed) TextButton(onClick = { onIntent(ExamineeIntent.ResetTried) }) { Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp)); Text(" Reset") }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            parts.forEach { part ->
                                FilterChip(state.pickedPart == part.keyId, { onIntent(ExamineeIntent.PickPart(part.keyId)) }, label = { Text(part.name) }, colors = brandChipColors())
                            }
                        }
                        val pickedPart = parts.firstOrNull { it.keyId == state.pickedPart }
                        if (pickedPart != null) {
                            val now = examineeSliderStart(tried, pickedPart, o)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${pickedPart.name} rating", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text("${now.toInt()}%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                            }
                            Slider(now, { if (it.toInt() != now.toInt()) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onIntent(ExamineeIntent.TryRating(pickedPart.keyId, it)) }, valueRange = 0f..100f)
                        }
                        // Still to come after whatever has been tried, so the hint follows the slider.
                        examineeNeedText(rule, parts, sim)?.let { needText ->
                            Text(needText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
    if (state.editingNumber && student != null) {
        NameDialog("Examinee number", student.examineeNo, label = "Seat or ID number", onConfirm = { onIntent(ExamineeIntent.SaveNumber(it)) }, onDismiss = { onIntent(ExamineeIntent.DismissEditNumber) })
    }
}
