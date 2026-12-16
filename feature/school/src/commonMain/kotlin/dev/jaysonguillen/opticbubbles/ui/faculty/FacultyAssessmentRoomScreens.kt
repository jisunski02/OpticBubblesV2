package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EventSeat
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jaysonguillen.opticbubbles.ui.theme.BrandGradient
import dev.jaysonguillen.opticbubbles.ui.theme.status
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How often the room is read again while it is on screen. The seconds on each seat are counted down on the device in between. */
const val FACULTY_ASSESSMENT_ROOM_REFRESH_MILLIS = 5_000L

/** The width one seat needs, so a narrow window shows fewer seats across than the plan's columns. */
private const val SEAT_MIN_WIDTH_DP = 104

/**
 * The teacher's live virtual room for one online assessment: the seat grid, the counters, the buttons that run the room, and each student's answers on tap.
 * It reads the room every few seconds while the app is on screen (and at once when the app comes back).
 */
@Composable
fun FacultyAssessmentRoomHost(api: SchoolApi, assessmentId: String, title: String, onBack: () -> Unit, refreshMillis: Long = FACULTY_ASSESSMENT_ROOM_REFRESH_MILLIS) {
    val store = rememberScreenStore("facultyAssessmentRoom-$assessmentId") { scope ->
        FacultyAssessmentRoomStore(FacultyAssessmentRoomUseCases(FacultyAssessmentRoomServerRepository(api, assessmentId)), scope)
    }
    val state by store.state.collectAsState()
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(store) {
        launch { store.effects.collect { effect -> if (effect is FacultyAssessmentRoomEffect.CopyToClipboard) clipboard.setText(AnnotatedString(effect.text)) } }
        store.onIntent(FacultyAssessmentRoomIntent.Load)
    }
    // Nothing is asked while the window is minimized or the app is in the background; it reads again at once when the teacher comes back.
    val appActive = LocalAppActive.current
    var wasAway by remember { mutableStateOf(false) }
    LaunchedEffect(appActive, store) {
        if (!appActive) {
            wasAway = true
        } else {
            if (wasAway) { wasAway = false; store.onIntent(FacultyAssessmentRoomIntent.Refresh) }
            while (true) { delay(refreshMillis); store.onIntent(FacultyAssessmentRoomIntent.Refresh) }
        }
    }
    FacultyAssessmentRoomScreen(state, store::onIntent, onBack, title)
}

/**
 * The stateless room. [title] shows until the room has been read. [ticking] lets the seconds on the seats count down between reads; a test turns it off so the screen
 * has no clock running.
 */
@Composable
fun FacultyAssessmentRoomScreen(state: FacultyAssessmentRoomState, onIntent: (FacultyAssessmentRoomIntent) -> Unit, onBack: () -> Unit, title: String = "", ticking: Boolean = true) {
    val room = state.room
    val assessment = room?.assessment
    val running = ticking && room != null && assessment != null && assessment.roomStatus == FacultyAssessmentRoomStatus.Open && !assessment.paused && room.seats.any { it.seatState.ongoing }
    val secondsSinceRead = facultyAssessmentRoomSecondsSinceRead(room, running)
    val moments = rememberFacultyAssessmentRoomMoments(room)
    var spotlight by remember { mutableStateOf<FacultyAssessmentRoomSeatState?>(null) }
    var showOrders by remember { mutableStateOf(false) }
    ScreenColumn((assessment?.title?.ifBlank { null } ?: title).ifBlank { "Virtual room" }, "Live room", onBack) {
        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("room:problem")) }
        state.refreshProblem?.let { Text("Cannot reach the room right now: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        // A clear banner, so the result of a button like Score now is not missed.
        state.notice?.let { notice ->
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.status.goodContainer, contentColor = MaterialTheme.status.onGoodContainer, modifier = Modifier.fillMaxWidth().testTag("room:notice")) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
                    Text(notice, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (room == null || assessment == null) {
            if (state.refreshProblem == null) Text("Opening the room…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            FacultyAssessmentRoomHeader(assessment, spotlight, onSpotlight = { spotlight = it }) { showOrders = true }
            if (assessment.roomStatus == FacultyAssessmentRoomStatus.Open || moments.isNotEmpty()) FacultyAssessmentRoomLive(moments, live = assessment.roomStatus == FacultyAssessmentRoomStatus.Open && !assessment.paused, animated = ticking)
            facultyAssessmentRoomHint(assessment)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("room:hint")) }
            FacultyAssessmentRoomClassChips(state, room, onIntent)
            FacultyAssessmentRoomButtons(state, assessment, onIntent)
            FacultyAssessmentRoomSpotlight(room.seats, spotlight) { spotlight = it }
            FacultyAssessmentRoomSeats(state, room, secondsSinceRead, running, spotlight, ticking, onIntent)
        }
    }
    if (showOrders && room != null) FacultyAssessmentRoomOrdersDialog(room.seats, withClass = facultyAssessmentRoomIsShared(room), animated = ticking) { showOrders = false }
    val openSeat = state.openSeat
    val seat = room?.seats?.firstOrNull { it.student.id == openSeat }
    if (openSeat != null && seat != null) FacultyAssessmentRoomSeatDialog(state, seat, secondsSinceRead, running, onIntent, showClass = room != null && facultyAssessmentRoomIsShared(room))
}

