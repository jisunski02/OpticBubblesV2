package dev.jaysonguillen.opticbubbles.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The teacher's virtual room for one online assessment: who is here, who is answering, who has finished, and the buttons that run the room. The school's server owns the
// clock and the rules (a student's deadline, the grace for a dropped connection); this file holds the words, the ordering and the arithmetic the screen needs.

/** How long a teacher may give one student in a single tap of "Add time". */
const val FACULTY_ASSESSMENT_ROOM_MAX_ADD_MINUTES = 180

/** What colour family a seat is drawn in; the screen turns each into a real colour so the rule stays testable here. */
enum class FacultyAssessmentRoomTone { Grey, Amber, Blue, Orange, Red, Green }

/** Where a student stands, as the server names it. An unknown word is treated as "not here" rather than breaking the room. */
enum class FacultyAssessmentRoomSeatState(val code: String, val label: String, val tone: FacultyAssessmentRoomTone) {
    Empty("empty", "Not here", FacultyAssessmentRoomTone.Grey),
    Waiting("waiting", "In the lobby", FacultyAssessmentRoomTone.Amber),
    Answering("answering", "Answering", FacultyAssessmentRoomTone.Blue),
    Idle("idle", "Idle", FacultyAssessmentRoomTone.Orange),
    // The server cannot tell a lost connection from a dead phone or a force-closed page, so it says only that the page went quiet: "No signal".
    Disconnected("disconnected", "No signal", FacultyAssessmentRoomTone.Red),
    // The page itself said it was closing (the browser or tab was closed): a different thing from going quiet.
    Left("left", "Left", FacultyAssessmentRoomTone.Red),
    Submitted("submitted", "Submitted", FacultyAssessmentRoomTone.Green);

    /** The student has begun and not yet handed in, so the clock is running for them. */
    val ongoing: Boolean get() = this == Answering || this == Idle || this == Disconnected

    companion object {
        fun fromCode(code: String): FacultyAssessmentRoomSeatState = entries.firstOrNull { it.code == code } ?: Empty
    }
}

enum class FacultyAssessmentRoomStatus { Draft, Open, Closed }

@Serializable
data class FacultyAssessmentRoomStudent(
    val id: String,
    val name: String = "",
    @SerialName("student_no") val studentNo: String? = null,
)

@Serializable
data class FacultyAssessmentRoomCounts(
    val enrolled: Int = 0,
    @SerialName("not_here") val notHere: Int = 0,
    val waiting: Int = 0,
    val ongoing: Int = 0,
    val submitted: Int = 0,
    /** Students answering who have left the assessment page right now (another tab or app). */
    val away: Int = 0,
    /** Students who closed the assessment page (only the per-class counts carry it). */
    val left: Int = 0,
)

/** The class a seat or a session belongs to, in a room that several classes share. */
@Serializable data class FacultyAssessmentRoomClassRef(val id: String = "", val name: String = "")

/**
 * One class of the room. The room's own list gives [counts]; the assessment's list gives only [enrolled], so [counts] is null there and [enrolledCount] reads either.
 */
@Serializable
data class FacultyAssessmentRoomClassInfo(val id: String, val name: String = "", val enrolled: Int = 0, val counts: FacultyAssessmentRoomCounts? = null) {
    val enrolledCount: Int get() = counts?.enrolled ?: enrolled
}

@Serializable data class FacultyAssessmentRoomLink(val url: String = "")

@Serializable
data class FacultyAssessmentRoomInfo(
    val id: String = "",
    val title: String = "",
    val status: String = "draft",
    @SerialName("start_mode") val startMode: String = "together",
    @SerialName("time_limit_minutes") val timeLimitMinutes: Int = 0,
    @SerialName("seat_columns") val seatColumns: Int = 5,
    @SerialName("started_at") val startedAt: String? = null,
    val paused: Boolean = false,
    val link: FacultyAssessmentRoomLink? = null,
    val counts: FacultyAssessmentRoomCounts = FacultyAssessmentRoomCounts(),
    /** The classes sharing this room (id, name, enrolled); empty from an older server or for one class. */
    val classes: List<FacultyAssessmentRoomClassInfo> = emptyList(),
) {
    val roomStatus: FacultyAssessmentRoomStatus
        get() = when (status) {
            "open" -> FacultyAssessmentRoomStatus.Open
            "closed" -> FacultyAssessmentRoomStatus.Closed
            else -> FacultyAssessmentRoomStatus.Draft
        }
    val started: Boolean get() = startedAt != null
    val startsTogether: Boolean get() = startMode != "anytime"
}

