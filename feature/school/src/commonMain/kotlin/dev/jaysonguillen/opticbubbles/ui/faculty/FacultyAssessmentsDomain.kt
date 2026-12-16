package dev.jaysonguillen.opticbubbles.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

// The domain of the teacher's online assessments: what the server sends (models), the rules around them (filters, which actions a status offers, validation of a new
// assessment, time-limit stepping, wording), the repository the use cases need, the use cases and the data layer over SchoolApi. Pure Kotlin apart from the serializers.

// ---- Models ----------------------------------------------------------------------------------------------------------------

@Serializable data class FacultyAssessmentsKeyRef(val id: String, val name: String = "")

/** The class an assessment is for. The server may send its subject as a plain name or as an object with a name, so it is read as raw JSON and turned into [subjectName]. */
@Serializable
data class FacultyAssessmentsClassRef(val id: String, val name: String = "", val subject: JsonElement? = null) {
    val subjectName: String
        get() = when (val raw = subject) {
            is JsonPrimitive -> raw.contentOrNull.orEmpty()
            is JsonObject -> (raw["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            else -> ""
        }
}

@Serializable data class FacultyAssessmentsLinkRef(val url: String = "")

/** One class of a shared room, as the list sends it. [FacultyAssessmentsItem.schoolClass] carries the first class's id and the names of all joined with " + ". */
@Serializable data class FacultyAssessmentsRoomClass(val id: String, val name: String = "", val enrolled: Int = 0)

@Serializable
data class FacultyAssessmentsCounts(
    val enrolled: Int = 0, @SerialName("not_here") val notHere: Int = 0, val waiting: Int = 0, val ongoing: Int = 0, val submitted: Int = 0,
)

/** One online assessment as the school's server lists it. [status] is `draft`, `open` or `closed`. */
@Serializable
data class FacultyAssessmentsItem(
    val id: String, val title: String = "", val key: FacultyAssessmentsKeyRef, @SerialName("class") val schoolClass: FacultyAssessmentsClassRef,
    val status: String = FacultyAssessmentsStatus.DRAFT, @SerialName("start_mode") val startMode: String = FacultyAssessmentsStartMode.TOGETHER,
    @SerialName("time_limit_minutes") val timeLimitMinutes: Int = 0, @SerialName("connection_give_back_minutes") val giveBackMinutes: Int = 0,
    @SerialName("shuffle_choices") val shuffleChoices: Boolean = false, val link: FacultyAssessmentsLinkRef? = null, val counts: FacultyAssessmentsCounts = FacultyAssessmentsCounts(),
    /** Every class that takes it in the one room; an older server sends none, which reads as a single class. */
    val classes: List<FacultyAssessmentsRoomClass> = emptyList(),
) {
    val sharedRoom: Boolean get() = classes.size > 1
}

/** The small chip on a card of a shared room ("2 classes"), or null for a single class. */
fun facultyAssessmentsClassCountLabel(item: FacultyAssessmentsItem): String? = if (item.sharedRoom) "${item.classes.size} classes" else null

/** How several ticked classes take the assessment: each in a room of its own, or all in one room behind one link. */
enum class FacultyAssessmentsRoomMode(val label: String, val testName: String) {
    Separate("A separate room for each class", "separate"), Shared("One shared room, one link", "shared"),
}

/** The most classes one shared room takes; the school refuses more. */
const val FACULTY_ASSESSMENTS_MAX_SHARED_CLASSES = 10

object FacultyAssessmentsStatus {
    const val DRAFT = "draft"
    const val OPEN = "open"
    const val CLOSED = "closed"
}

object FacultyAssessmentsStartMode {
    const val TOGETHER = "together"
    const val ANYTIME = "anytime"
}

@Serializable private data class FacultyAssessmentsListReply(val assessments: List<FacultyAssessmentsItem> = emptyList())
@Serializable private data class FacultyAssessmentsLinkReply(val url: String = "")

@Serializable private data class FacultyAssessmentsQuestionnaireKey(val questions: Int = 0, val choices: Int = 0)
@Serializable private data class FacultyAssessmentsImageMark(val id: String = "")
@Serializable private data class FacultyAssessmentsChoiceText(val body: String = "", val image: FacultyAssessmentsImageMark? = null)
@Serializable private data class FacultyAssessmentsItemText(val body: String = "", val choices: List<FacultyAssessmentsChoiceText> = emptyList())
@Serializable
private data class FacultyAssessmentsQuestionnaireReply(
    val key: FacultyAssessmentsQuestionnaireKey = FacultyAssessmentsQuestionnaireKey(), val items: List<FacultyAssessmentsItemText> = emptyList(), val complete: Boolean = false,
)

/** How much of a key's questionnaire is written: only the counts and whether the server calls it complete are needed here. */
data class FacultyAssessmentsProgress(val keyId: String, val written: Int, val total: Int, val complete: Boolean)

/** The subjects and this year's classes a teacher can pick from when making an assessment. */
data class FacultyAssessmentsSetup(val subjects: List<SubjectRef>, val classes: List<ClassEntry>) {
    fun classesOf(subjectId: String?): List<ClassEntry> = classes.filter { it.subject.id == subjectId }
}

/** What the "New assessment" box holds while it is being filled in. */
data class FacultyAssessmentsDraft(
    val subjectId: String? = null,
    /** The classes ticked: one assessment is made for each. */
    val classIds: Set<String> = emptySet(),
    val keyId: String? = null,
    /** Empty until the teacher types; [FacultyAssessmentsDraft.titleOr] then falls back to the key's name. */
    val title: String = "",
    val minutes: Int = 30, val startMode: String = FacultyAssessmentsStartMode.TOGETHER, val giveBackMinutes: Int = 0, val shuffleChoices: Boolean = false,
    /** Whether each assessment is opened for students right after it is made. */
    val openNow: Boolean = true,
    /** Asked only when two or more classes are ticked; with one class there is nothing to choose. */
    val roomMode: FacultyAssessmentsRoomMode = FacultyAssessmentsRoomMode.Separate,
) {
    /** Whether [classCount] ticked classes go into one room: only when the teacher chose the shared room and there is more than one class. */
    fun sharesRoom(classCount: Int): Boolean = classCount > 1 && roomMode == FacultyAssessmentsRoomMode.Shared

    /** The title that will be sent: what was typed, or the name of the chosen key. */
    fun titleOr(keyName: String): String = title.trim().ifEmpty { keyName }
}

// ---- Rules -----------------------------------------------------------------------------------------------------------------

enum class FacultyAssessmentsFilter(val label: String) {
    All("All"), Draft("Draft"), Open("Open"), Closed("Closed");

    fun matches(item: FacultyAssessmentsItem): Boolean = when (this) {
        All -> true
        Draft -> item.status == FacultyAssessmentsStatus.DRAFT
        Open -> item.status == FacultyAssessmentsStatus.OPEN
        Closed -> item.status == FacultyAssessmentsStatus.CLOSED
    }
}

fun List<FacultyAssessmentsItem>.under(filter: FacultyAssessmentsFilter): List<FacultyAssessmentsItem> = filter { filter.matches(it) }

/** The buttons a card shows for where its assessment stands. */
data class FacultyAssessmentsActions(
    val writeQuestionnaire: Boolean = false, val openForStudents: Boolean = false, val delete: Boolean = false,
    val openRoom: Boolean = false, val copyLink: Boolean = false, val close: Boolean = false,
)

/** A draft is prepared (questionnaire, open, delete); an open one is run (room, link, close); a closed one is only looked at and scored in the room. */
fun facultyAssessmentsActionsFor(status: String): FacultyAssessmentsActions = when (status) {
    FacultyAssessmentsStatus.DRAFT -> FacultyAssessmentsActions(writeQuestionnaire = true, openForStudents = true, delete = true)
    FacultyAssessmentsStatus.OPEN -> FacultyAssessmentsActions(openRoom = true, copyLink = true, close = true)
    FacultyAssessmentsStatus.CLOSED -> FacultyAssessmentsActions(openRoom = true)
    else -> FacultyAssessmentsActions()
}

fun facultyAssessmentsStatusLabel(status: String): String = when (status) {
    FacultyAssessmentsStatus.DRAFT -> "Draft"
    FacultyAssessmentsStatus.OPEN -> "Open"
    FacultyAssessmentsStatus.CLOSED -> "Closed"
    else -> status.replaceFirstChar { it.uppercase() }
}

fun facultyAssessmentsStartModeLabel(startMode: String): String = if (startMode == FacultyAssessmentsStartMode.ANYTIME) "Anytime" else "Start together"

val FACULTY_ASSESSMENTS_START_MODES = listOf(FacultyAssessmentsStartMode.TOGETHER, FacultyAssessmentsStartMode.ANYTIME)

/** The give-back choices: 0 means the lost time of a connection drop is not given back. */
val FACULTY_ASSESSMENTS_GIVE_BACK_OPTIONS = listOf(0, 5, 10, 15)
val FACULTY_ASSESSMENTS_TIME_PRESETS = listOf(15, 30, 45, 60, 90)

fun facultyAssessmentsGiveBackLabel(minutes: Int): String = if (minutes <= 0) "Off" else "$minutes minutes"

const val FACULTY_ASSESSMENTS_MIN_MINUTES = 1
const val FACULTY_ASSESSMENTS_MAX_MINUTES = 600
private const val FACULTY_ASSESSMENTS_STEP = 5

fun facultyAssessmentsClampMinutes(minutes: Int): Int = minutes.coerceIn(FACULTY_ASSESSMENTS_MIN_MINUTES, FACULTY_ASSESSMENTS_MAX_MINUTES)

/** One step of five minutes up or down, landing on a multiple of five (28 goes to 30 going up and 25 going down), never outside 1..600. */
fun facultyAssessmentsStepMinutes(minutes: Int, direction: Int): Int {
    val stepped = if (direction >= 0) (minutes / FACULTY_ASSESSMENTS_STEP + 1) * FACULTY_ASSESSMENTS_STEP
    else if (minutes % FACULTY_ASSESSMENTS_STEP == 0) minutes - FACULTY_ASSESSMENTS_STEP else minutes / FACULTY_ASSESSMENTS_STEP * FACULTY_ASSESSMENTS_STEP
    return facultyAssessmentsClampMinutes(stepped)
}

fun facultyAssessmentsTimeLabel(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

/** The first thing wrong with a draft, in the teacher's words, or null when it can be created. */
fun facultyAssessmentsProblem(draft: FacultyAssessmentsDraft, keyName: String?): String? = when {
    draft.subjectId == null -> "Choose a subject."
    draft.keyId == null -> "Choose an answer key."
    draft.classIds.isEmpty() -> "Choose at least one class."
    draft.roomMode == FacultyAssessmentsRoomMode.Shared && draft.classIds.size > FACULTY_ASSESSMENTS_MAX_SHARED_CLASSES ->
        "A shared room takes up to $FACULTY_ASSESSMENTS_MAX_SHARED_CLASSES classes."
    draft.titleOr(keyName.orEmpty()).isBlank() -> "Give the assessment a title."
    draft.minutes !in FACULTY_ASSESSMENTS_MIN_MINUTES..FACULTY_ASSESSMENTS_MAX_MINUTES -> "The time limit is between 1 and 600 minutes."
    else -> null
}

/** The title one class gets: the shared title alone for a single class, with the class name appended when several are made so the cards can be told apart. */
fun facultyAssessmentsClassTitle(title: String, className: String, severalClasses: Boolean): String = if (severalClasses) "$title · $className" else title

/** The name of a shared room's classes together, the same words the school puts in the assessment's class name. */
fun facultyAssessmentsClassesLabel(classNames: List<String>): String = classNames.joinToString(" + ")

/**
 * The body of `POST /v1/assessments`. One class keeps sending `class_id` exactly as before (so separate rooms and single classes are untouched); several classes in one
 * room send `class_ids`.
 */
fun facultyAssessmentsCreateBody(draft: FacultyAssessmentsDraft, keyId: String, classIds: List<String>, title: String): String = buildJsonObject {
    put("answer_key_id", keyId)
    if (classIds.size == 1) put("class_id", classIds.single()) else put("class_ids", buildJsonArray { for (classId in classIds) add(JsonPrimitive(classId)) })
    put("title", title)
    put("time_limit_minutes", facultyAssessmentsClampMinutes(draft.minutes))
    put("start_mode", draft.startMode)
    put("connection_give_back_minutes", draft.giveBackMinutes)
    put("shuffle_choices", draft.shuffleChoices)
}.toString()

/** Classes that already have a draft or open assessment for this key: making another would double it, so the picker does not allow them. A closed one does not block. */
fun facultyAssessmentsBlockedClasses(items: List<FacultyAssessmentsItem>, keyId: String?): Set<String> =
    if (keyId == null) emptySet()
    else items.filter { it.key.id == keyId && (it.status == FacultyAssessmentsStatus.DRAFT || it.status == FacultyAssessmentsStatus.OPEN) }.map { it.schoolClass.id }.toSet()

/** Ticks or unticks one class; a blocked class cannot be ticked. */
fun facultyAssessmentsToggleClass(ticked: Set<String>, classId: String, blocked: Set<String>): Set<String> =
    if (classId in ticked) ticked - classId else if (classId in blocked) ticked else ticked + classId

/** "All classes": ticks every class that can be ticked, or unticks them all when they already are. */
fun facultyAssessmentsToggleAll(classIds: List<String>, ticked: Set<String>, blocked: Set<String>): Set<String> {
    val available = classIds.filter { it !in blocked }
    return if (available.isNotEmpty() && ticked.containsAll(available)) ticked - available.toSet() else ticked + available
}

/** What happened to one class when the batch ran: [assessmentId] is null when it could not even be made; [link] is set when it was opened; [problem] says what went wrong (a made one stays a draft). */
data class FacultyAssessmentsBatchRow(
    val classId: String, val className: String, val title: String, val assessmentId: String? = null, val link: String? = null, val problem: String? = null,
    /** Each class of the row on its own (a shared room has several), so the screen can draw one pill for each and never join them with a plus. */
    val classNames: List<String> = emptyList(),
) {
    val opened: Boolean get() = link != null
}

/** The text "Copy all" puts on the clipboard: a line of class name and link for each class that has a link. */
fun facultyAssessmentsCopyAllText(rows: List<FacultyAssessmentsBatchRow>): String =
    rows.filter { it.link != null }.joinToString("\n") { "${it.className}: ${it.link}" }

fun facultyAssessmentsBatchRowLine(row: FacultyAssessmentsBatchRow): String = when {
    row.opened -> "Open for students"
    row.assessmentId != null -> "Saved as a draft" + (row.problem?.let { ". $it" } ?: "")
    else -> row.problem ?: "Not created"
}

fun facultyAssessmentsProgressLine(progress: FacultyAssessmentsProgress): String = "${progress.written} of ${progress.total} written"

/** Why a draft cannot be opened yet, or null when it can (or when the questionnaire was not read: then the school decides when the button is pressed). */
fun facultyAssessmentsOpenBlock(progress: FacultyAssessmentsProgress?): String? =
    if (progress == null || progress.complete) null else "Write the questionnaire first (${facultyAssessmentsProgressLine(progress)})."

fun facultyAssessmentsSubtitle(item: FacultyAssessmentsItem): String =
    // The classes are drawn as pills of their own. The title usually is the key's name (or starts with it), so it is not said twice.
    listOf(item.schoolClass.subjectName, item.key.name.takeUnless { item.title.contains(it, ignoreCase = true) }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")

/** The classes of an assessment, one name each: the room's own list when it has several, else the one class. */
fun facultyAssessmentsClassNames(item: FacultyAssessmentsItem): List<String> =
    item.classes.map { it.name }.filter { it.isNotBlank() }.ifEmpty { listOf(item.schoolClass.name).filter { it.isNotBlank() } }

/** Which of the pill colours a class gets: the same name always gets the same one, so a class is recognised at a glance wherever it shows. */
fun facultyAssessmentsClassTone(className: String, tones: Int = 6): Int = (className.fold(7) { total, char -> total * 31 + char.code } and 0x7fffffff) % tones

fun facultyAssessmentsCountsLine(counts: FacultyAssessmentsCounts): String = "${counts.enrolled} enrolled · ${counts.submitted} submitted"

const val FACULTY_ASSESSMENTS_LINK_INSTRUCTION = "Students enter with their birthdate (yyyymmdd) followed by the last 4 characters of their ID number."

/** An item counts as written when it has text and every choice the key offers has text or a picture; the server's own `complete` flag is kept as it is. */
private fun FacultyAssessmentsQuestionnaireReply.toProgress(keyId: String): FacultyAssessmentsProgress {
    val choicesPerItem = key.choices
    val written = items.count { item -> item.body.isNotBlank() && item.choices.count { it.body.isNotBlank() || it.image != null } >= choicesPerItem }
    return FacultyAssessmentsProgress(keyId, written, if (key.questions > 0) key.questions else items.size, complete)
}

// ---- Repository, use cases, data ---------------------------------------------------------------------------------------------

interface FacultyAssessmentsRepository {
    suspend fun assessments(): List<FacultyAssessmentsItem>
    suspend fun setup(): FacultyAssessmentsSetup
    suspend fun keysOf(subjectId: String): List<ReadyKey>
    suspend fun progress(keyId: String): FacultyAssessmentsProgress
    /** Makes one draft for [classIds]: one class for a room of its own (called once per class, in order), several for a shared room. */
    suspend fun create(draft: FacultyAssessmentsDraft, keyId: String, classIds: List<String>, title: String): FacultyAssessmentsItem
    /** Opens the assessment for students and returns the link they are given. */
    suspend fun open(assessmentId: String): String
    suspend fun link(assessmentId: String): String
    suspend fun close(assessmentId: String)
    suspend fun delete(assessmentId: String)
}

class LoadFacultyAssessments(private val repository: FacultyAssessmentsRepository) {
    suspend operator fun invoke(): SchoolOutcome<List<FacultyAssessmentsItem>> = schoolOutcomeOf { repository.assessments() }
}

class LoadFacultyAssessmentsSetup(private val repository: FacultyAssessmentsRepository) {
    suspend operator fun invoke(): SchoolOutcome<FacultyAssessmentsSetup> = schoolOutcomeOf { repository.setup() }
}

class LoadFacultyAssessmentsKeys(private val repository: FacultyAssessmentsRepository) {
    suspend operator fun invoke(subjectId: String): SchoolOutcome<List<ReadyKey>> = schoolOutcomeOf { repository.keysOf(subjectId) }
}

class LoadFacultyAssessmentsProgress(private val repository: FacultyAssessmentsRepository) {
    suspend operator fun invoke(keyId: String): SchoolOutcome<FacultyAssessmentsProgress> = schoolOutcomeOf { repository.progress(keyId) }
}

/**
 * Creates one assessment per class, one after another, each with its own room and link, or, when the teacher chose the shared room, ONE assessment for all the classes
 * (titled as typed, no class suffix, and one result row carrying the combined class names). A draft that is not valid is turned down here with the first problem, so the
 * school is never asked. When [FacultyAssessmentsDraft.openNow] is on, each one that was made is opened (never one that failed to be made); a failure on one class
 * does not stop the others, and a made one that could not be opened stays a draft.
 */
class CreateFacultyAssessments(private val repository: FacultyAssessmentsRepository) {
    suspend operator fun invoke(draft: FacultyAssessmentsDraft, keyName: String, classes: List<ClassEntry>): SchoolOutcome<List<FacultyAssessmentsBatchRow>> {
        facultyAssessmentsProblem(draft.copy(classIds = classes.map { it.id }.toSet()), keyName)?.let { return SchoolOutcome.Failure(it) }
        val keyId = draft.keyId ?: return SchoolOutcome.Failure("Choose an answer key.")
        val baseTitle = draft.titleOr(keyName)
        // A shared room is one assessment for every class; separate rooms are one per class.
        val groups: List<List<ClassEntry>> = if (draft.sharesRoom(classes.size)) listOf(classes) else classes.map { listOf(it) }
        val rows = groups.map { group ->
            val title = facultyAssessmentsClassTitle(baseTitle, group.first().name, severalClasses = classes.size > 1 && group.size == 1)
            val row = FacultyAssessmentsBatchRow(group.first().id, facultyAssessmentsClassesLabel(group.map { it.name }), title, classNames = group.map { it.name })
            when (val made = schoolOutcomeOf { repository.create(draft, keyId, group.map { it.id }, title) }) {
                is SchoolOutcome.Failure -> row.copy(problem = made.message)
                is SchoolOutcome.Success ->
                    if (!draft.openNow) row.copy(assessmentId = made.value.id)
                    else when (val opened = schoolOutcomeOf { repository.open(made.value.id) }) {
                        is SchoolOutcome.Success -> row.copy(assessmentId = made.value.id, link = opened.value)
                        is SchoolOutcome.Failure -> row.copy(assessmentId = made.value.id, problem = opened.message)
                    }
            }
        }
        return SchoolOutcome.Success(rows)
    }
}

class OpenFacultyAssessment(private val repository: FacultyAssessmentsRepository) {
    suspend operator fun invoke(assessmentId: String): SchoolOutcome<String> = schoolOutcomeOf { repository.open(assessmentId) }
}

class ShowFacultyAssessmentLink(private val repository: FacultyAssessmentsRepository) {
    suspend operator fun invoke(assessmentId: String): SchoolOutcome<String> = schoolOutcomeOf { repository.link(assessmentId) }
}

class CloseFacultyAssessment(private val repository: FacultyAssessmentsRepository) {
    suspend operator fun invoke(assessmentId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.close(assessmentId) }
}

class DeleteFacultyAssessment(private val repository: FacultyAssessmentsRepository) {
    suspend operator fun invoke(assessmentId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.delete(assessmentId) }
}

/** The data layer: the school's server through [SchoolApi]. */
class FacultyAssessmentsServerRepository(private val api: SchoolApi) : FacultyAssessmentsRepository {
    override suspend fun assessments(): List<FacultyAssessmentsItem> = api.session.get("/v1/assessments", FacultyAssessmentsListReply.serializer()).assessments

    override suspend fun setup(): FacultyAssessmentsSetup {
        val year = api.currentYear()
        return FacultyAssessmentsSetup(api.subjectList(), year?.let { api.classes(it.id) }.orEmpty())
    }

    override suspend fun keysOf(subjectId: String): List<ReadyKey> = api.readyKeys(subjectId)

    override suspend fun progress(keyId: String): FacultyAssessmentsProgress =
        api.session.get("/v1/keys/$keyId/questionnaire", FacultyAssessmentsQuestionnaireReply.serializer()).toProgress(keyId)

    override suspend fun create(draft: FacultyAssessmentsDraft, keyId: String, classIds: List<String>, title: String): FacultyAssessmentsItem =
        api.session.post("/v1/assessments", facultyAssessmentsCreateBody(draft, keyId, classIds, title), FacultyAssessmentsItem.serializer())

    override suspend fun open(assessmentId: String): String {
        api.session.post("/v1/assessments/$assessmentId/open", "{}", JsonElement.serializer())
        return link(assessmentId)
    }

    override suspend fun link(assessmentId: String): String = api.session.get("/v1/assessments/$assessmentId/link", FacultyAssessmentsLinkReply.serializer()).url

    override suspend fun close(assessmentId: String) {
        api.session.post("/v1/assessments/$assessmentId/close", "{}", JsonElement.serializer())
    }

    override suspend fun delete(assessmentId: String) = api.session.delete("/v1/assessments/$assessmentId")
}
