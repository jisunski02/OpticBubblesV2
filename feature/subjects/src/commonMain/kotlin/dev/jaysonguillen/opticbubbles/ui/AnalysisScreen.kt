package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ExamAnalysis
import dev.jaysonguillen.opticbubbles.data.ItemAnalysis
import dev.jaysonguillen.opticbubbles.data.ItemStat
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.ui.theme.status
import kotlinx.coroutines.flow.first

/** [classId] narrows the analysis to one class; null analyses every class of the subject together. */
@Composable
fun AnalysisHost(repo: Repository, subjectId: Long, classId: Long?, keyId: Long, onBack: () -> Unit) {
    val store = rememberScreenStore("analysis-$subjectId-$classId-$keyId") { scope ->
        val repository = AnalysisLocalRepository(repo)
        AnalysisStore(subjectId, classId, keyId, LoadAnalysisKey(repository), ObserveAnalysisResults(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(AnalysisIntent.Start) }
    AnalysisScreen(state, store::onIntent, onBack)
}

/** How the class did on one exam: the spread of scores, and which items were missed most. */
@Composable
fun AnalysisScreen(state: AnalysisScreenState, onIntent: (AnalysisIntent) -> Unit, onBack: () -> Unit) {
    val key = state.key
    val appMark = LocalPassingMark.current
    // The passing mark of this exam, from its answer key, the subject or the app.
    val passingMark = analysisPassingMark(key, appMark)
    val markNote = analysisMarkNote(key)
    val analysis = remember(key, state.results, appMark) { analysisOf(key, state.results, appMark) }
    val hardestFirst = state.hardestFirst

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("Item analysis", subtitle = key?.name, onBack = onBack) },
    ) { padding ->
        val a = analysis
        when {
            a == null -> Unit
            a.sheets == 0 -> EmptyState(Icons.Rounded.Insights, "Nothing to analyse yet", "Scan some sheets for this exam first.", Modifier.padding(padding))
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Overview(a, passingMark) }
                item { Spread(a, passingMark, markNote) }
                item {
                    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("Items")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(hardestFirst, { onIntent(AnalysisIntent.OrderHardestFirst(true)) }, label = { Text("Hardest first") }, colors = brandChipColors())
                            FilterChip(!hardestFirst, { onIntent(AnalysisIntent.OrderHardestFirst(false)) }, label = { Text("In order") }, colors = brandChipColors())
                        }
                    }
                }
                itemsIndexed(if (hardestFirst) a.hardestFirst else a.items, key = { _, it -> it.number }) { index, it -> ItemRow(it, Modifier) }
            }
        }
    }
}

@Composable
private fun Overview(a: ExamAnalysis, analysisMark: Int) {
    AppCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("${a.sheets}", if (a.sheets == 1) "Sheet" else "Sheets", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                StatTile("${a.averagePercent}%", "Average", scoreColor(a.averagePercent / 100f, analysisMark), Modifier.weight(1f))
                StatTile("${a.passed} of ${a.sheets}", "Passed", scoreColor(a.passed.toFloat() / a.sheets, analysisMark), Modifier.weight(1f))
            }
            Text(
                "Highest ${a.highestPercent}% · Lowest ${a.lowestPercent}%",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A bar for each ten-point band of the score, green at or above the passing mark, red below it. */
@Composable
private fun Spread(a: ExamAnalysis, passingMark: Int, markNote: String) {
    val tallest = (a.histogram.maxOrNull() ?: 1).coerceAtLeast(1)
    // The bars rise from the baseline one after another, left to right.
    val rise by animatedFraction(1f, millis = 1100)
    AppCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("How scores are spread", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
                a.histogram.forEachIndexed { band, count ->
                    val low = band * 10
                    val color = when {
                        low >= passingMark -> MaterialTheme.status.good
                        low + 9 >= passingMark -> MaterialTheme.status.warn   // the passing mark falls inside this band
                        else -> MaterialTheme.colorScheme.error
                    }
                    val own = ((rise - band * 0.05f) / 0.5f).coerceIn(0f, 1f)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        if (count > 0 && own > 0.6f) Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Box(
                            Modifier.fillMaxWidth().height((110.dp * count / tallest * own).coerceAtLeast(if (count > 0) 6.dp * own else 2.dp))
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(if (count > 0) color else MaterialTheme.colorScheme.surfaceContainerHigh),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                Text("0%", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                Text("50%", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline, textAlign = TextAlign.Center)
                Text("100%", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline, textAlign = TextAlign.End)
            }
            Text(
                "Green: at or above the passing mark ($passingMark%, $markNote). Red: below it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ItemRow(item: ItemStat, modifier: Modifier = Modifier) {
    val tone = when {
        item.percentCorrect < 50 -> MaterialTheme.colorScheme.error
        item.percentCorrect < 75 -> MaterialTheme.status.warn
        else -> MaterialTheme.status.good
    }
    AppCard(modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("${item.number}", Modifier.width(40.dp), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoPill("Key ${item.acceptedLetters.toList().joinToString(" or ")}")
                    item.commonMistake?.let { wrong ->
                        Text(
                            "Most chose $wrong (${item.chosen.getValue(wrong)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val barGrow by animatedFraction(item.percentCorrect / 100f, millis = 700)
                LinearProgressIndicator(
                    progress = { barGrow },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = tone,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    drawStopIndicator = {},
                )
                val skipped = item.blank + item.multiple
                Text(
                    "${item.correct} of ${item.total} got it right" + if (skipped > 0) " · $skipped blank, double or partly shaded" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("${item.percentCorrect}%", style = MaterialTheme.typography.titleMedium, color = tone)
        }
    }
}
