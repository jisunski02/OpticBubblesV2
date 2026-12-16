package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.ui.theme.status

// The cards of the faculty home. They say it with a picture and a number, not a sentence: a ring, a column chart, bars, medals and small badges. Each card keeps a
// test tag so a screen test can find it.

/** A small rounded tile: an icon, a big figure and one word. */
@Composable
private fun HomeStat(icon: ImageVector, figure: String, word: String, tint: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
        Text(figure, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text(word, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The picture now: the share who passed the latest exam of the chosen classes as a ring, beside the share who failed it as a tile. */
@Composable
fun HomeOverviewCard(passRate: Int?, failRate: Int?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val good = MaterialTheme.status.good
    AppCard(modifier.fillMaxWidth().testTag("home-overview")) {
        Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                val passed = (passRate ?: 0) / 100f
                val track = scheme.surfaceVariant
                Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
                    val stroke = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                    val inset = stroke.width / 2
                    val arc = Size(size.width - stroke.width, size.height - stroke.width)
                    drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = stroke)
                    if (passed > 0f) drawArc(good, -90f, 360f * passed, false, Offset(inset, inset), arc, style = stroke)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${passRate ?: 0}%", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                    Text("Passed", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeStat(
                    Icons.Rounded.PersonOff, "${failRate ?: 0}%", "Failed", scheme.error, Modifier.fillMaxWidth().testTag("home-failed-total"),
                )
            }
        }
    }
}

/** What is waiting, as badges: sheets with no name (one badge) and a row per class whose latest exam lacks scores, with the missing count as a red badge. */
@Composable
fun HomeAttentionCard(analytics: HomeAnalytics, onOpenClass: (HomeMissingScores) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val warn = MaterialTheme.status.onWarnContainer
    AppCard(modifier.fillMaxWidth().testTag("home-attention"), container = MaterialTheme.status.warnContainer.copy(alpha = 0.55f), border = null) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.WarningAmber, null, tint = warn)
                Text("To do", style = MaterialTheme.typography.titleMedium, color = warn, modifier = Modifier.weight(1f))
                if (analytics.unnamedSheets > 0) {
                    Row(
                        Modifier.clip(CircleShape).background(scheme.surface.copy(alpha = 0.7f)).padding(horizontal = 10.dp, vertical = 5.dp).testTag("home-unnamed"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Rounded.HelpOutline, "Sheets without a name", Modifier.size(16.dp), tint = warn)
                        Text("${analytics.unnamedSheets}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = warn)
                    }
                }
            }
            for (class_ in analytics.missingScores) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenClass(class_) }.background(scheme.surface.copy(alpha = 0.6f)).padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("home-missing:${class_.classId}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(class_.className, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(class_.examName, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(
                        Modifier.clip(CircleShape).background(scheme.error).padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.PersonOff, "Without a score", Modifier.size(14.dp), tint = scheme.onError)
                        Text("${class_.missing}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = scheme.onError)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** The latest exams as a column chart: one column per exam, as tall as its class average, green when half passed or more, amber when fewer. */
@Composable
fun HomeRecentExamsCard(exams: List<HomeExamRow>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    AppCard(modifier.fillMaxWidth().testTag("home-recent")) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Latest exams", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                for (exam in exams) {
                    val color = if (exam.passRate >= 50) MaterialTheme.status.good else MaterialTheme.status.warn
                    Column(Modifier.weight(1f).fillMaxHeight().testTag("home-exam:${exam.examName}"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        Text("${exam.average}%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomCenter) {
                            Box(Modifier.fillMaxWidth().fillMaxHeight((exam.average / 100f).coerceIn(0.03f, 1f)).clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)).background(color))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (exam in exams) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(exam.examName, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(exam.className, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Subject chips (All, Science, ...) and, once a subject is chosen, its class chips under them: what the pass and fail figures are about. */
@Composable
fun HomeFilterChips(analytics: HomeAnalytics, filter: HomeFilter, onSubject: (Long?) -> Unit, onClass: (Long?) -> Unit, onExam: (HomeExamChoice) -> Unit, modifier: Modifier = Modifier) {
    val subjects = analytics.classExams.distinctBy { it.subjectId }
    val classes = analytics.classExams.filter { it.subjectId == filter.subjectId }.distinctBy { it.classId }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filter.subjectId == null, { onSubject(null) }, label = { Text("All") }, colors = brandChipColors(), modifier = Modifier.testTag("home-filter-all"))
            for (subject in subjects) {
                FilterChip(filter.subjectId == subject.subjectId, { onSubject(subject.subjectId) }, label = { Text(subject.subjectName) }, colors = brandChipColors(), modifier = Modifier.testTag("home-filter-subject:${subject.subjectId}"))
            }
        }
        if (classes.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (classes.size > 1) FilterChip(filter.classId == null, { onClass(null) }, label = { Text("All classes") }, colors = brandChipColors(), modifier = Modifier.testTag("home-filter-all-classes"))
            for (class_ in classes) {
                FilterChip(filter.classId == class_.classId, { onClass(class_.classId) }, label = { Text(class_.className) }, colors = brandChipColors(), modifier = Modifier.testTag("home-filter-class:${class_.classId}"))
            }
        }
        if (filter.subjectId != null) {
            val exams = analytics.examsInScope(filter).filter { it.subjectId == filter.subjectId }.distinctBy { it.keyId }.sortedByDescending { it.lastAt }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(filter.exam == HomeExamChoice.Latest, { onExam(HomeExamChoice.Latest) }, label = { Text("Latest") }, colors = brandChipColors(), modifier = Modifier.testTag("home-filter-exam-latest"))
                if (exams.size > 1) FilterChip(filter.exam == HomeExamChoice.Every, { onExam(HomeExamChoice.Every) }, label = { Text("All exams") }, colors = brandChipColors(), modifier = Modifier.testTag("home-filter-exam-all"))
                for (exam in exams) {
                    FilterChip(filter.exam == HomeExamChoice.One(exam.keyId), { onExam(HomeExamChoice.One(exam.keyId)) }, label = { Text(exam.examName) }, colors = brandChipColors(), modifier = Modifier.testTag("home-filter-exam:${exam.keyId}"))
                }
            }
        }
    }
}

/** The classes whose latest exam has failing students: a row each with the failing count as a red badge. A row opens the class. */
@Composable
fun HomeFailedCard(failed: List<HomeClassLatest>, title: String, onOpenClass: (HomeClassLatest) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    AppCard(modifier.fillMaxWidth().testTag("home-failed")) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.PersonOff, null, tint = scheme.error)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            for (class_ in failed.sortedByDescending { it.failed }) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenClass(class_) }.background(scheme.surfaceVariant.copy(alpha = 0.4f)).padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("home-failed:${class_.classId}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(class_.className, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(class_.examName, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(Modifier.clip(CircleShape).background(scheme.error).padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Text("${class_.failed}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = scheme.onError)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

