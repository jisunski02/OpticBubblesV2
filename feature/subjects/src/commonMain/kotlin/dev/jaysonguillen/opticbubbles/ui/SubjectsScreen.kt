package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.ui.theme.BrandGradient

/** Makes the home's store (kept while another screen is on top) and collects it; the screen itself is stateless. */
@Composable
fun SubjectsHost(
    repo: Repository,
    onCheckExams: () -> Unit,
    /** Opens the faculty tools: class results, answer keys, blank sheets, board exams, student links and the rest. */
    onTools: () -> Unit,
    onAccount: () -> Unit = {},
    onSheetSettings: () -> Unit,
    /** Opens a class (from the attention list or the top students). */
    onOpenClass: (subjectId: Long, classId: Long, subjectName: String, className: String) -> Unit = { _, _, _, _ -> },
    /** Opens one class's ranking screen. */
    onViewRanking: (HomeClassRanking) -> Unit = {},
    message: String? = null,
    onMessageShown: () -> Unit = {},
) {
    val store = rememberScreenStore("subjects") { scope -> SubjectsStore(ObserveSubjectsOverview(SubjectsLocalRepository(repo)), ObserveHomeAnalytics(HomeAnalyticsLocalRepository(repo)), scope) }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(SubjectsIntent.Start) }
    SubjectsScreen(state, store::onIntent, onCheckExams, onTools, onAccount, onSheetSettings, onOpenClass, onViewRanking, message, onMessageShown)
}

/**
 * The faculty home: a header, the one thing a teacher comes to do (Check exams) and the doorway to everything else (Faculty tools). The subjects,
 * classes and students are the school's, so there is no list of them here and nothing to add: a class is opened from Class results.
 */
@Composable
fun SubjectsScreen(
    state: SubjectsState,
    onIntent: (SubjectsIntent) -> Unit,
    onCheckExams: () -> Unit,
    onTools: () -> Unit,
    onAccount: () -> Unit = {},
    onSheetSettings: () -> Unit,
    onOpenClass: (subjectId: Long, classId: Long, subjectName: String, className: String) -> Unit = { _, _, _, _ -> },
    /** Opens one class's ranking screen. */
    onViewRanking: (HomeClassRanking) -> Unit = {},
    message: String? = null,
    onMessageShown: () -> Unit = {},
) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) { if (message != null) { snackbar.showSnackbar(message); onMessageShown() } }
    val subjects = state.subjects
    val fromFiles = LocalScanFromFiles.current

    Scaffold(containerColor = MaterialTheme.colorScheme.background, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            state = rememberLazyListState(),
            contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                        .background(BrandGradient)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(start = 24.dp, end = 8.dp, top = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("OpticBubbles", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f))
                        IconButton(onClick = onAccount) { Icon(Icons.Rounded.AccountCircle, contentDescription = "School account", tint = Color.White) }
                        IconButton(onClick = onSheetSettings) { Icon(Icons.Rounded.Tune, contentDescription = "Sheet settings", tint = Color.White) }
                    }
                    Text("Home", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HomeTile("Check exams", scanIcon(), CheckExamsGradient, onCheckExams, Modifier.weight(1f).testTag("check-exams-card"))
                    HomeTile("Faculty tools", Icons.Rounded.Apps, FacultyToolsGradient, onTools, Modifier.weight(1f).testTag("faculty-tools-card"))
                }
            }
            val analytics = state.analytics
            if (analytics.hasScores) {
                val filter = state.filter
                val failing = analytics.latestFor(filter).filter { it.failed > 0 }
                if (analytics.classExams.map { it.classId }.distinct().size > 1) item {
                    HomeFilterChips(analytics, filter, { onIntent(SubjectsIntent.PickSubject(it)) }, { onIntent(SubjectsIntent.PickClass(it)) }, { onIntent(SubjectsIntent.PickExam(it)) }, Modifier.padding(horizontal = 16.dp))
                }
                item { HomeOverviewCard(analytics.passRateFor(filter), analytics.failRateFor(filter), Modifier.padding(horizontal = 16.dp)) }
                if (analytics.needsAttention) item {
                    HomeAttentionCard(analytics, { onOpenClass(it.subjectId, it.classId, it.subjectName, it.className) }, Modifier.padding(horizontal = 16.dp))
                }
                if (analytics.recentExams.isNotEmpty()) item { HomeRecentExamsCard(analytics.recentExams, Modifier.padding(horizontal = 16.dp)) }
                if (failing.isNotEmpty()) item {
                    HomeFailedCard(failing, when (filter.exam) { HomeExamChoice.Every -> "Failed in all exams"; is HomeExamChoice.One -> "Failed " + failing.first().examName; HomeExamChoice.Latest -> "Failed the latest exam" }, { onOpenClass(it.subjectId, it.classId, it.subjectName, it.className) }, Modifier.padding(horizontal = 16.dp))
                }
                if (analytics.rankings.isNotEmpty()) item {
                    HomeRankingsCard(analytics.rankings, onViewRanking, Modifier.padding(horizontal = 16.dp))
                }
            } else if (subjects != null && subjects.isNotEmpty()) item {
                EmptyState(
                    Icons.Rounded.Assessment, "Nothing checked yet",
                    "Check an exam and your classes show up here.",
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            if (subjects != null && subjects.isEmpty()) item {
                EmptyState(
                    Icons.Rounded.School, "No classes yet",
                    "Ask your admin to assign you a class.",
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}

private val CheckExamsGradient = Brush.linearGradient(listOf(Color(0xFF0E9F6E), Color(0xFF0891B2)))
private val FacultyToolsGradient = Brush.linearGradient(listOf(Color(0xFF4F46E5), Color(0xFF7C3AED)))

/** A square coloured tile that opens one thing: a big icon and its name, nothing more. */
@Composable
private fun HomeTile(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, brush: Brush, onClick: () -> Unit, modifier: Modifier) {
    AppCard(modifier, onClick = onClick, container = Color.Transparent, border = null) {
        Column(
            Modifier.fillMaxWidth().background(brush).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Icon(icon, null, Modifier.size(44.dp), tint = Color.White)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = Color.White)
                Icon(Icons.Rounded.ChevronRight, null, tint = Color.White)
            }
        }
    }
}
