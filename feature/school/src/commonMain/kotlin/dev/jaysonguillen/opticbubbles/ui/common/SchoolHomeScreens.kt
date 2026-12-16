package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.ui.theme.status

// The superadmin's home. It is not the teacher's subjects list: it shows the school at a glance with charts (sheets scanned each day, how they did, who is in the school, who
// scans most, the passing rate) and puts every control the superadmin has one tap away, grouped by what it controls.

/** What one role's home is made of: its name, the groups its controls sit in, and the store key (so each role keeps its own). */
data class SchoolHomeSpec(val role: String, val roleTitle: String, val storeKey: String, val groups: List<ToolsHubSection>)

@Composable
fun SchoolHomeHost(api: SchoolApi, spec: SchoolHomeSpec, areas: List<SchoolArea>, schoolName: String, onOpen: (SchoolArea) -> Unit, onAccount: () -> Unit) {
    val store = rememberScreenStore(spec.storeKey) { scope -> SchoolHomeStore(LoadSchoolHome(SchoolHomeServerRepository(api)), scope) }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(SchoolHomeIntent.Start) }
    SchoolHomeScreen(state, spec, areas, schoolName, onOpen, onAccount, onRefresh = { store.onIntent(SchoolHomeIntent.Start) })
}

@Composable
fun SchoolHomeScreen(
    state: SchoolHomeState, spec: SchoolHomeSpec, areas: List<SchoolArea>, schoolName: String, onOpen: (SchoolArea) -> Unit, onAccount: () -> Unit, onRefresh: () -> Unit,
) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            val wide = maxWidth >= 900.dp
            val columns = if (wide) 3 else 2
            val data = state.data
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Hero(spec.roleTitle, schoolName, data, onAccount, onRefresh)
                state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("home:problem")) }
                if (data == null) {
                    if (state.loading) Text("Reading the school…", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                } else {
                    KpiRow(data, wide)
                    if (data.waiting.total > 0) WaitingRow(data.waiting, areas, onOpen)
                    // Two charts side by side on a wide window, stacked on a phone.
                    if (wide) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        ScansCard(data.scans, Modifier.weight(2f).fillMaxHeight())
                        ResultsCard(data.scans, data.passingMark, Modifier.weight(1f).fillMaxHeight())
                    } else {
                        ScansCard(data.scans, Modifier.fillMaxWidth())
                        ResultsCard(data.scans, data.passingMark, Modifier.fillMaxWidth())
                    }
                    if (wide) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        PeopleCard(data.people, Modifier.weight(1f).fillMaxHeight())
                        TeachersCard(data.topTeachers, Modifier.weight(1f).fillMaxHeight())
                    } else {
                        PeopleCard(data.people, Modifier.fillMaxWidth())
                        TeachersCard(data.topTeachers, Modifier.fillMaxWidth())
                    }
                }
                val order = spec.groups.flatMap { it.areas }
                for (group in spec.groups) {
                    val shown = group.areas.filter { it in areas }
                    if (shown.isEmpty()) continue
                    Text(group.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    for (rowAreas in shown.chunked(columns)) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (area in rowAreas) AreaTile(area, spec.role, data?.waitingFor(area), Modifier.weight(1f).fillMaxHeight().appear(order.indexOf(area)), onOpen)
                            repeat(columns - rowAreas.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

/** What waits in each area, from the overview. */
private fun SchoolHomeData.waitingFor(area: SchoolArea): Int? = when (area) {
    SchoolArea.Corrections -> waiting.corrections
    SchoolArea.Rechecks -> waiting.rechecks
    SchoolArea.People -> waiting.invitations
    else -> null
}

private val HomeGradient = Brush.linearGradient(listOf(Color(0xFF1E1B4B), Color(0xFF4338CA), Color(0xFF0E7490)))

@Composable
private fun Hero(roleTitle: String, schoolName: String, data: SchoolHomeData?, onAccount: () -> Unit, onRefresh: () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(HomeGradient).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(roleTitle, style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f))
                Text(schoolName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    listOfNotNull(data?.schoolYear?.label?.let { "School year $it" }, data?.let { "${it.people.online} online now" }).joinToString("  ·  ").ifEmpty { "Control centre" },
                    style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f),
                )
            }
            Surface(onClick = onRefresh, shape = CircleShape, color = Color.White.copy(alpha = 0.2f), contentColor = Color.White, modifier = Modifier.testTag("home:refresh")) {
                Text("Refresh", Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
            }
            IconButton(onClick = onAccount, modifier = Modifier.testTag("home:account")) { Icon(Icons.Rounded.AccountCircle, contentDescription = "Account", tint = Color.White, modifier = Modifier.size(32.dp)) }
        }
    }
}

