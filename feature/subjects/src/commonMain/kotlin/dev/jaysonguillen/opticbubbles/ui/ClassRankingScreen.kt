package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.ui.theme.status

/** Makes the class ranking store and collects it. [initialSize] is what the home had chosen; [onExport] saves this class's ranking as a spreadsheet (null where files cannot be saved). */
@Composable
fun ClassRankingHost(
    repo: Repository, subjectId: Long, classId: Long, subjectName: String, className: String, initialSize: HomeRankingSize,
    onExport: ((fileName: String, csv: String) -> Unit)?, onViewScores: (studentId: Long, name: String) -> Unit, onBack: () -> Unit,
) {
    val store = rememberScreenStore("classRanking-$classId") { scope ->
        ClassRankingStore(subjectId, subjectName, classId, className, initialSize, ObserveClassRanking(ClassRankingLocalRepository(repo)), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(ClassRankingIntent.Start) }
    ClassRankingScreen(state, subjectName, className, store::onIntent, onExport, onViewScores, onBack)
}

/**
 * One class's ranking, laid out to be read at a glance: the top three on a podium, the class average and how many passed, the latest exams, and then the ranking
 * itself, with chips to show the top 3, 5, 10 or everyone. The Export button saves this class's full ranking as a spreadsheet.
 */
@Composable
fun ClassRankingScreen(
    state: ClassRankingState, subjectName: String, className: String, onIntent: (ClassRankingIntent) -> Unit,
    onExport: ((fileName: String, csv: String) -> Unit)?, onViewScores: (studentId: Long, name: String) -> Unit = { _, _ -> }, onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val ranking = state.ranking
    Scaffold(
        containerColor = scheme.background,
        topBar = {
            OpticTopBar(
                "$className ranking", subtitle = subjectName, onBack = onBack,
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.data != null && ranking == null) item {
                EmptyState(Icons.Rounded.Groups, "No scores yet", "Check an exam for this class and its ranking shows up here.", Modifier.fillMaxWidth())
            }
            if (ranking != null) {
                item { Podium(ranking.students.take(3)) }
                state.summary?.let { summary -> item { SummaryTiles(summary) } }
                if (state.recentExams.isNotEmpty()) item { HomeRecentExamsCard(state.recentExams) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.weight(1f))
                            if (onExport != null) TextButton(
                                onClick = { onExport(classRankingFileName(subjectName, className), homeRankingsCsv(listOf(ranking))) }, modifier = Modifier.testTag("class-ranking-export"),
                            ) {
                                Icon(Icons.Rounded.FileDownload, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Export")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (option in HomeRankingSize.entries) {
                                FilterChip(selected = option == state.size, onClick = { onIntent(ClassRankingIntent.PickSize(option)) }, label = { Text(option.label) }, modifier = Modifier.testTag("class-rank-size:${option.name}"))
                            }
                        }
                    }
                }
                items(ranking.shown(state.size).size, key = { "r$it" }) { place ->
                    RankRow(ranking.shown(state.size)[place]) { student -> onViewScores(student.studentId, student.name) }
                }
            }
        }
    }
}

/** The top three as a podium: first in the middle and tallest, second on the left, third on the right. */
@Composable
private fun Podium(top: List<HomeRankedStudent>) {
    val medals = listOf(Color(0xFFF5B301), Color(0xFF9AA5B1), Color(0xFFC77D3A))
    val heights = listOf(112.dp, 84.dp, 64.dp)
    val order = listOf(1, 0, 2).filter { it < top.size }
    AppCard(Modifier.fillMaxWidth().testTag("class-podium")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
            for (index in order) {
                val student = top[index]
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Avatar(student.name, size = if (index == 0) 56.dp else 46.dp)
                    Text(student.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    Box(
                        Modifier.fillMaxWidth().height(heights[index]).clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).background(medals[index].copy(alpha = 0.9f)),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Text("${student.rank}", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryTiles(summary: HomeClassSummary) {
    Row(Modifier.fillMaxWidth().testTag("class-summary"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SummaryTile("${summary.average}%", "Class average", Modifier.weight(1f))
        SummaryTile("${summary.passed} of ${summary.scored}", "Passed", Modifier.weight(1f))
        SummaryTile("${summary.scored} of ${summary.students}", "Students scored", Modifier.weight(1f))
    }
}

@Composable
private fun SummaryTile(value: String, label: String, modifier: Modifier) {
    AppCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun RankRow(student: HomeRankedStudent, onViewScores: (HomeRankedStudent) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val medals = listOf(Color(0xFFF5B301), Color(0xFF9AA5B1), Color(0xFFC77D3A))
    AppCard(Modifier.fillMaxWidth().testTag("rank-row:${student.name}")) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(if (student.rank <= 3) medals[student.rank - 1] else scheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Text("${student.rank}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = if (student.rank <= 3) Color.White else scheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(student.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${student.exams} exam${if (student.exams == 1) "" else "s"} · passed ${student.passed}", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
            TextButton(onClick = { onViewScores(student) }, modifier = Modifier.testTag("view-scores:${student.name}")) { Text("View scores") }
        }
    }
}