private val GoldMedal = Color(0xFFF5B301)
private val SilverMedal = Color(0xFF9CA3AF)
private val BronzeMedal = Color(0xFFC77D3A)

/** A round badge with a student's initial, ringed in the medal colour of their rank. */
@Composable
private fun MedalBadge(name: String, medal: Color) {
    Box(Modifier.size(34.dp).clip(CircleShape).background(medal), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = Color.White)
    }
}

/**
 * One row per class: the class name, its top three as medal badges (no names, no percent: those are on the class's own screen), how many were ranked and a View
 * button that opens that screen.
 */
@Composable
fun HomeRankingsCard(rankings: List<HomeClassRanking>, onView: (HomeClassRanking) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val medals = listOf(GoldMedal, SilverMedal, BronzeMedal)
    AppCard(modifier.fillMaxWidth().testTag("home-rankings")) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.EmojiEvents, null, tint = GoldMedal)
                Text("Top students", style = MaterialTheme.typography.titleMedium)
            }
            for (ranking in rankings) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onView(ranking) }.background(scheme.surfaceVariant.copy(alpha = 0.4f)).padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
                        .testTag("home-ranking:${ranking.classId}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(ranking.className, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.Groups, "Students ranked", Modifier.size(14.dp), tint = scheme.onSurfaceVariant)
                            Text("${ranking.students.size}", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                            Text("·", color = scheme.onSurfaceVariant)
                            Text(ranking.subjectName, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                        ranking.students.take(3).forEachIndexed { index, student -> MedalBadge(student.name, medals[index]) }
                    }
                    TextButton(onClick = { onView(ranking) }, modifier = Modifier.testTag("home-view:${ranking.classId}")) { Text("View") }
                }
            }
        }
    }
}
