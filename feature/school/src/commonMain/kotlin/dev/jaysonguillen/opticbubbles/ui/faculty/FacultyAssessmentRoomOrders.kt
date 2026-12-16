package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.ui.theme.status
import kotlinx.coroutines.delay

// Who came in first and who handed in first, out of the way of the seats: one icon in the room's header opens this.

private enum class RoomOrder(val label: String, val icon: ImageVector) {
    Finish("Finished", Icons.Rounded.EmojiEvents), Arrival("Arrived", Icons.AutoMirrored.Rounded.Login),
}

private val RoomGold = Color(0xFFF5B301)
private val RoomSilver = Color(0xFF9CA3AF)
private val RoomBronze = Color(0xFFC77D3A)

/**
 * A card with two tabs. **Finished** is a podium for the first three to hand in, rising from the floor, and the rest as a list. **Arrived** is a timeline: the time each
 * student came in ("10:30AM", "2:21PM") beside a dot on a line, the first of them marked. Each line comes in a moment after the one before.
 */
@Composable
internal fun FacultyAssessmentRoomOrdersDialog(seats: List<FacultyAssessmentRoomSeat>, withClass: Boolean, animated: Boolean, onClose: () -> Unit) {
    val arrivals = facultyAssessmentRoomArrivals(seats, withClass)
    val finishers = facultyAssessmentRoomFinishers(seats, withClass)
    var tab by remember { mutableStateOf(if (finishers.isNotEmpty()) RoomOrder.Finish else RoomOrder.Arrival) }
    AlertDialog(
        onDismissRequest = onClose,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp)) {
                for (option in RoomOrder.entries) {
                    val selected = tab == option
                    Row(
                        Modifier.weight(1f).clip(CircleShape).background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent).clickable { tab = option }.padding(vertical = 10.dp)
                            .testTag("room:orders:${option.name.lowercase()}"),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(option.icon, null, Modifier.size(18.dp), tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "${option.label} ${if (option == RoomOrder.Finish) finishers.size else arrivals.size}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        text = {
            AnimatedContent(
                tab, label = "orders",
                transitionSpec = {
                    val toRight = targetState.ordinal > initialState.ordinal
                    (slideInHorizontally(tween(260)) { if (toRight) it / 3 else -it / 3 } + fadeIn(tween(220))) togetherWith (slideOutHorizontally(tween(200)) { if (toRight) -it / 3 else it / 3 } + fadeOut(tween(120)))
                },
            ) { shown ->
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).testTag("room:orders:${shown.name.lowercase()}:content")) {
                    when (shown) {
                        RoomOrder.Finish -> if (finishers.isEmpty()) RoomOrdersEmpty("Nobody has handed in yet") else RoomFinishers(finishers, animated)
                        RoomOrder.Arrival -> if (arrivals.isEmpty()) RoomOrdersEmpty("Nobody has come in yet") else RoomArrivals(arrivals, animated)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("room:orders:done")) { Text("Done") } },
    )
}

@Composable
private fun RoomOrdersEmpty(message: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(message, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The first three on a podium (second on the left, first in the middle, third on the right), each block rising a moment after the one before, then the others as a list. */
@Composable
private fun RoomFinishers(entries: List<FacultyAssessmentRoomOrderEntry>, animated: Boolean) {
    val top = entries.take(3)
    val rest = entries.drop(3)
    val medals = mapOf(1 to RoomGold, 2 to RoomSilver, 3 to RoomBronze)
    val heights = mapOf(1 to 96.dp, 2 to 70.dp, 3 to 52.dp)
    // Second, first, third, as on a real podium; whoever is missing leaves a gap so the others keep their places.
    val arrangement = listOf(2, 1, 3).mapNotNull { place -> top.getOrNull(place - 1)?.let { place to it } }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.testTag("room:podium")) {
        Row(Modifier.fillMaxWidth().height(190.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
            for ((place, entry) in arrangement) {
                val rise = remember { Animatable(if (animated) 0f else 1f) }
                LaunchedEffect(Unit) { if (animated) { delay(if (place == 1) 350L else if (place == 2) 150L else 0L); rise.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 220f)) } }
                val medal = medals.getValue(place)
                Column(Modifier.weight(1f).fillMaxHeight().testTag("room:podium:$place"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    Box(Modifier.graphicsLayer { alpha = rise.value.coerceIn(0f, 1f); translationY = (1f - rise.value) * 40.dp.toPx() }.size(44.dp).clip(CircleShape).background(medal), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(26.dp), tint = Color.White)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(entry.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (entry.classLabel.isNotEmpty()) Text(entry.classLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier.fillMaxWidth().height(heights.getValue(place) * rise.value.coerceAtLeast(0.01f)).clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).background(medal.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.TopCenter,
                    ) { Text("$place", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = Color.White) }
                }
            }
        }
        for ((index, entry) in rest.withIndex()) RoomOrderLine(entry, index, animated, detail = entry.detail, medal = MaterialTheme.colorScheme.primary)
    }
}

/** A line down the left with a dot for each arrival and the time beside it; the first to arrive is marked. */
@Composable
private fun RoomArrivals(entries: List<FacultyAssessmentRoomOrderEntry>, animated: Boolean) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Column(modifier = Modifier.testTag("room:timeline")) {
        for ((index, entry) in entries.withIndex()) {
            val appear = remember { Animatable(if (animated) 0f else 1f) }
            LaunchedEffect(Unit) { if (animated) { delay(index * 45L); appear.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 300f)) } }
            Row(
                Modifier.fillMaxWidth().graphicsLayer { alpha = appear.value.coerceIn(0f, 1f); translationX = (1f - appear.value) * 24.dp.toPx() }.testTag("room:arrival:${entry.studentId}"),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    facultyAssessmentRoomTimeLabel(entry.detail), Modifier.width(64.dp).padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // The dot, with the line running on to the next one.
                Column(Modifier.width(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.padding(top = 8.dp).size(if (index == 0) 14.dp else 10.dp).clip(CircleShape).background(if (index == 0) MaterialTheme.status.good else MaterialTheme.colorScheme.primary))
                    if (index < entries.lastIndex) Box(Modifier.width(2.dp).height(34.dp).background(line))
                }
                Column(Modifier.weight(1f).padding(bottom = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(entry.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (index == 0) Text(
                            "First", Modifier.clip(CircleShape).background(MaterialTheme.status.goodContainer).padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold, color = MaterialTheme.status.onGoodContainer,
                        )
                    }
                    if (entry.classLabel.isNotEmpty()) Text(entry.classLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** One line of the finishing list below the podium: its place, the name and how much was answered. */
@Composable
private fun RoomOrderLine(entry: FacultyAssessmentRoomOrderEntry, index: Int, animated: Boolean, detail: String, medal: Color) {
    val appear = remember { Animatable(if (animated) 0f else 1f) }
    LaunchedEffect(Unit) { if (animated) { delay(500L + index * 45L); appear.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 300f)) } }
    Row(
        Modifier.fillMaxWidth().graphicsLayer { alpha = appear.value.coerceIn(0f, 1f); translationY = (1f - appear.value) * 16.dp.toPx() }.clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 12.dp, vertical = 8.dp).testTag("room:finisher:${entry.studentId}"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(medal.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Text("${entry.rank}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = medal)
        }
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (entry.classLabel.isNotEmpty()) Text(entry.classLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Text(detail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
