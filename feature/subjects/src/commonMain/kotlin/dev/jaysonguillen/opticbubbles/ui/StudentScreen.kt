package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingFlat
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.ProgressPoint
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.StudentProgress
import dev.jaysonguillen.opticbubbles.data.Trend
import dev.jaysonguillen.opticbubbles.ui.theme.status
import kotlin.math.abs

/** One student's scores across every exam, with how they compare with the class and whether they are improving. */
@Composable
fun StudentHost(repo: Repository, classId: Long, studentId: Long, name: String, onOpenResult: (ScanResult) -> Unit, onBack: () -> Unit) {
    val store = rememberScreenStore("student-$classId-$studentId") { scope ->
        StudentDetailStore(classId, studentId, ObserveStudentResults(StudentDetailLocalRepository(repo)), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(StudentDetailIntent.Start) }
    StudentScreen(state, name, onOpenResult, onBack)
}

@Composable
fun StudentScreen(state: StudentDetailState, name: String, onOpenResult: (ScanResult) -> Unit, onBack: () -> Unit) {
    val progress = state.progress
    val fallbackMark = LocalPassingMark.current
    val latestMark = studentDetailLatestMark(progress.points, fallbackMark)
    val markNote = studentDetailMarkNote(progress.points, fallbackMark)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OpticTopBar(
                name,
                subtitle = if (progress.points.isEmpty()) "No scores yet" else "${progress.points.size} score${if (progress.points.size == 1) "" else "s"}",
                onBack = onBack,
            )
        },
    ) { padding ->
        if (progress.points.isEmpty()) {
            EmptyState(Icons.Rounded.Assessment, "No scores yet", "Scan a sheet for $name and their progress will show up here.", Modifier.padding(padding))
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Summary(progress, markNote) }
            if (progress.points.size >= 2) item { ProgressChart(progress.points, latestMark) }
            item { SectionTitle("All scores, newest first") }
            itemsIndexed(progress.points.reversed(), key = { _, it -> it.result.id }) { index, it -> ScoreRow(it, onOpen = { onOpenResult(it.result) }, modifier = Modifier) }
        }
    }
}

@Composable
private fun Summary(p: StudentProgress, markNote: String) {
    AppCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("${p.points.size}", "Scores", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                StatTile("${p.averagePercent}%", "Average", scoreColor(p.averagePercent / 100f, p.points.lastOrNull()?.result?.passingMark ?: LocalPassingMark.current), Modifier.weight(1f))
                StatTile("${p.passedCount} of ${p.points.size}", "Passed", scoreColor(p.passedCount.toFloat() / p.points.size, p.points.lastOrNull()?.result?.passingMark ?: LocalPassingMark.current), Modifier.weight(1f))
            }
            val (icon, text, tint) = when (p.trend) {
                Trend.UP -> Triple(Icons.Rounded.TrendingUp, "Up ${p.change} points since the last score", MaterialTheme.status.good)
                Trend.DOWN -> Triple(Icons.Rounded.TrendingDown, "Down ${abs(p.change)} points since the last score", MaterialTheme.colorScheme.error)
                Trend.STEADY -> Triple(Icons.Rounded.TrendingFlat, "About the same as the last score", MaterialTheme.colorScheme.onSurfaceVariant)
                Trend.NONE -> Triple(null, "Needs a second score to show a trend", MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (icon != null) androidx.compose.material3.Icon(icon, null, Modifier.size(22.dp), tint = tint)
                Text(text, style = MaterialTheme.typography.titleSmall, color = tint)
            }
            p.best?.let {
                if (p.points.size > 1) Text(
                    "Best: ${it.percent}% on ${it.result.keyName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(markNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

/** The score as a percentage at each exam in date order, with the passing mark as a dashed line. */
@Composable
private fun ProgressChart(points: List<ProgressPoint>, passingMark: Int) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val good = MaterialTheme.status.good
    val bad = MaterialTheme.colorScheme.error
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    val draw by animatedFraction(1f, millis = 1200, delayMillis = 250)
    AppCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Progress", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth().height(170.dp)) {
                Column(Modifier.fillMaxSize().weight(0.12f), verticalArrangement = Arrangement.SpaceBetween) {
                    for (label in listOf("100", "50", "0")) Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                }
                Canvas(Modifier.fillMaxSize().weight(0.88f)) {
                    val pad = 10.dp.toPx()
                    val w = size.width - 2 * pad
                    val h = size.height - 2 * pad
                    fun x(i: Int) = pad + if (points.size == 1) w / 2 else w * i / (points.size - 1)
                    fun y(percent: Int) = pad + h * (1 - percent / 100f)
                    for (g in listOf(0, 50, 100)) drawLine(grid, Offset(pad, y(g)), Offset(size.width - pad, y(g)), 1.dp.toPx())
                    drawLine(
                        good.copy(alpha = 0.7f), Offset(pad, y(passingMark)), Offset(size.width - pad, y(passingMark)),
                        2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
                    )
                    val path = Path()
                    points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(i), y(p.percent)) else path.lineTo(x(i), y(p.percent)) }
                    // The line draws itself from the oldest score to the newest; each dot pops up as the line reaches it.
                    val measure = androidx.compose.ui.graphics.PathMeasure().also { it.setPath(path, false) }
                    val visible = Path().also { measure.getSegment(0f, measure.length * draw, it, true) }
                    drawPath(visible, line, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    points.forEachIndexed { i, p ->
                        val reached = if (points.size == 1) 1f else ((draw * (points.size - 1) - i) / 0.6f + 0.4f).coerceIn(0f, 1f)
                        if (reached > 0f) {
                            drawCircle(surface, 8.dp.toPx() * reached, Offset(x(i), y(p.percent)))
                            drawCircle(if (p.passed) good else bad, 6.dp.toPx() * reached, Offset(x(i), y(p.percent)))
                        }
                    }
                }
            }
            Text(
                "Oldest on the left. Green dots passed, red dots didn't; the dashed line is the passing mark.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScoreRow(p: ProgressPoint, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val r = p.result
    AppCard(modifier.fillMaxWidth(), onClick = if (r.hasImage) onOpen else null) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ScoreRing(r.score, r.total, size = 56.dp, stroke = 6.dp, big = false, passingMark = r.passingMark)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(r.keyName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${r.score} of ${r.total} · ${p.percent}%",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(formatDate(r.scannedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    PassPill(r.score, r.total, r.passingMark)
                    p.versusClass?.let { diff ->
                        val text = when { diff > 0 -> "+$diff vs class"; diff < 0 -> "$diff vs class"; else -> "Same as class" }
                        if (diff >= 0) GoodPill(text) else WarnPill(text)
                    }
                    if (r.hasImage) Pill("Marked sheet", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, Icons.Outlined.Image)
                }
                p.classAverage?.let { Text("Class average $it%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
