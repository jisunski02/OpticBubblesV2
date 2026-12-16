package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The minutes one tap of "Add time" gives. */
private val ADD_TIME_PRESETS = listOf(5, 10, 15, 30)

/**
 * One student's sheet in the live room: who they are and where they stand, how much they have answered (every answer so far, as bubbles), the clock left to them, what the
 * teacher can do while they answer (give more time, stop or restart their clock, hand their sheet in) and what happened to them, in order, with the time of each.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FacultyAssessmentRoomSeatDialog(
    state: FacultyAssessmentRoomState, seat: FacultyAssessmentRoomSeat, secondsSinceRead: Int, running: Boolean, onIntent: (FacultyAssessmentRoomIntent) -> Unit, showClass: Boolean,
) {
    val session = state.session
    val scheme = MaterialTheme.colorScheme
    val accent = facultyAssessmentRoomAccent(seat.seatState.tone)
    val canAct = facultyAssessmentRoomCanAct(session)
    val idle = state.working == null
    // The minutes typed for "Add time" is throw-away input, kept only while this sheet is open.
    var typedMinutes by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { onIntent(FacultyAssessmentRoomIntent.CloseSeat) },
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Text(seat.student.name.trim().take(1).uppercase(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = accent)
                }
                Column(Modifier.weight(1f)) {
                    Text(seat.student.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val subtitle = listOfNotNull(
                        seat.student.studentNo?.takeIf { it.isNotBlank() }, seat.schoolClass?.name?.takeIf { showClass && it.isNotBlank() },
                    ).joinToString(" · ")
                    if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
                Box(Modifier.testTag("seat:state")) { Pill(seat.seatState.label, accent.copy(alpha = 0.16f), accent) }
            }
        },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()).testTag("seat:dialog"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                state.problem?.let { Text(it, color = scheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("seat:problem")) }
                if (session == null) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                        if (state.sessionLoading) CircularProgressIndicator() else Text("Nothing from this student yet.", color = scheme.onSurfaceVariant)
                    }
                } else {
                    val cells = facultyAssessmentRoomAnswerCells(session.answers, session.total)
                    val answered = cells.count { it.letter != null }
                    val secondsNow = facultyAssessmentRoomSecondsNow(session.secondsLeft, secondsSinceRead, running && facultyAssessmentRoomTicks(session.seatState, session.timerPaused))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SeatFigure("$answered/${cells.size}", "Answered", Modifier.weight(1f).testTag("seat:answered"))
                        SeatFigure(
                            if (session.timerPaused) "Paused" else facultyAssessmentRoomClock(secondsNow), "Time left", Modifier.weight(1f).testTag("seat:clock"),
                        )
                    }
                    if (session.away) Text("On another tab or app right now.", color = Color(0xFFDC2626), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    session.submittedAt?.let { at ->
                        val reason = session.submitReason?.takeIf { it.isNotBlank() }?.replace('_', ' ')?.replaceFirstChar { it.uppercaseChar() }
                        Text(
                            "Handed in ${facultyAssessmentRoomTimeLabel(facultyAssessmentRoomTimeOfDay(at))}" + (reason?.let { " · $it" } ?: "") + if (session.syncedLate) " · synced late" else "",
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    // Every answer so far, as bubbles: a chosen letter is filled, a blank one is an empty ring.
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("seat:answers")) {
                        for (cell in cells) {
                            val filled = cell.letter != null
                            Box(
                                Modifier.size(36.dp).clip(CircleShape).then(
                                    if (filled) Modifier.background(scheme.primary) else Modifier.border(1.5.dp, scheme.outlineVariant, CircleShape),
                                ).testTag("seat:answer:${cell.itemNo}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(cell.letter ?: "${cell.itemNo}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (filled) scheme.onPrimary else scheme.outline)
                            }
                        }
                    }

                    if (canAct) {
                        Text("Give time", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (minutes in ADD_TIME_PRESETS) OutlinedButton(
                                onClick = { onIntent(FacultyAssessmentRoomIntent.AddTime(minutes)) }, enabled = idle, modifier = Modifier.testTag("seat:addtime:$minutes"),
                            ) { Icon(Icons.Rounded.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("$minutes min") }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                typedMinutes, { typedMinutes = it.filter { char -> char.isDigit() }.take(3) }, label = { Text("Minutes") }, singleLine = true,
                                shape = MaterialTheme.shapes.large, modifier = Modifier.weight(1f).testTag("seat:minutes"),
                            )
                            Button(
                                onClick = { facultyAssessmentRoomMinutes(typedMinutes)?.let { minutes -> onIntent(FacultyAssessmentRoomIntent.AddTime(minutes)); typedMinutes = "" } },
                                enabled = idle && facultyAssessmentRoomMinutes(typedMinutes) != null, modifier = Modifier.testTag("seat:addtime:custom"),
                            ) { Text("Add") }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (session.timerPaused) Button({ onIntent(FacultyAssessmentRoomIntent.ResumeTimer) }, enabled = idle, modifier = Modifier.testTag("seat:timer-resume")) {
                                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Resume the clock")
                            } else OutlinedButton({ onIntent(FacultyAssessmentRoomIntent.PauseTimer) }, enabled = idle, modifier = Modifier.testTag("seat:timer-pause")) {
                                Icon(Icons.Rounded.Pause, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Pause the clock")
                            }
                            OutlinedButton(
                                { onIntent(FacultyAssessmentRoomIntent.AskSubmit) }, enabled = idle, modifier = Modifier.testTag("seat:submit"),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
                            ) { Icon(Icons.Rounded.Send, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Submit now") }
                        }
                    }

                    if (session.events.isNotEmpty()) {
                        Text("What happened", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Column(Modifier.testTag("seat:events")) {
                            session.events.forEachIndexed { index, event ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.width(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(if (index == session.events.lastIndex) accent else scheme.outline))
                                        if (index < session.events.lastIndex) Box(Modifier.width(2.dp).height(22.dp).background(scheme.outlineVariant))
                                    }
                                    Row(Modifier.weight(1f).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(facultyAssessmentRoomEventLabel(event), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                        event.at?.let { Text(facultyAssessmentRoomTimeLabel(facultyAssessmentRoomTimeOfDay(it)), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ onIntent(FacultyAssessmentRoomIntent.CloseSeat) }, modifier = Modifier.testTag("seat:close")) { Text("Done") } },
    )
    if (state.confirmSubmit) AlertDialog(
        onDismissRequest = { onIntent(FacultyAssessmentRoomIntent.CancelSubmit) },
        title = { Text("Submit ${facultyAssessmentRoomShortName(seat.student.name)}'s sheet?") },
        text = { Text("Their answers so far are handed in and they cannot answer any more.") },
        confirmButton = {
            Button(
                { onIntent(FacultyAssessmentRoomIntent.ConfirmSubmit) }, enabled = idle, modifier = Modifier.testTag("seat:submit-confirm"),
                colors = ButtonDefaults.buttonColors(containerColor = scheme.error),
            ) { Text("Submit now") }
        },
        dismissButton = { TextButton({ onIntent(FacultyAssessmentRoomIntent.CancelSubmit) }) { Text("Not yet") } },
    )
}

/** A small tile: a big figure and what it is. */
@Composable
private fun SeatFigure(figure: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(figure, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
