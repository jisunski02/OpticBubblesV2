package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.Dates
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Releasing results: letting a class's students see the scores of an exam. The school's server keeps the rules (what blocks a release, scheduling, who may); this file
// is what the Release center screen reads and sends, and the small pieces of logic around it (wording, filters, the times offered for scheduling) that can be tested alone.

/** What the Release center shows: the counts at the top and, for each class, its exams with their release state. */
@Serializable
data class ReleaseOverview(
    val summary: ReleaseSummary = ReleaseSummary(), @SerialName("can_release") val canRelease: Boolean = false, val classes: List<ReleaseClassBlock> = emptyList(),
)

@Serializable
data class ReleaseSummary(
    val classes: Int = 0, val exams: Int = 0, val released: Int = 0, val scheduled: Int = 0,
    @SerialName("not_released") val notReleased: Int = 0, @SerialName("needs_attention") val needsAttention: Int = 0,
)

@Serializable
data class ReleaseClassBlock(
    @SerialName("class") val schoolClass: SubjectRef, val subject: SubjectRef, val enrolled: Int = 0, val exams: List<ReleaseExam> = emptyList(),
    /** What this person may do in this class, by capability: each with whether it is allowed and, when not, the reason to show next to the disabled button. */
    val can: Map<String, ReleasePermission> = emptyMap(),
)

/** One switch for one class: allowed or not, and the reason shown when it is not (what the superadmin wrote, or a plain one). */
@Serializable data class ReleasePermission(val allowed: Boolean = true, val reason: String? = null)

/** What students see with an exam besides the score. The marked sheet still needs the school to let students see them. */
@Serializable
data class ExamOptions(
    @SerialName("show_marked_sheet") val showMarkedSheet: Boolean = true, @SerialName("show_class_average") val showClassAverage: Boolean = false,
    @SerialName("show_pass_mark") val showPassMark: Boolean = false,
)

/** One exam in one class. [state] is `released`, `scheduled` or `not_released`; [ready] is false while something blocks releasing it. */
@Serializable
data class ReleaseExam(
    val key: SubjectRef, val state: String = NOT_RELEASED,
    @SerialName("released_at") val releasedAt: String? = null, @SerialName("scheduled_for") val scheduledFor: String? = null, @SerialName("released_by") val releasedBy: String? = null,
    val scored: Int = 0, val enrolled: Int = 0, val average: Int? = null, val warnings: List<ReleaseWarning> = emptyList(), val ready: Boolean = true,
    val withdrawn: ReleaseWithdrawn? = null, val options: ExamOptions = ExamOptions(),
) {
    companion object {
        const val RELEASED = "released"
        const val SCHEDULED = "scheduled"
        const val NOT_RELEASED = "not_released"
    }
}

/** Something to know before releasing. [blocking] ones need the person to confirm; the others are only reported. */
@Serializable data class ReleaseWarning(val code: String, val count: Int = 0, val blocking: Boolean = false)

@Serializable data class ReleaseWithdrawn(val at: String = "", val by: String? = null, val note: String? = null)

/** What happened to one exam-and-class pair in a release or a withdrawal: `released`, `scheduled`, `already_released`, `withdrawn`, `not_released` or `needs_confirmation`. */
@Serializable
data class ReleaseOutcome(
    val key: SubjectRef, @SerialName("class") val schoolClass: SubjectRef, val outcome: String, val warnings: List<ReleaseWarning> = emptyList(),
    /** Why it was not done: what a switch says when it is `not_allowed`, or why the person cannot confirm it when it needs confirming. */
    val reason: String? = null, val denied: String? = null, @SerialName("can_override") val canOverride: Boolean = true,
)

@Serializable
data class ReleaseResult(
    val status: String = "done", val released: Int = 0, val scheduled: Int = 0, val withdrawn: Int = 0, val blocked: Int = 0, val denied: Int = 0, val results: List<ReleaseOutcome> = emptyList(),
) {
    /** The pairs the server held back because they need confirming. */
    val needConfirming: List<ReleaseOutcome> get() = results.filter { it.outcome == "needs_confirmation" }

    /** The pairs a switch does not allow, with why. */
    val notAllowed: List<ReleaseOutcome> get() = results.filter { it.outcome == "not_allowed" }
}