/** Seconds since the room was last read, ticking up once a second; it starts again from zero whenever a new read arrives. */
@Composable
private fun facultyAssessmentRoomSecondsSinceRead(room: FacultyAssessmentRoomView?, running: Boolean): Int {
    var seconds by remember(room) { mutableIntStateOf(0) }
    LaunchedEffect(room, running) {
        if (running) while (true) { delay(1_000); seconds++ }
    }
    return seconds
}

// ---- Colours ----------------------------------------------------------------------------------------------------------

@Composable
internal fun facultyAssessmentRoomAccent(tone: FacultyAssessmentRoomTone): Color = when (tone) {
    FacultyAssessmentRoomTone.Grey -> MaterialTheme.colorScheme.onSurfaceVariant
    FacultyAssessmentRoomTone.Amber -> MaterialTheme.status.warn
    FacultyAssessmentRoomTone.Blue -> Color(0xFF2F7BEA)
    FacultyAssessmentRoomTone.Orange -> Color(0xFFE8710A)
    FacultyAssessmentRoomTone.Red -> MaterialTheme.colorScheme.error
    FacultyAssessmentRoomTone.Green -> MaterialTheme.status.good
}

// ---- Header ------------------------------------------------------------------------------------------------------------

@Composable
private fun FacultyAssessmentRoomHeader(
    assessment: FacultyAssessmentRoomInfo, spotlight: FacultyAssessmentRoomSeatState?, onSpotlight: (FacultyAssessmentRoomSeatState?) -> Unit, onOrders: () -> Unit,
) {
    val counts = assessment.counts
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(BrandGradient).padding(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // The screen's own header already carries the assessment's name, so the banner starts with how long it is and where it stands.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Schedule, null, Modifier.size(16.dp), tint = Color.White.copy(alpha = 0.9f))
                Text(
                    "${facultyAssessmentRoomLimitLabel(assessment.timeLimitMinutes)} · ${if (assessment.startsTogether) "everyone starts together" else "start any time"}",
                    Modifier.weight(1f), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val label = facultyAssessmentRoomStatusLabel(assessment)
                val container = when (label) {
                    "Open" -> MaterialTheme.status.goodContainer
                    "Paused" -> MaterialTheme.status.warnContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
                val content = when (label) {
                    "Open" -> MaterialTheme.status.onGoodContainer
                    "Paused" -> MaterialTheme.status.onWarnContainer
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Box(Modifier.testTag("room:status")) { Pill(label, container, content) }
                // The order people arrived and finished in is one tap away, not a long list under the seats.
                IconButton(onClick = onOrders, modifier = Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).testTag("room:orders")) {
                    Icon(Icons.Rounded.Leaderboard, contentDescription = "Order of arrival and finishing", tint = Color.White)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, number) in facultyAssessmentRoomCounters(counts)) {
                    // A tile that stands for one state keeps those seats bright and dims the rest when it is tapped; a second tap lets go.
                    val state = facultyAssessmentRoomCounterState(label)
                    val picked = state != null && spotlight == state
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = if (picked) 0.34f else 0.16f))
                            .then(if (state != null) Modifier.clickable { onSpotlight(if (picked) null else state) } else Modifier).padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        FacultyAssessmentRoomCount(number, "room:count:$label")
                        Text(label, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val handedIn by animateFloatAsState(facultyAssessmentRoomProgress(counts), tween(800), label = "handedIn")
                LinearProgressIndicator(
                    progress = { handedIn },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Color.White, trackColor = Color.White.copy(alpha = 0.25f),
                )
                Text("${counts.submitted}/${counts.enrolled}", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

// ---- Class chips (a room several classes share) -----------------------------------------------------------------------------

/** "All" and one chip per class under the header counters, which stay overall. Not drawn for a room of one class. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FacultyAssessmentRoomClassChips(state: FacultyAssessmentRoomState, room: FacultyAssessmentRoomView, onIntent: (FacultyAssessmentRoomIntent) -> Unit) {
    val groups = facultyAssessmentRoomClassGroups(room)
    if (groups.isEmpty()) return
    // A filter for a class that left the room reads as "All".
    val shownFilter = state.classFilter?.takeIf { filter -> groups.any { it.id == filter } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilterChip(shownFilter == null, { onIntent(FacultyAssessmentRoomIntent.PickClass(null)) }, label = { Text("All") }, colors = brandChipColors(), modifier = Modifier.testTag("room:class:all"))
        for (group in groups) FilterChip(
            shownFilter == group.id, { onIntent(FacultyAssessmentRoomIntent.PickClass(group.id)) }, label = { Text(facultyAssessmentRoomClassChipLabel(group)) },
            colors = brandChipColors(), modifier = Modifier.testTag("room:class:${group.id}"),
        )
    }
}

// ---- Teacher buttons -------------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FacultyAssessmentRoomButtons(state: FacultyAssessmentRoomState, assessment: FacultyAssessmentRoomInfo, onIntent: (FacultyAssessmentRoomIntent) -> Unit) {
    val idle = state.working == null
    var askClose by remember { mutableStateOf(false) }
    val arranging = state.arrangeOrder != null
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!arranging) {
            for (button in facultyAssessmentRoomButtons(assessment)) when (button) {
                FacultyAssessmentRoomButton.Start -> Button({ onIntent(FacultyAssessmentRoomIntent.StartAssessment) }, enabled = idle, modifier = Modifier.testTag("room:start")) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Start for everyone")
                }
                FacultyAssessmentRoomButton.Pause -> OutlinedButton({ onIntent(FacultyAssessmentRoomIntent.Pause) }, enabled = idle, modifier = Modifier.testTag("room:pause")) {
                    Icon(Icons.Rounded.Pause, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Pause")
                }
                FacultyAssessmentRoomButton.Resume -> Button({ onIntent(FacultyAssessmentRoomIntent.Resume) }, enabled = idle, modifier = Modifier.testTag("room:resume")) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Resume")
                }
                FacultyAssessmentRoomButton.Close -> OutlinedButton(
                    { askClose = true }, enabled = idle, modifier = Modifier.testTag("room:close"),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Icon(Icons.Rounded.Close, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Close") }
                FacultyAssessmentRoomButton.Score -> Button({ onIntent(FacultyAssessmentRoomIntent.Score) }, enabled = idle, modifier = Modifier.testTag("room:score")) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Score now")
                }
                FacultyAssessmentRoomButton.MonitorLink -> OutlinedButton({ onIntent(FacultyAssessmentRoomIntent.CopyMonitorLink) }, modifier = Modifier.testTag("room:monitor")) {
                    Icon(Icons.Rounded.Visibility, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Monitor link")
                }
                FacultyAssessmentRoomButton.CopyLink -> OutlinedButton({ onIntent(FacultyAssessmentRoomIntent.CopyLink) }, modifier = Modifier.testTag("room:copy")) {
                    Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Copy link")
                }
            }
            OutlinedButton({ onIntent(FacultyAssessmentRoomIntent.ArrangeSeats) }, enabled = idle, modifier = Modifier.testTag("room:arrange")) {
                Icon(Icons.Rounded.SwapHoriz, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Arrange seats")
            }
        } else {
            Button({ onIntent(FacultyAssessmentRoomIntent.SaveSeats) }, enabled = idle, modifier = Modifier.testTag("room:arrange-save")) { Text("Save seats") }
            TextButton({ onIntent(FacultyAssessmentRoomIntent.CancelArrange) }, modifier = Modifier.testTag("room:arrange-cancel")) { Text("Cancel") }
        }
    }
    if (askClose) AlertDialog(
        onDismissRequest = { askClose = false },
        title = { Text("Close the room?") },
        text = { Text("Closing hands in every answer sheet that is still being answered. Nobody can answer after this.") },
        confirmButton = {
            Button({ askClose = false; onIntent(FacultyAssessmentRoomIntent.Close) }, modifier = Modifier.testTag("room:close-confirm"), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Close the room") }
        },
        dismissButton = { TextButton({ askClose = false }) { Text("Keep it open") } },
    )
}

// ---- The seat grid ---------------------------------------------------------------------------------------------------

@Composable
private fun FacultyAssessmentRoomSeats(
    state: FacultyAssessmentRoomState, room: FacultyAssessmentRoomView, secondsSinceRead: Int, running: Boolean, spotlight: FacultyAssessmentRoomSeatState?, animated: Boolean, onIntent: (FacultyAssessmentRoomIntent) -> Unit,
) {
    val arranging = state.arrangeOrder != null
    val seats = facultyAssessmentRoomSeatsByPlan(room.seats, state.arrangeOrder)
    if (arranging) Text(
        if (state.arrangePick == null) "Tap a seat, then another seat, to swap the two students. Save when the plan is right." else "Now tap the seat to swap with.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
    )
    if (seats.isEmpty()) {
        Text("Nobody is enrolled in this class yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val groups = facultyAssessmentRoomClassGroups(room, seats)
    if (groups.isEmpty()) {
        FacultyAssessmentRoomSeatGrid(seats, room.assessment.seatColumns, state, secondsSinceRead, running, spotlight, animated, onIntent)
        return
    }
    if (arranging) Text("Seats swap only with another seat of the same class.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        for (group in facultyAssessmentRoomVisibleGroups(groups, state.classFilter)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("room:group:${group.id}")) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(group.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(facultyAssessmentRoomGroupLine(group.counts), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (group.seats.isEmpty()) Text("Nobody is enrolled in this class yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else FacultyAssessmentRoomSeatGrid(group.seats, room.assessment.seatColumns, state, secondsSinceRead, running, spotlight, animated, onIntent)
            }
        }
    }
}

@Composable
private fun FacultyAssessmentRoomSeatGrid(
    seats: List<FacultyAssessmentRoomSeat>, seatColumns: Int, state: FacultyAssessmentRoomState, secondsSinceRead: Int, running: Boolean, spotlight: FacultyAssessmentRoomSeatState?, animated: Boolean,
    onIntent: (FacultyAssessmentRoomIntent) -> Unit,
) {
    val arranging = state.arrangeOrder != null
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = minOf(seatColumns.coerceAtLeast(1), (maxWidth / SEAT_MIN_WIDTH_DP.dp).toInt().coerceAtLeast(1))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((rowIndex, rowSeats) in seats.chunked(columns).withIndex()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((columnIndex, seat) in rowSeats.withIndex()) FacultyAssessmentRoomSeatCard(
                    seat, secondsSinceRead, running, picked = state.arrangePick == seat.student.id, index = rowIndex * columns + columnIndex, animated = animated,
                    dim = !facultyAssessmentRoomSpotlit(seat, spotlight), modifier = Modifier.weight(1f),
                ) {
                    onIntent(if (arranging) FacultyAssessmentRoomIntent.ArrangeTap(seat.student.id) else FacultyAssessmentRoomIntent.OpenSeat(seat.student.id))
                }
                // The last row keeps its seats the same width as the rows above.
                repeat(columns - rowSeats.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
