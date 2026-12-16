package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Publish
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.ui.theme.status

/**
 * The shared look of the tools hubs. A gradient header says how many things wait for the person (exams waiting to be released, recheck requests, corrections) with a chip for
 * each that opens that area, and the tools sit below in the role's groups as tiles with their own colour and icon and a count badge where something waits. Each role has its
 * own hub that gives this its [ToolsHubSpec], its tools and its store: [FacultyToolsHubHost], [AdminToolsHubHost] and [SuperadminToolsHubHost].
 */
@Composable
fun ToolsHubScreen(state: ToolsHubState, spec: ToolsHubSpec, areas: List<SchoolArea>, schoolName: String, onOpen: (SchoolArea) -> Unit, onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar(schoolName, subtitle = "${spec.roleTitle} tools", onBack = onBack) },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            // Two tiles across on a phone, three on a wide window.
            val columns = if (maxWidth >= 900.dp) 3 else 2
            val sections = spec.sectionsFor(areas)
            val order = sections.flatMap { it.areas }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                HubHeader(state, spec, onOpen)
                for (section in sections) {
                    Text(section.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    for (rowAreas in section.areas.chunked(columns)) {
                        // Tiles of one row are as tall as the tallest, so the grid stays even whatever the lines say.
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (area in rowAreas) AreaTile(area, spec.role, state.counts[area], Modifier.weight(1f).fillMaxHeight().appear(order.indexOf(area)), onOpen)
                            repeat(columns - rowAreas.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

/** The colourful header: what waits for the person, as a sentence and a chip for each thing that opens its area. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HubHeader(state: ToolsHubState, spec: ToolsHubSpec, onOpen: (SchoolArea) -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(HeaderGradient).padding(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.School, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(toolsHubAttentionLine(state.total), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        if (state.total == 0) spec.idleLine else "Tap one to take care of it.",
                        style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
            if (state.attention.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((area, count) in state.attention) Surface(
                    onClick = { onOpen(area) }, shape = CircleShape, color = Color.White.copy(alpha = 0.22f), contentColor = Color.White,
                    modifier = Modifier.testTag("attention:${area.name}"),
                ) {
                    Text("$count ${area.countLabel(count)}", Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** One tool: a coloured icon, its name and what it is for, and a badge with the count when something waits there. */
@Composable
internal fun AreaTile(area: SchoolArea, role: String, count: Int?, modifier: Modifier, onOpen: (SchoolArea) -> Unit) {
    val copy = toolsHubCopy(area, role)
    AppCard(modifier.testTag("area:${area.name}"), onClick = { onOpen(area) }) {
        Column(Modifier.fillMaxSize().heightIn(min = 156.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.SpaceBetween) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(areaAccent(area))),
                    contentAlignment = Alignment.Center,
                ) { Icon(areaIcon(area), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp)) }
                if (count != null && count > 0 && area.countLabel(count) != null) Box(
                    Modifier.clip(CircleShape).background(MaterialTheme.status.warnContainer).padding(horizontal = 10.dp, vertical = 4.dp),
                ) { Text("$count", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.status.onWarnContainer) }
            }
            Text(copy.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(copy.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4)
        }
    }
}

/** The header card's own colours (deep indigo to teal), so it stands out from the app bar above it. */
private val HeaderGradient = Brush.linearGradient(listOf(Color(0xFF312E81), Color(0xFF0E7490)))

private fun areaIcon(area: SchoolArea): ImageVector = when (area) {
    SchoolArea.Releases -> Icons.Rounded.Publish
    SchoolArea.StudentLinks -> Icons.Rounded.Link
    SchoolArea.Rechecks -> Icons.Rounded.RateReview
    SchoolArea.Teaching -> Icons.Rounded.School
    SchoolArea.People -> Icons.Rounded.Groups
    SchoolArea.Departments -> Icons.Rounded.Apartment
    SchoolArea.Corrections -> Icons.Rounded.FactCheck
    SchoolArea.Calendar -> Icons.Rounded.CalendarMonth
    SchoolArea.Permissions -> Icons.Rounded.AdminPanelSettings
    SchoolArea.Audit -> Icons.Rounded.History
    SchoolArea.FacultyFeatures -> Icons.Rounded.ToggleOn
    SchoolArea.PassingRates -> Icons.Rounded.Percent
    SchoolArea.BoardRules -> Icons.Rounded.Gavel
    SchoolArea.Overrides -> Icons.Rounded.Tune
    SchoolArea.Keys -> Icons.Rounded.VpnKey
    SchoolArea.AnswerSheets -> Icons.Rounded.Description
    SchoolArea.BoardExams -> Icons.Rounded.WorkspacePremium
    SchoolArea.ClassResults -> Icons.Rounded.Assessment
    SchoolArea.OnlineAssessment -> Icons.Rounded.Quiz
    SchoolArea.Questionnaires -> Icons.Rounded.EditNote
}

/** Each tool has its own pair of colours, so the tiles tell themselves apart at a glance. */
private fun areaAccent(area: SchoolArea): List<Color> = when (area) {
    SchoolArea.Releases -> listOf(Color(0xFF16A34A), Color(0xFF0D9488))
    SchoolArea.StudentLinks -> listOf(Color(0xFF7C3AED), Color(0xFFC026D3))
    SchoolArea.Rechecks -> listOf(Color(0xFFF59E0B), Color(0xFFEA580C))
    SchoolArea.Teaching -> listOf(Color(0xFF4F46E5), Color(0xFF2563EB))
    SchoolArea.People -> listOf(Color(0xFF0284C7), Color(0xFF06B6D4))
    SchoolArea.Departments -> listOf(Color(0xFF9333EA), Color(0xFF4F46E5))
    SchoolArea.Corrections -> listOf(Color(0xFFEF4444), Color(0xFFF97316))
    SchoolArea.Calendar -> listOf(Color(0xFF0891B2), Color(0xFF10B981))
    SchoolArea.Permissions -> listOf(Color(0xFF475569), Color(0xFF7C3AED))
    SchoolArea.Audit -> listOf(Color(0xFF64748B), Color(0xFF334155))
    SchoolArea.FacultyFeatures -> listOf(Color(0xFF14B8A6), Color(0xFF4F46E5))
    SchoolArea.PassingRates -> listOf(Color(0xFF16A34A), Color(0xFF65A30D))
    SchoolArea.BoardRules -> listOf(Color(0xFFB45309), Color(0xFFDC2626))
    SchoolArea.Overrides -> listOf(Color(0xFFDB2777), Color(0xFF7C3AED))
    SchoolArea.Keys -> listOf(Color(0xFFCA8A04), Color(0xFFEA580C))
    SchoolArea.AnswerSheets -> listOf(Color(0xFF4F36E8), Color(0xFF8B3CF0))
    SchoolArea.BoardExams -> listOf(Color(0xFFB45309), Color(0xFFDC2626))
    SchoolArea.ClassResults -> listOf(Color(0xFF0E9F6E), Color(0xFF0891B2))
    SchoolArea.OnlineAssessment -> listOf(Color(0xFF2563EB), Color(0xFF7C3AED))
    SchoolArea.Questionnaires -> listOf(Color(0xFF7C3AED), Color(0xFFDB2777))
}