@Serializable
data class ReleaseEvent(val action: String, val at: String = "", val by: String? = null, @SerialName("confirmed_warnings") val confirmedWarnings: List<String> = emptyList(), val note: String? = null)

@Serializable private data class ReleaseEventsReply(val events: List<ReleaseEvent> = emptyList())

/** An exam in a class, named by their ids: what a release or a withdrawal is asked for. */
data class ExamInClass(val keyId: String, val classId: String)

suspend fun SchoolApi.releaseOverview(subjectId: String? = null, classId: String? = null): ReleaseOverview {
    val query = listOfNotNull(subjectId?.let { "subject_id=$it" }, classId?.let { "class_id=$it" }).joinToString("&")
    return session.get("/v1/releases" + if (query.isEmpty()) "" else "?$query", ReleaseOverview.serializer())
}

private fun itemsJson(items: List<ExamInClass>): JsonElement = buildJsonArray {
    for (item in items) add(buildJsonObject { put("key_id", item.keyId); put("class_id", item.classId) })
}

private fun releaseBody(items: List<ExamInClass>, releaseAt: String?, confirm: Boolean): String = buildJsonObject {
    put("items", itemsJson(items))
    if (releaseAt != null) put("release_at", releaseAt)
    if (confirm) put("confirm", true)
}.toString()

/**
 * Releases each exam to its class, now or at [releaseAt] (an ISO time). Pairs with something blocking come back as `needs_confirmation` and are not released unless
 * [confirm] is true. A pair that a switch does not allow comes back as `not_allowed` with the reason.
 */
suspend fun SchoolApi.releaseExams(items: List<ExamInClass>, releaseAt: String? = null, confirm: Boolean = false): ReleaseResult =
    session.post("/v1/releases", releaseBody(items, releaseAt, confirm), ReleaseResult.serializer())

/** Chooses what students see with an exam in a class: any of the three, the others stay as they are. Returns the options as they now are. */
suspend fun SchoolApi.saveExamOptions(keyId: String, classId: String, showMarkedSheet: Boolean? = null, showClassAverage: Boolean? = null, showPassMark: Boolean? = null): ExamOptions =
    session.put(
        "/v1/keys/$keyId/page-options",
        buildJsonObject {
            put("class_id", classId)
            showMarkedSheet?.let { put("show_marked_sheet", it) }
            showClassAverage?.let { put("show_class_average", it) }
            showPassMark?.let { put("show_pass_mark", it) }
        }.toString(),
        ExamOptions.serializer(),
    )

/** Takes the results back from each class (a scheduled release is cancelled), with an optional reason kept in the history. */
suspend fun SchoolApi.withdrawExams(items: List<ExamInClass>, note: String? = null): ReleaseResult =
    session.post(
        "/v1/releases/withdraw",
        buildJsonObject { put("items", itemsJson(items)); if (!note.isNullOrBlank()) put("note", note.trim()) }.toString(),
        ReleaseResult.serializer(),
    )

suspend fun SchoolApi.releaseHistory(keyId: String, classId: String): List<ReleaseEvent> =
    session.get("/v1/keys/$keyId/releases/history?class_id=$classId", ReleaseEventsReply.serializer()).events

// ---- Wording ---------------------------------------------------------------------------------------------------------------

private fun countOf(count: Int, one: String, many: String = one + "s") = "$count ${if (count == 1) one else many}"

/** One short phrase for a warning, as shown on a chip and in the confirmation. */
fun warningText(warning: ReleaseWarning): String = when (warning.code) {
    "unnamed_sheets" -> "${countOf(warning.count, "sheet")} not named yet"
    "pending_corrections" -> "${countOf(warning.count, "correction")} waiting"
    "missing_scores" -> "${countOf(warning.count, "student")} without a score"
    "no_sheets" -> "Nothing scanned yet"
    else -> warning.code
}

