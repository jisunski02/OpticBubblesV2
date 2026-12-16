package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jaysonguillen.opticbubbles.ui.theme.status
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// The motion of the live room. Every animation here answers something that happened: a student arriving, starting, handing in, losing signal or coming back is told
// by a ring that bursts out of their seat, a bounce, a shake or a pop, by a line in the live feed and by the counters; the seats that are only waiting breathe.
// `animated` is false in a test, so nothing runs forever there.

/** The newest things that happened, newest first (at most [limit]), found each time the room is read again. The first read is the starting point and tells nothing. */
@Composable
internal fun rememberFacultyAssessmentRoomMoments(room: FacultyAssessmentRoomView?, limit: Int = 3): List<FacultyAssessmentRoomMoment> {
    var previous by remember { mutableStateOf<Map<String, FacultyAssessmentRoomSeatState>?>(null) }
    var nextKey by remember { mutableLongStateOf(0L) }
    var recent by remember { mutableStateOf<List<FacultyAssessmentRoomMoment>>(emptyList()) }
    LaunchedEffect(room) {
        val seats = room?.seats ?: return@LaunchedEffect
        val before = previous
        if (before != null) {
            val found = facultyAssessmentRoomMomentsBetween(before, seats, nextKey)
            if (found.isNotEmpty()) {
                nextKey += found.size
                recent = (found.reversed() + recent).take(limit)
            }
        }
        previous = seats.associate { it.student.id to it.seatState }
    }
    return recent
}

private fun facultyAssessmentRoomMomentIcon(kind: FacultyAssessmentRoomMomentKind): ImageVector = when (kind) {
    FacultyAssessmentRoomMomentKind.Joined -> Icons.Rounded.PersonAdd
    FacultyAssessmentRoomMomentKind.Started -> Icons.Rounded.PlayArrow
    FacultyAssessmentRoomMomentKind.Submitted -> Icons.Rounded.CheckCircle
    FacultyAssessmentRoomMomentKind.Dropped -> Icons.Rounded.WifiOff
    FacultyAssessmentRoomMomentKind.Back -> Icons.Rounded.Wifi
    FacultyAssessmentRoomMomentKind.Everyone -> Icons.Rounded.Celebration
}

@Composable
private fun facultyAssessmentRoomMomentColor(kind: FacultyAssessmentRoomMomentKind): Color = when (kind) {
    FacultyAssessmentRoomMomentKind.Joined -> Color(0xFF2F7BEA)
    FacultyAssessmentRoomMomentKind.Started -> MaterialTheme.colorScheme.primary
    FacultyAssessmentRoomMomentKind.Submitted, FacultyAssessmentRoomMomentKind.Everyone -> MaterialTheme.status.good
    FacultyAssessmentRoomMomentKind.Dropped -> MaterialTheme.colorScheme.error
    FacultyAssessmentRoomMomentKind.Back -> MaterialTheme.status.warn
}

/**
 * "Live": a pulsing dot and the last few things that happened, the newest on top. Each line drops in with a little bounce and the older ones fade; the card grows and
 * shrinks smoothly as lines come and go. With nothing to tell yet it is just the dot.
 */