@Serializable
data class FacultyAssessmentRoomSeat(
    val position: Int = 0,
    val student: FacultyAssessmentRoomStudent,
    val state: String = "empty",
    val answered: Int = 0,
    val total: Int = 0,
    @SerialName("joined_at") val joinedAt: String? = null,
    @SerialName("arrival_rank") val arrivalRank: Int? = null,
    @SerialName("finish_rank") val finishRank: Int? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
    @SerialName("seconds_left") val secondsLeft: Int? = null,
    @SerialName("synced_late") val syncedLate: Boolean = false,
    @SerialName("offline_seconds") val offlineSeconds: Int? = null,
    /** Set once the teacher has scored the sheet: how many items were right. */
    val score: FacultyAssessmentRoomSeatScore? = null,
    /** Whether the student is on another tab or app right now (only that: how often they left is not shown). */
    val away: Boolean = false,
    /** The teacher stopped this one student's clock. */
    @SerialName("timer_paused") val timerPaused: Boolean = false,
    /** The class this student belongs to; null from an older server. */
    @SerialName("class") val schoolClass: FacultyAssessmentRoomClassRef? = null,
) {
    val seatState: FacultyAssessmentRoomSeatState get() = FacultyAssessmentRoomSeatState.fromCode(state)
}

/** A scored sheet's result on a seat. */
@Serializable data class FacultyAssessmentRoomSeatScore(val correct: Int = 0, val total: Int = 0)

/** The whole room as one read: the assessment, every seat, and the server's clock. */
@Serializable
data class FacultyAssessmentRoomView(
    val assessment: FacultyAssessmentRoomInfo = FacultyAssessmentRoomInfo(),
    val seats: List<FacultyAssessmentRoomSeat> = emptyList(),
    @SerialName("server_time") val serverTime: String = "",
    /** The room's classes with their own counters (several classes in one room); empty for one class. */
    val classes: List<FacultyAssessmentRoomClassInfo> = emptyList(),
)

@Serializable
data class FacultyAssessmentRoomEvent(
    val kind: String = "",
    /** The server may send a word, a number or nothing here, so it is kept loose and shown as text. */
    val detail: JsonElement? = null,
    val at: String? = null,
)

/** One student's session: every answer so far (the teacher sees them all, even while the student is still answering) and what happened, in order. */
@Serializable
data class FacultyAssessmentRoomSession(
    val student: FacultyAssessmentRoomStudent,
    val state: String = "empty",
    val answers: String = "",
    val total: Int = 0,
    @SerialName("seconds_left") val secondsLeft: Int? = null,
    @SerialName("joined_at") val joinedAt: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("submitted_at") val submittedAt: String? = null,
    @SerialName("submit_reason") val submitReason: String? = null,
    @SerialName("synced_late") val syncedLate: Boolean = false,
    val events: List<FacultyAssessmentRoomEvent> = emptyList(),
    val away: Boolean = false,
    @SerialName("timer_paused") val timerPaused: Boolean = false,
    @SerialName("class") val schoolClass: FacultyAssessmentRoomClassRef? = null,
) {
    val seatState: FacultyAssessmentRoomSeatState get() = FacultyAssessmentRoomSeatState.fromCode(state)
}

// ---- Rules ------------------------------------------------------------------------------------------------------------

/** The teacher buttons across the top of the room. */
enum class FacultyAssessmentRoomButton { Start, Pause, Resume, Close, Score, CopyLink, MonitorLink }

/**
 * Which buttons fit where the room stands. Only an open assessment is run (start, pause, resume, close); "together" waits for Start, and Start is offered only until it has
 * been pressed; a paused room offers Resume instead of Pause; Score appears once somebody has handed in, also after the room is closed; the link is offered while there is one.
 */
fun facultyAssessmentRoomButtons(assessment: FacultyAssessmentRoomInfo): List<FacultyAssessmentRoomButton> {
    val buttons = mutableListOf<FacultyAssessmentRoomButton>()
    if (assessment.roomStatus == FacultyAssessmentRoomStatus.Open) {
        when {
            assessment.paused -> buttons += FacultyAssessmentRoomButton.Resume
            assessment.startsTogether && !assessment.started -> buttons += FacultyAssessmentRoomButton.Start
            else -> buttons += FacultyAssessmentRoomButton.Pause
        }
        buttons += FacultyAssessmentRoomButton.Close
    }
    if (assessment.roomStatus != FacultyAssessmentRoomStatus.Draft && assessment.counts.submitted > 0) buttons += FacultyAssessmentRoomButton.Score
    if (assessment.roomStatus == FacultyAssessmentRoomStatus.Open && assessment.link != null) buttons += FacultyAssessmentRoomButton.CopyLink
    // The read-only link for another faculty member who watches the room for her.
    if (assessment.roomStatus == FacultyAssessmentRoomStatus.Open) buttons += FacultyAssessmentRoomButton.MonitorLink
    return buttons
}

/** The chip in the header: "Open", "Paused", "Closed" (or "Draft" before the link has been issued). */
fun facultyAssessmentRoomStatusLabel(assessment: FacultyAssessmentRoomInfo): String = when {
    assessment.roomStatus == FacultyAssessmentRoomStatus.Closed -> "Closed"
    assessment.roomStatus == FacultyAssessmentRoomStatus.Draft -> "Draft"
    assessment.paused -> "Paused"
    else -> "Open"
}