/** The name of a warning without a count, for the history ("Confirmed anyway: sheets not named yet"). */
fun warningName(code: String): String = when (code) {
    "unnamed_sheets" -> "sheets not named yet"
    "pending_corrections" -> "corrections waiting"
    "no_sheets" -> "nothing scanned yet"
    "missing_scores" -> "students without a score"
    else -> code
}

/** One word for where an exam is. */
fun ReleaseExam.statusWord(): String = when (state) {
    ReleaseExam.RELEASED -> "Released"
    ReleaseExam.SCHEDULED -> "Scheduled"
    else -> "Not released"
}

/** "20 of 23 scored · average 70%". */
fun ReleaseExam.progressLine(): String = "$scored of $enrolled scored" + (average?.let { " · average $it%" } ?: "")

/** What last happened to the exam, in a line: released by whom and when, when it will be, or that it was taken back and why; null when nothing has. */
fun ReleaseExam.activityLine(): String? = when {
    state == ReleaseExam.RELEASED && releasedAt != null -> "Released ${momentText(releasedAt)}" + (releasedBy?.let { " by $it" } ?: "")
    state == ReleaseExam.SCHEDULED && scheduledFor != null -> "Releases ${momentText(scheduledFor)}" + (releasedBy?.let { " · set by $it" } ?: "")
    withdrawn != null -> "Taken back ${momentText(withdrawn.at)}" + (withdrawn.by?.let { " by $it" } ?: "") + (withdrawn.note?.let { ": $it" } ?: "")
    else -> null
}

/** The question to put to the person before releasing over warnings: what each blocked exam still has wrong with it. */
fun confirmationLines(blocked: List<ReleaseOutcome>): List<String> =
    blocked.map { outcome ->
        val blocking = outcome.warnings.filter { it.blocking }.joinToString(", ") { warningText(it) }
        "${outcome.key.name} (${outcome.schoolClass.name}): $blocking"
    }

/** What a finished release or withdrawal says, in a line. */
fun ReleaseResult.summaryLine(): String {
    val parts = buildList {
        if (released > 0) add("Released $released")
        if (scheduled > 0) add("Scheduled $scheduled")
        if (withdrawn > 0) add("Taken back $withdrawn")
        if (blocked > 0) add("$blocked need${if (blocked == 1) "s" else ""} confirming")
        if (denied > 0) add("$denied not allowed")
    }
    return if (parts.isEmpty()) "Nothing changed." else parts.joinToString(" · ") + "."
}

// ---- Filters ---------------------------------------------------------------------------------------------------------------

enum class ReleaseFilter(val label: String) {
    All("All"), ToRelease("To release"), Attention("Needs attention"), Released("Released"),
}

/** Whether an exam belongs under [filter]: to release = not released and nothing blocking; needs attention = something blocks it; released = released or scheduled. */
fun ReleaseExam.matches(filter: ReleaseFilter): Boolean = when (filter) {
    ReleaseFilter.All -> true
    ReleaseFilter.ToRelease -> state == ReleaseExam.NOT_RELEASED && ready
    ReleaseFilter.Attention -> !ready
    ReleaseFilter.Released -> state != ReleaseExam.NOT_RELEASED
}

/** The classes with only the exams under [filter] (and, when [subjectId] is given, only that subject); a class with none left is dropped. */
fun ReleaseOverview.filtered(filter: ReleaseFilter, subjectId: String?): List<ReleaseClassBlock> =
    classes.filter { subjectId == null || it.subject.id == subjectId }
        .map { block -> block.copy(exams = block.exams.filter { it.matches(filter) }) }
        .filter { it.exams.isNotEmpty() }

/** The exams of a class that can be released right now without confirming anything: not released and nothing blocking. */
fun ReleaseClassBlock.readyToRelease(): List<ExamInClass> =
    exams.filter { it.state == ReleaseExam.NOT_RELEASED && it.ready }.map { ExamInClass(it.key.id, schoolClass.id) }