@Composable
internal fun FacultyAssessmentRoomLive(moments: List<FacultyAssessmentRoomMoment>, live: Boolean, animated: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val pulse = if (animated && live) rememberInfiniteTransition(label = "live").animateFloat(0.3f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "dot").value else 1f
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(scheme.surfaceContainerLow).padding(horizontal = 14.dp, vertical = 10.dp).animateContentSize(spring(dampingRatio = 0.8f))
            .testTag("room:live"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(10.dp).graphicsLayer { alpha = pulse; scaleX = 0.7f + 0.3f * pulse; scaleY = 0.7f + 0.3f * pulse }.clip(CircleShape).background(if (live) scheme.error else scheme.outline))
            Text("Activity", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = scheme.onSurfaceVariant)
        }
        moments.forEachIndexed { index, moment ->
            androidx.compose.runtime.key(moment.key) {
                val visible = remember { MutableTransitionState(!animated).apply { targetState = true } }
                AnimatedVisibility(
                    visibleState = visible,
                    enter = slideInVertically(spring(dampingRatio = 0.5f, stiffness = 380f)) { -it } + fadeIn(tween(200)) + scaleIn(spring(dampingRatio = 0.6f), initialScale = 0.85f),
                    exit = fadeOut(tween(150)),
                ) {
                    val color = facultyAssessmentRoomMomentColor(moment.kind)
                    Row(
                        Modifier.fillMaxWidth().graphicsLayer { alpha = 1f - 0.28f * index }.clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("room:moment:${moment.kind.name}"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(facultyAssessmentRoomMomentIcon(moment.kind), null, Modifier.size(20.dp), tint = color)
                        Text(facultyAssessmentRoomMomentLine(moment), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** A counter that counts up (or down) to its number and gives a little pop when it grows. */
@Composable
internal fun FacultyAssessmentRoomCount(number: Int, tag: String) {
    val shown by animateIntAsState(number, tween(700), label = "count")
    val pop = remember { Animatable(1f) }
    var last by remember { mutableIntStateOf(number) }
    LaunchedEffect(number) {
        if (number > last) { pop.animateTo(1.35f, tween(120)); pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 380f)) }
        last = number
    }
    Text(
        "$shown", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }.testTag(tag),
    )
}

/** Chips for the states in need of a look (idle, no signal, closed the page), shown only while somebody is in one; tapping one spotlights those seats and a second tap lets go. */
@Composable
internal fun FacultyAssessmentRoomSpotlight(
    seats: List<FacultyAssessmentRoomSeat>, spotlight: FacultyAssessmentRoomSeatState?, onPick: (FacultyAssessmentRoomSeatState?) -> Unit,
) {
    val chips = facultyAssessmentRoomSpotlightChips(seats)
    if (chips.isEmpty()) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((state, count) in chips) {
            val accent = facultyAssessmentRoomAccent(state.tone)
            FilterChip(
                spotlight == state, { onPick(if (spotlight == state) null else state) },
                label = { Text("${state.label} $count") },
                leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(accent)) },
                colors = brandChipColors(), modifier = Modifier.testTag("room:spot:${state.code}"),
            )
        }
    }
}

// ---- The seat ----------------------------------------------------------------------------------------------------------

private val Gold = Color(0xFFFFC107)

/**
 * One student's seat. It pops in when the room opens (each a little after the one before), changes colour smoothly as the student moves between states, and reacts to a
 * change: a ring bursts out and the card bounces for anyone arriving or starting, confetti flies for a hand-in, and the card shakes when the signal is lost. While a
 * student answers the border glows, a waiting student's hourglass rocks, and a card is pressed in a little under the finger. [dim] fades a seat that a spotlight is not on.
 */