/** "45 min", "1 h", "1 h 30 min". */
fun facultyAssessmentRoomLimitLabel(minutes: Int): String = when {
    minutes <= 0 -> "No time limit"
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

/** The big counters, in the order they are shown: label and number. */
fun facultyAssessmentRoomCounters(counts: FacultyAssessmentRoomCounts): List<Pair<String, Int>> =
    listOf("Not here" to counts.notHere, "In lobby" to counts.waiting, "Answering" to counts.ongoing, "Submitted" to counts.submitted) +
        // Shown only while someone is away, so a quiet room stays quiet.
        (if (counts.away > 0) listOf("Away" to counts.away) else emptyList())

/** How far along the class is: handed in over enrolled, between 0 and 1 (0 when nobody is enrolled). */
fun facultyAssessmentRoomProgress(counts: FacultyAssessmentRoomCounts): Float =
    if (counts.enrolled <= 0) 0f else (counts.submitted.toFloat() / counts.enrolled).coerceIn(0f, 1f)

/** One student's ring: answered over total, between 0 and 1. */
fun facultyAssessmentRoomSeatProgress(answered: Int, total: Int): Float =
    if (total <= 0) 0f else (answered.toFloat() / total).coerceIn(0f, 1f)

/** The countdown on a seat: "12:05", or "time is up" at zero; a student with no clock yet shows dashes. */
fun facultyAssessmentRoomClock(secondsLeft: Int?): String {
    if (secondsLeft == null) return "--:--"
    if (secondsLeft <= 0) return "time is up"
    return "${(secondsLeft / 60).toString().padStart(2, '0')}:${(secondsLeft % 60).toString().padStart(2, '0')}"
}

/**
 * The seconds to show right now: the last value the server sent, less the seconds that have passed since it was read. It only counts down while the room is running
 * ([ticking]); a paused room, or a student who has not begun, keeps the server's number. Never below zero.
 */
fun facultyAssessmentRoomSecondsNow(secondsLeft: Int?, secondsSinceRead: Int, ticking: Boolean): Int? =
    if (secondsLeft == null) null else if (ticking) (secondsLeft - secondsSinceRead).coerceAtLeast(0) else secondsLeft

/** "no signal 1:20": how long a student's page has been quiet (it grows as the seconds pass). */
fun facultyAssessmentRoomOfflineLabel(offlineSeconds: Int): String =
    "no signal ${offlineSeconds.coerceAtLeast(0) / 60}:${(offlineSeconds.coerceAtLeast(0) % 60).toString().padStart(2, '0')}"

/**
 * A short name that fits a seat: "Ana C." Names come as "Ana Cruz" or as "Cruz, Ana"; a name of one word stays as it is, and a blank name shows a dash.
 */
fun facultyAssessmentRoomShortName(fullName: String): String {
    val trimmed = fullName.trim()
    if (trimmed.isEmpty()) return "-"
    val first: String
    val last: String
    if (trimmed.contains(',')) {
        last = trimmed.substringBefore(',').trim()
        first = trimmed.substringAfter(',').trim().substringBefore(' ')
    } else {
        val words = trimmed.split(Regex("\\s+"))
        first = words.first()
        last = if (words.size > 1) words.last() else ""
    }
    val displayFirst = first.ifEmpty { last }
    val initial = if (first.isEmpty()) "" else last.firstOrNull()?.uppercaseChar()?.let { " $it." }.orEmpty()
    return displayFirst + initial
}

/** The time of day out of the server's stamp ("2026-12-11T08:02:15Z" or "2026-12-11 08:02:15" becomes "08:02:15"); something else is shown as it came. */
fun facultyAssessmentRoomTimeOfDay(stamp: String?): String {
    if (stamp.isNullOrBlank()) return ""
    val clock = stamp.substringAfter('T', stamp.substringAfter(' ', stamp))
    return clock.substringBefore('.').trimEnd('Z').substringBefore('+').take(8)
}

/** A clock time as people read it on a phone: "08:01:15" becomes "8:01AM" and "14:21:09" becomes "2:21PM". Something that is not a time is shown as it came. */
fun facultyAssessmentRoomTimeLabel(clock: String): String {
    val parts = clock.trim().split(':')
    val hour = parts.getOrNull(0)?.toIntOrNull() ?: return clock
    val minute = parts.getOrNull(1)?.toIntOrNull() ?: return clock
    if (hour !in 0..23 || minute !in 0..59) return clock
    val shownHour = if (hour % 12 == 0) 12 else hour % 12
    return "$shownHour:${minute.toString().padStart(2, '0')}${if (hour < 12) "AM" else "PM"}"
}

/** A line of the arrival or finishing list. [classLabel] is the short class name, filled only when several classes share the room. */
data class FacultyAssessmentRoomOrderEntry(val rank: Int, val studentId: String, val name: String, val detail: String, val classLabel: String = "")

/** Longest a class name gets beside a student's name before it is cut with an ellipsis, so a long name does not push the time off the line. */
private const val ROOM_SHORT_CLASS_LENGTH = 16

/** A class name short enough to sit beside a student's name: "English 1" stays, a very long one is cut. */
fun facultyAssessmentRoomShortClass(className: String): String {
    val trimmed = className.trim()
    return if (trimmed.length <= ROOM_SHORT_CLASS_LENGTH) trimmed else trimmed.take(ROOM_SHORT_CLASS_LENGTH - 1).trimEnd() + "…"
}

private fun FacultyAssessmentRoomSeat.classLabelIf(withClass: Boolean): String =
    if (withClass) schoolClass?.name?.let { facultyAssessmentRoomShortClass(it) }.orEmpty() else ""

/** Who came into the room first, in order, with the time they arrived. [withClass] adds each student's class (a room shared by several classes). */
fun facultyAssessmentRoomArrivals(seats: List<FacultyAssessmentRoomSeat>, withClass: Boolean = false): List<FacultyAssessmentRoomOrderEntry> =
    seats.filter { it.arrivalRank != null }.sortedBy { it.arrivalRank }
        .map {
            FacultyAssessmentRoomOrderEntry(
                it.arrivalRank ?: 0, it.student.id, facultyAssessmentRoomShortName(it.student.name), facultyAssessmentRoomTimeOfDay(it.joinedAt), it.classLabelIf(withClass),
            )
        }

/** Who handed in first, in order, with how much they had answered. */
fun facultyAssessmentRoomFinishers(seats: List<FacultyAssessmentRoomSeat>, withClass: Boolean = false): List<FacultyAssessmentRoomOrderEntry> =
    seats.filter { it.finishRank != null }.sortedBy { it.finishRank }
        .map {
            val answered = "${it.answered} of ${it.total} answered" + if (it.syncedLate) " · synced late" else ""
            FacultyAssessmentRoomOrderEntry(it.finishRank ?: 0, it.student.id, facultyAssessmentRoomShortName(it.student.name), answered, it.classLabelIf(withClass))
        }

// ---- Several classes in one room ------------------------------------------------------------------------------------------

/** The classes of a room: its own list when it has one, else the assessment's. Fewer than two means a room of one class, which looks exactly as it always did. */
fun facultyAssessmentRoomClasses(room: FacultyAssessmentRoomView): List<FacultyAssessmentRoomClassInfo> =
    room.classes.ifEmpty { room.assessment.classes }

fun facultyAssessmentRoomIsShared(room: FacultyAssessmentRoomView): Boolean = facultyAssessmentRoomClasses(room).size > 1

/** One class's seats under its heading, with its own counters. */
data class FacultyAssessmentRoomClassGroup(val id: String, val name: String, val seats: List<FacultyAssessmentRoomSeat>, val counts: FacultyAssessmentRoomCounts)

/** What a class's counters say when the school sent none: worked out from its seats. */
private fun countsFromSeats(seats: List<FacultyAssessmentRoomSeat>, enrolled: Int): FacultyAssessmentRoomCounts = FacultyAssessmentRoomCounts(
    enrolled = maxOf(enrolled, seats.size),
    notHere = seats.count { it.seatState == FacultyAssessmentRoomSeatState.Empty },
    waiting = seats.count { it.seatState == FacultyAssessmentRoomSeatState.Waiting },
    ongoing = seats.count { it.seatState.ongoing },
    submitted = seats.count { it.seatState == FacultyAssessmentRoomSeatState.Submitted },
    away = seats.count { it.away },
    left = seats.count { it.seatState == FacultyAssessmentRoomSeatState.Left },
)

/**
 * The seats grouped by class, in the school's class order; inside a class the seats keep the order they were given (so pass them already laid out by a plan being arranged).
 * A student whose class is missing or unknown goes into a last group of their own rather than vanishing. A room of one class gives no groups.
 */
fun facultyAssessmentRoomClassGroups(room: FacultyAssessmentRoomView, orderedSeats: List<FacultyAssessmentRoomSeat> = facultyAssessmentRoomSeatsInOrder(room.seats)): List<FacultyAssessmentRoomClassGroup> {
    val classes = facultyAssessmentRoomClasses(room)
    if (classes.size < 2) return emptyList()
    val known = classes.map { it.id }.toSet()
    val groups = classes.map { schoolClass ->
        val seats = orderedSeats.filter { it.schoolClass?.id == schoolClass.id }
        FacultyAssessmentRoomClassGroup(schoolClass.id, schoolClass.name, seats, schoolClass.counts ?: countsFromSeats(seats, schoolClass.enrolled))
    }
    val strays = orderedSeats.filter { it.schoolClass?.id !in known }
    return if (strays.isEmpty()) groups else groups + FacultyAssessmentRoomClassGroup("", "Other", strays, countsFromSeats(strays, 0))
}

/** The groups the filter chip leaves on screen: all of them for "All" (null) or for a class that is no longer in the room. */
fun facultyAssessmentRoomVisibleGroups(groups: List<FacultyAssessmentRoomClassGroup>, classFilter: String?): List<FacultyAssessmentRoomClassGroup> =
    groups.filter { classFilter == null || it.id == classFilter }.ifEmpty { groups }

/** The chip of one class: its name and how many seats it has ("English 1 · 20"). */
fun facultyAssessmentRoomClassChipLabel(group: FacultyAssessmentRoomClassGroup): String = "${group.name} · ${maxOf(group.counts.enrolled, group.seats.size)}"

/** The small counters under a class heading: how many are here, answering, and handed in, of those enrolled. */
fun facultyAssessmentRoomGroupLine(counts: FacultyAssessmentRoomCounts): String =
    "${(counts.enrolled - counts.notHere).coerceAtLeast(0)} here · ${counts.ongoing} answering · ${counts.submitted} submitted of ${counts.enrolled}"

/** Whether two students may trade seats: only inside the same class (two students with no class, as in an older room, may). */
fun facultyAssessmentRoomCanSwap(seats: List<FacultyAssessmentRoomSeat>, first: String, second: String): Boolean {
    val classOf = seats.associate { it.student.id to it.schoolClass?.id }
    return classOf[first] == classOf[second]
}

/**
 * The full seat order to send: every class's students together, classes in group order, and inside a class the order of [plan]. In a room of one class this is the plan as it is.
 */
fun facultyAssessmentRoomGroupedOrder(room: FacultyAssessmentRoomView, plan: List<String>): List<String> {
    val planned = facultyAssessmentRoomSeatsByPlan(room.seats, plan)
    val groups = facultyAssessmentRoomClassGroups(room, planned)
    return if (groups.isEmpty()) planned.map { it.student.id } else groups.flatMap { group -> group.seats.map { it.student.id } }
}

/** The seats in grid order: by the server's position. */
fun facultyAssessmentRoomSeatsInOrder(seats: List<FacultyAssessmentRoomSeat>): List<FacultyAssessmentRoomSeat> = seats.sortedBy { it.position }

/** The student ids in seat order, which is what a new seat plan is sent as. */
fun facultyAssessmentRoomOrderOf(seats: List<FacultyAssessmentRoomSeat>): List<String> = facultyAssessmentRoomSeatsInOrder(seats).map { it.student.id }

/** Swaps two students in a seat order. An id that is not in the order, or the same id twice, changes nothing. */
fun facultyAssessmentRoomSwap(order: List<String>, first: String, second: String): List<String> {
    val firstIndex = order.indexOf(first)
    val secondIndex = order.indexOf(second)
    if (firstIndex < 0 || secondIndex < 0 || firstIndex == secondIndex) return order
    return order.toMutableList().also { swapped ->
        swapped[firstIndex] = second
        swapped[secondIndex] = first
    }
}

/** A seat order after the room was read again: students who left are dropped and new ones go at the end, so a plan being arranged survives a refresh. */
fun facultyAssessmentRoomReconcileOrder(order: List<String>, seats: List<FacultyAssessmentRoomSeat>): List<String> {
    val present = seats.map { it.student.id }.toSet()
    val kept = order.filter { it in present }
    return kept + facultyAssessmentRoomOrderOf(seats).filter { it !in kept }
}

/** The seats laid out by a plan being arranged (a student not in the plan goes last). With no plan the server's order is used. */
fun facultyAssessmentRoomSeatsByPlan(seats: List<FacultyAssessmentRoomSeat>, plan: List<String>?): List<FacultyAssessmentRoomSeat> {
    if (plan == null) return facultyAssessmentRoomSeatsInOrder(seats)
    val byStudent = seats.associateBy { it.student.id }
    val planned = plan.mapNotNull { byStudent[it] }
    return planned + facultyAssessmentRoomSeatsInOrder(seats).filter { it.student.id !in plan }
}

/** One item of the answer grid: its number and the letter chosen (null when left blank). */
data class FacultyAssessmentRoomAnswerCell(val itemNo: Int, val letter: String?)

/** The answers string ("ABC_D", one character per item, `_` blank) as numbered cells. */
fun facultyAssessmentRoomAnswerCells(answers: String, total: Int = answers.length): List<FacultyAssessmentRoomAnswerCell> =
    (0 until maxOf(total, answers.length)).map { index ->
        FacultyAssessmentRoomAnswerCell(index + 1, answers.getOrNull(index)?.takeIf { it != '_' && it != ' ' }?.toString())
    }

/** The words for an event on the timeline. */
fun facultyAssessmentRoomEventLabel(event: FacultyAssessmentRoomEvent): String {
    val base = when (event.kind) {
        "joined" -> "Joined the room"
        "started" -> "Started answering"
        "disconnected" -> "No signal"
        "reconnected" -> "Signal back"
        "page_closed" -> "Closed the page"
        "page_reopened" -> "Came back"
        "tab_left" -> "Left the assessment page"
        "tab_returned" -> "Came back to the page"
        "time_given_back" -> "Time given back"
        "time_added" -> "Teacher added time"
        "submitted" -> "Handed in"
        "" -> "Event"
        else -> event.kind.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }
    }
    val detail = (event.detail as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.takeIf { it.isNotBlank() }
    return if (detail == null) base else "$base ($detail)"
}

/** A line under the header that says what to do next, or null when the room is simply running. */
fun facultyAssessmentRoomHint(assessment: FacultyAssessmentRoomInfo): String? = when {
    assessment.roomStatus == FacultyAssessmentRoomStatus.Draft -> "This assessment is not open yet. Open it to get the link."
    assessment.roomStatus == FacultyAssessmentRoomStatus.Closed -> "This assessment is closed. Every ongoing answer sheet was handed in."
    assessment.paused -> "The room is paused. Nobody can save answers until you resume."
    assessment.startsTogether && !assessment.started ->
        if (assessment.counts.waiting == 0) "Share the link. Students appear here as they arrive."
        else "${assessment.counts.waiting} in the lobby. Press Start when everyone is ready."
    !assessment.startsTogether && assessment.counts.notHere == assessment.counts.enrolled -> "Share the link. Each student begins when they are ready."
    else -> null
}

/** Whether the teacher can still give time to, or hand in for, this student: only while they are answering. */
fun facultyAssessmentRoomCanAct(session: FacultyAssessmentRoomSession?): Boolean = session?.seatState?.ongoing == true

/** The minutes a teacher types, made a sensible whole number from 1 up; null when it is not a number. */
fun facultyAssessmentRoomMinutes(typed: String): Int? = typed.trim().toIntOrNull()?.coerceIn(1, FACULTY_ASSESSMENT_ROOM_MAX_ADD_MINUTES)

// ---- Repository and use cases -----------------------------------------------------------------------------------------

interface FacultyAssessmentRoomRepository {
    suspend fun room(): FacultyAssessmentRoomView
    suspend fun session(studentId: String): FacultyAssessmentRoomSession
    suspend fun start()
    suspend fun pause()
    suspend fun resume()
    suspend fun close()
    /** How many sheets were scored. */
    suspend fun score(): Int
    suspend fun addTime(studentId: String, minutes: Int)
    suspend fun pauseTimer(studentId: String)
    suspend fun resumeTimer(studentId: String)
    suspend fun submit(studentId: String)
    suspend fun saveSeats(order: List<String>)
    suspend fun link(): String
    /** The read-only room link for a proctor, made the first time and the same afterwards. */
    suspend fun monitorLink(): String
}

class FacultyAssessmentRoomLoad(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(): SchoolOutcome<FacultyAssessmentRoomView> = schoolOutcomeOf { repository.room() }
}

class FacultyAssessmentRoomLoadSession(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(studentId: String): SchoolOutcome<FacultyAssessmentRoomSession> = schoolOutcomeOf { repository.session(studentId) }
}

class FacultyAssessmentRoomStart(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(): SchoolOutcome<Unit> = schoolOutcomeOf { repository.start() }
}

class FacultyAssessmentRoomPause(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(): SchoolOutcome<Unit> = schoolOutcomeOf { repository.pause() }
}

class FacultyAssessmentRoomResume(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(): SchoolOutcome<Unit> = schoolOutcomeOf { repository.resume() }
}

class FacultyAssessmentRoomClose(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(): SchoolOutcome<Unit> = schoolOutcomeOf { repository.close() }
}

class FacultyAssessmentRoomScore(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(): SchoolOutcome<Int> = schoolOutcomeOf { repository.score() }
}

/**
 * Whether a seat's clock is counted down on screen between refreshes: only for a student who is in the room and answering, with the clock running. A student who left or
 * lost signal has a clock the server holds still (up to the time given back), and one the teacher paused is held still too, so those do not tick.
 */
fun facultyAssessmentRoomTicks(state: FacultyAssessmentRoomSeatState, timerPaused: Boolean): Boolean =
    !timerPaused && (state == FacultyAssessmentRoomSeatState.Answering || state == FacultyAssessmentRoomSeatState.Idle)

class FacultyAssessmentRoomPauseTimer(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(studentId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.pauseTimer(studentId) }
}

class FacultyAssessmentRoomResumeTimer(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(studentId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.resumeTimer(studentId) }
}

class FacultyAssessmentRoomAddTime(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(studentId: String, minutes: Int): SchoolOutcome<Unit> =
        schoolOutcomeOf { repository.addTime(studentId, minutes.coerceIn(1, FACULTY_ASSESSMENT_ROOM_MAX_ADD_MINUTES)) }
}

class FacultyAssessmentRoomSubmit(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(studentId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.submit(studentId) }
}

class FacultyAssessmentRoomSaveSeats(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(order: List<String>): SchoolOutcome<Unit> = schoolOutcomeOf { repository.saveSeats(order) }
}

class FacultyAssessmentRoomLoadLink(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(): SchoolOutcome<String> = schoolOutcomeOf { repository.link() }
}

class FacultyAssessmentRoomLoadMonitorLink(private val repository: FacultyAssessmentRoomRepository) {
    suspend operator fun invoke(): SchoolOutcome<String> = schoolOutcomeOf { repository.monitorLink() }
}

/** Every use case of the room, made from one repository, so the store takes a single thing. */
class FacultyAssessmentRoomUseCases(repository: FacultyAssessmentRoomRepository) {
    val load = FacultyAssessmentRoomLoad(repository)
    val loadSession = FacultyAssessmentRoomLoadSession(repository)
    val start = FacultyAssessmentRoomStart(repository)
    val pause = FacultyAssessmentRoomPause(repository)
    val resume = FacultyAssessmentRoomResume(repository)
    val close = FacultyAssessmentRoomClose(repository)
    val score = FacultyAssessmentRoomScore(repository)
    val addTime = FacultyAssessmentRoomAddTime(repository)
    val pauseTimer = FacultyAssessmentRoomPauseTimer(repository)
    val resumeTimer = FacultyAssessmentRoomResumeTimer(repository)
    val submit = FacultyAssessmentRoomSubmit(repository)
    val saveSeats = FacultyAssessmentRoomSaveSeats(repository)
    val loadLink = FacultyAssessmentRoomLoadLink(repository)
    val loadMonitorLink = FacultyAssessmentRoomLoadMonitorLink(repository)
}

/** What the server answers to a teacher action; only that it did. */
@Serializable private data class FacultyAssessmentRoomAck(val status: String = "")

@Serializable private data class FacultyAssessmentRoomScoredReply(val scored: Int = 0)

/** The data layer: the school's server through [SchoolApi], for one assessment. */
class FacultyAssessmentRoomServerRepository(private val api: SchoolApi, assessmentId: String) : FacultyAssessmentRoomRepository {
    private val base = "/v1/assessments/$assessmentId"

    override suspend fun room(): FacultyAssessmentRoomView = api.session.get("$base/room", FacultyAssessmentRoomView.serializer())

    override suspend fun session(studentId: String): FacultyAssessmentRoomSession =
        api.session.get("$base/sessions/$studentId", FacultyAssessmentRoomSession.serializer())

    override suspend fun start() { api.session.post("$base/start", "{}", FacultyAssessmentRoomAck.serializer()) }

    override suspend fun pause() { api.session.post("$base/pause", "{}", FacultyAssessmentRoomAck.serializer()) }

    override suspend fun resume() { api.session.post("$base/resume", "{}", FacultyAssessmentRoomAck.serializer()) }

    override suspend fun close() { api.session.post("$base/close", "{}", FacultyAssessmentRoomAck.serializer()) }

    override suspend fun score(): Int = api.session.post("$base/score", "{}", FacultyAssessmentRoomScoredReply.serializer()).scored

    override suspend fun addTime(studentId: String, minutes: Int) {
        api.session.post("$base/sessions/$studentId/add-time", buildJsonObject { put("minutes", minutes) }.toString(), FacultyAssessmentRoomAck.serializer())
    }

    override suspend fun pauseTimer(studentId: String) {
        api.session.post("$base/sessions/$studentId/pause-timer", "{}", FacultyAssessmentRoomAck.serializer())
    }

    override suspend fun resumeTimer(studentId: String) {
        api.session.post("$base/sessions/$studentId/resume-timer", "{}", FacultyAssessmentRoomAck.serializer())
    }

    override suspend fun submit(studentId: String) {
        api.session.post("$base/sessions/$studentId/submit", "{}", FacultyAssessmentRoomAck.serializer())
    }

    override suspend fun saveSeats(order: List<String>) {
        val body = buildJsonObject { put("order", buildJsonArray { for (studentId in order) add(JsonPrimitive(studentId)) }) }.toString()
        api.session.put("$base/seats", body, FacultyAssessmentRoomAck.serializer())
    }

    override suspend fun link(): String = api.session.get("$base/link", FacultyAssessmentRoomLink.serializer()).url
    override suspend fun monitorLink(): String = api.session.get("$base/monitor-link", FacultyAssessmentRoomLink.serializer()).url
}

// ---- What just happened in the room ------------------------------------------------------------------------------------

/** Something that changed on a seat between two reads of the room: the live feed and the seat's own animation are told by it. */
enum class FacultyAssessmentRoomMomentKind { Joined, Started, Submitted, Dropped, Back, Everyone }

/** One thing that happened. [key] is unique within a screen so a list of them can be animated; [studentId] is null for [FacultyAssessmentRoomMomentKind.Everyone]. */
data class FacultyAssessmentRoomMoment(val key: Long, val kind: FacultyAssessmentRoomMomentKind, val studentId: String?, val name: String)

/**
 * What changed from [before] (each student's state at the last read) to [seats] (now), oldest first, numbered from [firstKey]. Someone new in the room is "joined" (and
 * "started" when they go from the lobby to answering), a hand-in is "submitted", going quiet or closing the page is "dropped", coming back is "back", and when every seat
 * has handed in for the first time, "everyone". A student not in [before] (a seat that is new to the room) is not a change.
 */
fun facultyAssessmentRoomMomentsBetween(before: Map<String, FacultyAssessmentRoomSeatState>, seats: List<FacultyAssessmentRoomSeat>, firstKey: Long = 0): List<FacultyAssessmentRoomMoment> {
    val found = mutableListOf<Pair<FacultyAssessmentRoomMomentKind, FacultyAssessmentRoomSeat?>>()
    val quiet = setOf(FacultyAssessmentRoomSeatState.Disconnected, FacultyAssessmentRoomSeatState.Left)
    for (seat in seats) {
        val was = before[seat.student.id] ?: continue
        val now = seat.seatState
        if (was == now) continue
        when {
            now == FacultyAssessmentRoomSeatState.Submitted -> found += FacultyAssessmentRoomMomentKind.Submitted to seat
            now in quiet && was !in quiet -> found += FacultyAssessmentRoomMomentKind.Dropped to seat
            was in quiet && now !in quiet && now != FacultyAssessmentRoomSeatState.Empty -> found += FacultyAssessmentRoomMomentKind.Back to seat
            was == FacultyAssessmentRoomSeatState.Empty && now != FacultyAssessmentRoomSeatState.Empty -> found += FacultyAssessmentRoomMomentKind.Joined to seat
            was == FacultyAssessmentRoomSeatState.Waiting && now == FacultyAssessmentRoomSeatState.Answering -> found += FacultyAssessmentRoomMomentKind.Started to seat
        }
    }
    val allDone = seats.isNotEmpty() && seats.all { it.seatState == FacultyAssessmentRoomSeatState.Submitted }
    val wasAllDone = before.isNotEmpty() && seats.all { before[it.student.id] == FacultyAssessmentRoomSeatState.Submitted }
    if (allDone && !wasAllDone) found += FacultyAssessmentRoomMomentKind.Everyone to null
    return found.mapIndexed { index, (kind, seat) ->
        FacultyAssessmentRoomMoment(firstKey + index, kind, seat?.student?.id, seat?.let { facultyAssessmentRoomShortName(it.student.name) }.orEmpty())
    }
}

/** The line the feed shows for a moment: the short name and what they did, in a word or two. */
fun facultyAssessmentRoomMomentLine(moment: FacultyAssessmentRoomMoment): String = when (moment.kind) {
    FacultyAssessmentRoomMomentKind.Joined -> "${moment.name} joined"
    FacultyAssessmentRoomMomentKind.Started -> "${moment.name} started"
    FacultyAssessmentRoomMomentKind.Submitted -> "${moment.name} handed in"
    FacultyAssessmentRoomMomentKind.Dropped -> "${moment.name} lost signal"
    FacultyAssessmentRoomMomentKind.Back -> "${moment.name} is back"
    FacultyAssessmentRoomMomentKind.Everyone -> "Everyone has handed in"
}

/** The seats that [spotlight] keeps bright: the ones in that state, or all of them when nothing is picked. */
fun facultyAssessmentRoomSpotlit(seat: FacultyAssessmentRoomSeat, spotlight: FacultyAssessmentRoomSeatState?): Boolean = spotlight == null || seat.seatState == spotlight

/** The state a header counter stands for, or null for one that is not a state of its own ("Away"). */
fun facultyAssessmentRoomCounterState(label: String): FacultyAssessmentRoomSeatState? = when (label) {
    "Not here" -> FacultyAssessmentRoomSeatState.Empty
    "In lobby" -> FacultyAssessmentRoomSeatState.Waiting
    "Answering" -> FacultyAssessmentRoomSeatState.Answering
    "Submitted" -> FacultyAssessmentRoomSeatState.Submitted
    else -> null
}

/**
 * The chips under the header, for the states the header counters do not already count: idle, no signal and closed the page, each with how many are in it. A quiet room
 * has none, and the counters themselves are what is tapped to spotlight the other states, so nothing is shown twice.
 */
fun facultyAssessmentRoomSpotlightChips(seats: List<FacultyAssessmentRoomSeat>): List<Pair<FacultyAssessmentRoomSeatState, Int>> =
    listOf(FacultyAssessmentRoomSeatState.Idle, FacultyAssessmentRoomSeatState.Disconnected, FacultyAssessmentRoomSeatState.Left)
        .map { state -> state to seats.count { it.seatState == state } }.filter { it.second > 0 }