/** The other classes that also have this exam, so it can be released to all of them in one go (the exam itself excluded). */
fun ReleaseOverview.otherClassesOf(examKeyId: String, classId: String): List<ExamInClass> =
    classes.filter { it.schoolClass.id != classId }.filter { block -> block.exams.any { it.key.id == examKeyId } }.map { ExamInClass(examKeyId, it.schoolClass.id) }

/**
 * Why "Release to all classes" cannot be used for this exam, or null when it can. Releasing to all classes is a release right now in each class, so it needs both
 * switches (release now and release several at once) on in the class it is pressed in and in every other class that has the exam; one class that is switched off holds
 * the whole button back, with that class named and the reason the superadmin gave.
 */
fun ReleaseOverview.bulkBlockedReason(examKeyId: String, classId: String): String? {
    val involved = classes.filter { block -> block.schoolClass.id == classId || block.exams.any { it.key.id == examKeyId } }
    for (block in involved) {
        for (capability in listOf(Capabilities.RELEASE_BULK, Capabilities.RELEASE_NOW)) {
            val permission = block.may(capability)
            if (!permission.allowed) return "${block.schoolClass.name}: ${permission.reason ?: "Turned off."}"
        }
    }
    return null
}

// ---- Scheduling ------------------------------------------------------------------------------------------------------------

/** A time offered for a scheduled release: what to show and the moment, as an ISO time the server understands. */
data class SchedulePreset(val label: String, val iso: String)

/**
 * The times offered when scheduling: in an hour, tomorrow at 8:00 in the morning (the clock the person's device keeps) and in three days. The server refuses
 * anything past 90 days and treats a time already gone as "now", so these always make a real schedule.
 */
fun schedulePresets(nowMillis: Long, offsetMillis: Long): List<SchedulePreset> {
    val day = 86_400_000L
    val localNow = nowMillis + offsetMillis
    val localMidnightTomorrow = localNow - localNow.mod(day) + day
    val moments = listOf(
        "In 1 hour" to nowMillis + 3_600_000L,
        "Tomorrow morning" to localMidnightTomorrow + 8 * 3_600_000L - offsetMillis,
        "In 3 days" to nowMillis + 3 * day,
    )
    return moments.map { (name, at) -> SchedulePreset("$name · ${Dates.shortWithTime(at, offsetMillis)}", kotlin.time.Instant.fromEpochMilliseconds(at).toString()) }
}

// ---- What is switched on ---------------------------------------------------------------------------------------------------

/** What this person may do with [capability] in the class: allowed unless the school says it is not (a school that does not send this allows it). */
fun ReleaseClassBlock.may(capability: String): ReleasePermission = can[capability] ?: ReleasePermission(allowed = true)

/** The actions of a class that are switched off, each with its reason, for the line shown under an exam's buttons; [only] limits it to the actions the exam's card offers. */
fun ReleaseClassBlock.switchedOff(only: Set<String>? = null): List<Pair<String, String>> = listOf(
    Capabilities.RELEASE_NOW to "Release", Capabilities.SCHEDULE_RELEASE to "Schedule", Capabilities.RELEASE_BULK to "Release to all classes", Capabilities.WITHDRAW_RELEASE to "Take back",
).filter { (capability, _) -> only == null || capability in only }
    .mapNotNull { (capability, label) -> may(capability).takeIf { !it.allowed }?.let { label to (it.reason ?: "Turned off.") } }

/** What a release held back says when the person cannot confirm it: the reason to show instead of the "Release anyway" button. */
fun ReleaseResult.cannotConfirmReason(): String? = needConfirming.firstOrNull { !it.canOverride }?.reason

/** The reasons a result gives for what was not allowed, in a line for the message after pressing a button. */
fun ReleaseResult.notAllowedLine(): String? = notAllowed.mapNotNull { it.reason }.distinct().takeIf { it.isNotEmpty() }?.joinToString(" ")

/** The options of an exam as a short list of what students see, for the line under the switches. */
fun ExamOptions.summary(): String = listOfNotNull(
    "marked sheet".takeIf { showMarkedSheet }, "class average".takeIf { showClassAverage }, "passing mark".takeIf { showPassMark },
).let { if (it.isEmpty()) "just the score" else "the score and the " + it.joinToString(", ") }