@Composable
internal fun FacultyAssessmentRoomSeatCard(
    seat: FacultyAssessmentRoomSeat, secondsSinceRead: Int, running: Boolean, picked: Boolean, index: Int, animated: Boolean, dim: Boolean, modifier: Modifier, onClick: () -> Unit,
) {
    val seatState = seat.seatState
    val tone = facultyAssessmentRoomAccent(seatState.tone)
    val accent by animateColorAsState(tone, tween(450), label = "accent")
    val surface = MaterialTheme.colorScheme.surface
    val container by animateColorAsState(if (seatState == FacultyAssessmentRoomSeatState.Empty) surface else tone.copy(alpha = 0.14f).compositeOver(surface), tween(450), label = "container")
    val dimAlpha by animateFloatAsState(if (dim) 0.28f else 1f, tween(300), label = "dim")

    val entrance = remember { Animatable(if (animated) 0f else 1f) }
    LaunchedEffect(Unit) { if (animated) { delay(index * 40L); entrance.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 300f)) } }

    val burst = remember { Animatable(1f) }
    val bounce = remember { Animatable(1f) }
    val shake = remember { Animatable(0f) }
    var shownState by remember { mutableStateOf(seatState) }
    LaunchedEffect(seatState) {
        val before = shownState
        shownState = seatState
        if (before == seatState) return@LaunchedEffect
        launch { burst.snapTo(0f); burst.animateTo(1f, tween(if (seatState == FacultyAssessmentRoomSeatState.Submitted) 1100 else 800, easing = LinearOutSlowInEasing)) }
        launch { bounce.animateTo(1.12f, tween(110)); bounce.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 380f)) }
        if (seatState == FacultyAssessmentRoomSeatState.Disconnected || seatState == FacultyAssessmentRoomSeatState.Left) launch {
            shake.animateTo(0f, keyframes { durationMillis = 500; 0f at 0; 10f at 90; -10f at 180; 7f at 270; -5f at 360; 0f at 500 })
        }
    }

    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val pressScale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "press")

    val breathe = if (animated && (seatState == FacultyAssessmentRoomSeatState.Answering || seatState == FacultyAssessmentRoomSeatState.Idle)) {
        rememberInfiniteTransition(label = "seat").animateFloat(0.25f, 0.85f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "glow").value
    } else 1f
    val border = when {
        picked -> BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
        seatState == FacultyAssessmentRoomSeatState.Empty -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        // A student who is on another tab or app right now stands out in red.
        seat.away -> BorderStroke(3.dp, Color(0xFFDC2626))
        seatState == FacultyAssessmentRoomSeatState.Answering || seatState == FacultyAssessmentRoomSeatState.Idle -> BorderStroke(2.dp, accent.copy(alpha = breathe))
        seatState == FacultyAssessmentRoomSeatState.Submitted -> BorderStroke(2.dp, accent.copy(alpha = 0.8f))
        else -> BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    }
    val shape = RoundedCornerShape(18.dp)
    val secondsNow = facultyAssessmentRoomSecondsNow(seat.secondsLeft, secondsSinceRead, running && facultyAssessmentRoomTicks(seatState, seat.timerPaused))

    Box(modifier.height(118.dp)) {
        Column(
            Modifier.matchParentSize()
                .graphicsLayer {
                    val scale = (0.7f + 0.3f * entrance.value) * bounce.value * pressScale
                    scaleX = scale; scaleY = scale
                    alpha = entrance.value.coerceIn(0f, 1f) * dimAlpha
                    translationX = shake.value.dp.toPx()
                }
                .testTag("seat:${seat.student.id}").clip(shape).background(container).border(border, shape)
                .clickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(seat.arrivalRank?.let { "#$it" } ?: "", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = accent)
                // Only while the student is on another tab or app right now; how many times they left is not shown.
                if (seat.away) {
                    val blink = if (animated) rememberInfiniteTransition(label = "away").animateFloat(0.5f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "blink").value else 1f
                    Box(
                        Modifier.graphicsLayer { alpha = blink }.clip(CircleShape).background(Color(0xFFDC2626)).padding(horizontal = 6.dp, vertical = 1.dp).testTag("seat:away:${seat.student.id}"),
                    ) { Text("Away", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White) }
                }
                seat.finishRank?.let { rank ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(11.dp), tint = accent)
                        Text("$rank", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = accent)
                    }
                }
            }
            FacultyAssessmentRoomSeatMark(seat, accent, animated)
            Text(facultyAssessmentRoomShortName(seat.student.name), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val line = when (seatState) {
                FacultyAssessmentRoomSeatState.Empty -> "Not here"
                FacultyAssessmentRoomSeatState.Waiting -> "In the lobby"
                FacultyAssessmentRoomSeatState.Answering, FacultyAssessmentRoomSeatState.Idle ->
                    if (seat.timerPaused) "Paused · ${facultyAssessmentRoomClock(secondsNow)}" else if (seatState == FacultyAssessmentRoomSeatState.Idle) "Idle · ${facultyAssessmentRoomClock(secondsNow)}" else facultyAssessmentRoomClock(secondsNow)
                FacultyAssessmentRoomSeatState.Left -> "Closed the page" + (secondsNow?.let { " · ${facultyAssessmentRoomClock(it)}" } ?: "")
                FacultyAssessmentRoomSeatState.Disconnected -> facultyAssessmentRoomOfflineLabel((seat.offlineSeconds ?: 0) + if (running) secondsSinceRead else 0)
                FacultyAssessmentRoomSeatState.Submitted -> seat.score?.let { "Scored ${it.correct}/${it.total}" } ?: if (seat.syncedLate) "Done · synced late" else "Handed in"
            }
            Text(line, style = MaterialTheme.typography.labelSmall, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
        // The burst is drawn over the card and past its edges, and is gone as soon as it finishes.
        if (burst.value < 1f) Canvas(Modifier.matchParentSize()) {
            val progress = burst.value
            val reach = size.minDimension
            val center = Offset(size.width / 2, size.height / 2)
            drawCircle(tone, radius = reach * (0.2f + 0.75f * progress), center = center, alpha = (1f - progress) * 0.7f, style = Stroke(3.dp.toPx()))
            drawCircle(tone, radius = reach * (0.1f + 0.45f * progress), center = center, alpha = (1f - progress) * 0.22f)
            if (seatState == FacultyAssessmentRoomSeatState.Submitted) for (particle in 0 until 14) {
                val angle = particle * (2 * PI / 14)
                val distance = reach * (0.25f + 0.85f * progress)
                val color = when (particle % 3) { 0 -> tone; 1 -> Gold; else -> Color.White }
                drawCircle(color, radius = 4.dp.toPx() * (1f - progress), center = Offset(center.x + (cos(angle) * distance).toFloat(), center.y + (sin(angle) * distance).toFloat() * 0.8f), alpha = 1f - progress)
            }
        }
    }
}