@Composable
private fun KpiRow(data: SchoolHomeData, wide: Boolean) {
    val tiles = listOf(
        Triple("People", data.people.active.toString(), "${data.people.faculty} faculty · ${data.people.admin} admin"),
        Triple("Subjects", data.teaching.subjects.toString(), "${data.teaching.classes} classes this year"),
        Triple("Students", data.teaching.students.toString(), "in the school"),
        Triple("Sheets scanned", data.scans.total.toString(), "${data.scans.today} today"),
    )
    val accents = listOf(Color(0xFF0284C7), Color(0xFF4F46E5), Color(0xFF0D9488), Color(0xFFEA580C))
    val rows = if (wide) listOf(tiles.indices.toList()) else tiles.indices.chunked(2)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (row in rows) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (index in row) {
                val (label, value, line) = tiles[index]
                AppCard(Modifier.weight(1f).fillMaxHeight().appear(index).testTag("kpi:$label")) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Box(Modifier.size(width = 28.dp, height = 4.dp).clip(CircleShape).background(accents[index]))
                        Spacer(Modifier.height(6.dp))
                        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(label, style = MaterialTheme.typography.titleSmall)
                        Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WaitingRow(waiting: SchoolHomeWaiting, areas: List<SchoolArea>, onOpen: (SchoolArea) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Waiting:", Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for ((area, count, label) in listOf(
            Triple(SchoolArea.Corrections, waiting.corrections, "correction"), Triple(SchoolArea.Rechecks, waiting.rechecks, "recheck request"), Triple(SchoolArea.People, waiting.invitations, "invitation"),
        )) if (count > 0 && area in areas) Surface(
            onClick = { onOpen(area) }, shape = CircleShape, color = MaterialTheme.status.warnContainer, contentColor = MaterialTheme.status.onWarnContainer,
            modifier = Modifier.testTag("waiting:${area.name}"),
        ) { Text("$count $label${if (count == 1) "" else "s"}", Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold) }
    }
}

/** The sheets scanned each of the last fourteen days, as bars; today's bar is the strong one. */
@Composable
private fun ScansCard(scans: SchoolHomeScans, modifier: Modifier) {
    val bar = Color(0xFF4F46E5)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    AppCard(modifier.testTag("chart:scans")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Sheets scanned", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(schoolHomeActivityLine(scans), style = MaterialTheme.typography.bodySmall, color = muted)
            val top = schoolHomeChartTop(scans.perDay)
            Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                val days = scans.perDay.size.coerceAtLeast(1)
                val slot = size.width / days
                val barWidth = slot * 0.58f
                for ((index, day) in scans.perDay.withIndex()) {
                    val barHeight = size.height * day.sheets / top
                    val color = if (index == scans.perDay.lastIndex) bar else bar.copy(alpha = 0.45f)
                    drawRoundRect(color, Offset(index * slot + (slot - barWidth) / 2, size.height - maxOf(barHeight, 4f)), Size(barWidth, maxOf(barHeight, 4f)), CornerRadius(barWidth / 3))
                }
            }
            Row(Modifier.fillMaxWidth()) {
                for (day in scans.perDay) Text(schoolHomeDayLabel(day.day), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

/** A ring that shows the share of sheets that passed, with the average score in the middle row and the school's passing rate. */
@Composable
private fun ResultsCard(scans: SchoolHomeScans, passingMark: Int, modifier: Modifier) {
    val passPercent = schoolHomePassPercent(scans)
    val good = Color(0xFF16A34A)
    val track = MaterialTheme.colorScheme.surfaceVariant
    AppCard(modifier.testTag("chart:results")) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("How sheets did", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth())
            Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round)
                    val inset = stroke.width / 2
                    val arc = Size(size.width - stroke.width, size.height - stroke.width)
                    drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = stroke)
                    if (scans.total > 0) drawArc(good, -90f, 360f * passPercent / 100f, false, Offset(inset, inset), arc, style = stroke)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$passPercent%", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("passed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text("Average score ${scans.averagePercent}%", style = MaterialTheme.typography.bodyMedium)
            Text("Passing rate this year: $passingMark%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Who is in the school: a ring split by role, with the counts beside it. */
@Composable
private fun PeopleCard(people: SchoolHomePeople, modifier: Modifier) {
    val colors = listOf(Color(0xFF7C3AED), Color(0xFF0284C7), Color(0xFF0D9488))
    val slices = schoolHomePeopleSlices(people)
    val total = slices.sumOf { it.second }.coerceAtLeast(1)
    AppCard(modifier.testTag("chart:people")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("People", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Canvas(Modifier.size(110.dp)) {
                    val stroke = Stroke(width = 18.dp.toPx())
                    val inset = stroke.width / 2
                    val arc = Size(size.width - stroke.width, size.height - stroke.width)
                    var start = -90f
                    for ((index, slice) in slices.withIndex()) {
                        val sweep = 360f * slice.second / total
                        drawArc(colors[index % colors.size], start, (sweep - 2f).coerceAtLeast(1f), false, Offset(inset, inset), arc, style = stroke)
                        start += sweep
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((index, slice) in slices.withIndex()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(colors[index % colors.size]))
                        Text("${slice.first}: ${slice.second}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (people.invited > 0) Text("${people.invited} invited, not signed up yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (people.disabled > 0) Text("${people.disabled} switched off", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** The teachers who scanned most, as horizontal bars. */
@Composable
private fun TeachersCard(teachers: List<SchoolHomeTeacher>, modifier: Modifier) {
    val top = schoolHomeTeacherTop(teachers)
    val bar = Color(0xFF0D9488)
    val track = MaterialTheme.colorScheme.surfaceVariant
    AppCard(modifier.testTag("chart:teachers")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Most sheets scanned", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (teachers.isEmpty()) Text("Nobody has scanned a sheet yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (teacher in teachers) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(teacher.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    Text("${teacher.sheets}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                    drawRoundRect(track, size = size, cornerRadius = CornerRadius(size.height / 2))
                    drawRoundRect(bar, size = Size(size.width * teacher.sheets / top, size.height), cornerRadius = CornerRadius(size.height / 2))
                }
            }
        }
    }
}