/** The picture in the middle of a seat: a progress ring that fills smoothly for someone answering, and an icon for every other state, each morphing into the next. */
@Composable
private fun FacultyAssessmentRoomSeatMark(seat: FacultyAssessmentRoomSeat, accent: Color, animated: Boolean) {
    AnimatedContent(
        targetState = seat.seatState,
        transitionSpec = { (scaleIn(spring(dampingRatio = 0.45f, stiffness = 420f), initialScale = 0.3f) + fadeIn(tween(160))) togetherWith (scaleOut(tween(140), targetScale = 0.4f) + fadeOut(tween(120))) },
        label = "mark",
    ) { seatState ->
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            when (seatState) {
                FacultyAssessmentRoomSeatState.Answering -> {
                    val progress by animateFloatAsState(facultyAssessmentRoomSeatProgress(seat.answered, seat.total), tween(700), label = "ring")
                    Canvas(Modifier.size(40.dp)) {
                        val thickness = 4.dp.toPx()
                        val inset = thickness / 2
                        val arcSize = Size(size.width - thickness, size.height - thickness)
                        drawArc(accent.copy(alpha = 0.2f), -90f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(thickness))
                        drawArc(accent, -90f, 360f * progress, false, Offset(inset, inset), arcSize, style = Stroke(thickness, cap = StrokeCap.Round))
                    }
                    Text("${seat.answered}/${seat.total}", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
                }
                FacultyAssessmentRoomSeatState.Submitted -> Box(Modifier.size(32.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, seatState.label, Modifier.size(20.dp), tint = Color.White)
                }
                else -> {
                    val icon = when (seatState) {
                        FacultyAssessmentRoomSeatState.Empty -> Icons.Rounded.PersonOutline
                        FacultyAssessmentRoomSeatState.Waiting -> Icons.Rounded.HourglassEmpty
                        FacultyAssessmentRoomSeatState.Idle -> Icons.Rounded.Schedule
                        FacultyAssessmentRoomSeatState.Disconnected -> Icons.Rounded.WifiOff
                        FacultyAssessmentRoomSeatState.Left -> Icons.AutoMirrored.Rounded.ExitToApp
                        else -> Icons.Rounded.Check
                    }
                    // The hourglass rocks while a student waits in the lobby, and a lost signal blinks.
                    val motion = if (animated && (seatState == FacultyAssessmentRoomSeatState.Waiting || seatState == FacultyAssessmentRoomSeatState.Disconnected)) {
                        rememberInfiniteTransition(label = "icon").animateFloat(0f, 1f, infiniteRepeatable(tween(if (seatState == FacultyAssessmentRoomSeatState.Waiting) 900 else 700), RepeatMode.Reverse), label = "icon").value
                    } else 0f
                    Icon(
                        icon, seatState.label,
                        Modifier.size(28.dp).graphicsLayer {
                            if (seatState == FacultyAssessmentRoomSeatState.Waiting) rotationZ = (motion - 0.5f) * 40f
                            if (seatState == FacultyAssessmentRoomSeatState.Disconnected) alpha = 1f - 0.6f * motion
                        },
                        tint = accent,
                    )
                }
            }
        }
    }
}
