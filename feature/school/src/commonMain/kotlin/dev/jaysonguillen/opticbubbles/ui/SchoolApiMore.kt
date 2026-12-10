package dev.jaysonguillen.opticbubbles.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// ---- The calendar -------------------------------------------------------------------------------------------------------

@Serializable data class TermEntry(val id: String, val name: String, val position: Int = 0, @SerialName("is_current") val isCurrent: Boolean = false)

@Serializable
data class YearEntry(
    val id: String, val label: String, @SerialName("starts_on") val startsOn: String = "", @SerialName("ends_on") val endsOn: String = "",
    @SerialName("is_current") val isCurrent: Boolean = false, val terms: List<TermEntry> = emptyList(),
)

// ---- Subjects, classes and who teaches them ------------------------------------------------------------------------------

@Serializable data class YearRef(val id: String, val label: String = "")
@Serializable data class TeacherRef(val id: String, val name: String)

@Serializable
data class ClassEntry(
    val id: String, val name: String, val subject: SubjectRef, @SerialName("school_year") val schoolYear: YearRef,
    val faculty: List<TeacherRef> = emptyList(), val archived: Boolean = false,
)

// ---- Corrections waiting for a decision ----------------------------------------------------------------------------------

@Serializable data class ChangedItem(val item: Int, val from: String, val to: String)

@Serializable
data class WaitingCorrection(
    val id: String, @SerialName("scan_id") val scanId: String, val student: String? = null, val key: String, @SerialName("class") val className: String,
    @SerialName("requested_by") val requestedBy: String, @SerialName("reason_code") val reasonCode: String, @SerialName("reason_note") val reasonNote: String? = null,
    @SerialName("score_before") val scoreBefore: Int, @SerialName("score_after") val scoreAfter: Int, val total: Int, val items: List<ChangedItem> = emptyList(),
)

// ---- The audit log ---------------------------------------------------------------------------------------------------------

@Serializable
data class AuditLine(
    val id: Long, val at: String, @SerialName("actor_type") val actorType: String, val actor: String, val action: String, val summary: String,
    @SerialName("entity_ref") val entityRef: String? = null,
)

@Serializable data class AuditPage(val entries: List<AuditLine> = emptyList(), @SerialName("next_before") val nextBefore: Long? = null)

@Serializable
data class AuditCheck(
    val intact: Boolean, @SerialName("entries_checked") val entriesChecked: Int = 0,
    @SerialName("first_broken_entry_id") val firstBrokenEntryId: Long? = null, val problem: String? = null,
)

// ---- Releasing results -------------------------------------------------------------------------------------------------------

@Serializable private data class ReleasedClass(@SerialName("class") val schoolClass: SubjectRef)
@Serializable private data class ReleasesListReply(val releases: List<ReleasedClass>)
@Serializable private data class SchoolYearsListReply(@SerialName("school_years") val schoolYears: List<YearEntry>)
@Serializable private data class SchoolClassesListReply(val classes: List<ClassEntry>)
@Serializable private data class WaitingCorrectionsReply(val corrections: List<WaitingCorrection>)
@Serializable private data class NewSubjectBody(val name: String)
@Serializable private data class NewClassBody(val name: String, @SerialName("school_year_id") val schoolYearId: String)
@Serializable private data class NewStudentBody(val name: String, @SerialName("student_no") val studentNo: String? = null)
@Serializable private data class NewYearBody(val label: String, @SerialName("starts_on") val startsOn: String, @SerialName("ends_on") val endsOn: String)
@Serializable private data class NewTermBody(val name: String, val position: Int, @SerialName("starts_on") val startsOn: String, @SerialName("ends_on") val endsOn: String)
@Serializable private data class TurnDownBody(val reason: String)

suspend fun SchoolApi.schoolYears(): List<YearEntry> = session.get("/v1/school-years", SchoolYearsListReply.serializer()).schoolYears

suspend fun SchoolApi.currentYear(): YearEntry? = schoolYears().firstOrNull { it.isCurrent }

suspend fun SchoolApi.createYear(label: String, startsOn: String, endsOn: String) {
    session.post("/v1/school-years", json.encodeToString(NewYearBody.serializer(), NewYearBody(label.trim(), startsOn.trim(), endsOn.trim())), JsonElement.serializer())
}

suspend fun SchoolApi.makeYearCurrent(yearId: String) {
    session.post("/v1/school-years/$yearId/current", "{}", JsonElement.serializer())
}

suspend fun SchoolApi.createTerm(yearId: String, name: String, position: Int, startsOn: String, endsOn: String) {
    session.post("/v1/school-years/$yearId/terms", json.encodeToString(NewTermBody.serializer(), NewTermBody(name.trim(), position, startsOn.trim(), endsOn.trim())), JsonElement.serializer())
}

suspend fun SchoolApi.makeTermCurrent(termId: String) {
    session.post("/v1/terms/$termId/current", "{}", JsonElement.serializer())
}

suspend fun SchoolApi.subjectList(): List<SubjectRef> = session.get("/v1/subjects", SchoolSubjectsReply.serializer()).subjects

suspend fun SchoolApi.createSubject(name: String) {
    session.post("/v1/subjects", json.encodeToString(NewSubjectBody.serializer(), NewSubjectBody(name.trim())), JsonElement.serializer())
}

suspend fun SchoolApi.classes(yearId: String): List<ClassEntry> =
    session.get("/v1/classes?school_year=$yearId", SchoolClassesListReply.serializer()).classes.filter { !it.archived }

suspend fun SchoolApi.createClass(subjectId: String, name: String, yearId: String) {
    session.post("/v1/subjects/$subjectId/classes", json.encodeToString(NewClassBody.serializer(), NewClassBody(name.trim(), yearId)), JsonElement.serializer())
}

suspend fun SchoolApi.assignTeacher(classId: String, teacherId: String) {
    session.put("/v1/classes/$classId/faculty/$teacherId", null, JsonElement.serializer())
}

suspend fun SchoolApi.removeTeacher(classId: String, teacherId: String) = session.delete("/v1/classes/$classId/faculty/$teacherId")

suspend fun SchoolApi.addStudent(classId: String, name: String, studentNo: String) {
    session.post("/v1/classes/$classId/students", json.encodeToString(NewStudentBody.serializer(), NewStudentBody(name.trim(), studentNo.trim().takeIf { it.isNotEmpty() })), JsonElement.serializer())
}

/** The answer keys of a subject that are ready to score with (approved or locked). */
suspend fun SchoolApi.readyKeys(subjectId: String): List<ReadyKey> =
    listOf("approved", "locked").flatMap { status -> session.get("/v1/subjects/$subjectId/keys?status=$status", ReadyKeysReply.serializer()).keys }.sortedBy { it.name }

// ---- One link for a whole subject -------------------------------------------------------------------------------------

/**
 * Whether a subject has a results link, how it has been used and when it expires. While it has not expired the server also sends the link ([url]) so it can be
 * copied again; an expired link, or one made before links expired, comes without it.
 */
@Serializable
data class SubjectLinkStatus(
    val active: Boolean = false, @SerialName("issued_at") val issuedAt: String? = null, @SerialName("last_viewed_at") val lastViewedAt: String? = null,
    @SerialName("view_count") val viewCount: Int = 0,
    @SerialName("expires_at") val expiresAt: String? = null, val expired: Boolean = false, val url: String? = null,
) {
    /** True when there is a live link that has not expired and the server handed it over, so it can be copied as it is. */
    val canCopy: Boolean get() = active && !expired && url != null
}

/** The subject link to hand to students, and whether getting it needed a new link (the old one had expired, was taken back, or could not be copied). */
data class CopyableSubjectLink(val url: String, val madeNew: Boolean)

/** A new subject link, shown once. Students open it with their birthdate (yyyymmdd) followed by the last 4 characters of their ID number: there is no PIN. */
@Serializable data class IssuedSubjectLink(val url: String)

suspend fun SchoolApi.subjectLinkStatus(subjectId: String): SubjectLinkStatus = session.get("/v1/subjects/$subjectId/access-link", SubjectLinkStatus.serializer())

/**
 * What "Copy link" does for a subject: asks the server right now whether the subject's link is still good and hands it over if it is. Only when it has expired
 * (or there is none, or it was made before links expired) is a new link made, and that one is handed over instead.
 */
suspend fun SchoolApi.subjectLinkToCopy(subjectId: String): CopyableSubjectLink {
    val current = subjectLinkStatus(subjectId)
    if (current.canCopy) return CopyableSubjectLink(current.url!!, madeNew = false)
    return CopyableSubjectLink(issueSubjectLink(subjectId).url, madeNew = true)
}

/** Makes the subject's link, ending any earlier one at once. */
suspend fun SchoolApi.issueSubjectLink(subjectId: String): IssuedSubjectLink = session.post("/v1/subjects/$subjectId/access-link", "{}", IssuedSubjectLink.serializer())

suspend fun SchoolApi.revokeSubjectLink(subjectId: String) = session.delete("/v1/subjects/$subjectId/access-link")

/** The ids of the classes this key's results are released to. */
suspend fun SchoolApi.releasedClasses(keyId: String): Set<String> =
    session.get("/v1/keys/$keyId/releases", ReleasesListReply.serializer()).releases.map { it.schoolClass.id }.toSet()

suspend fun SchoolApi.waitingCorrections(): List<WaitingCorrection> = session.get("/v1/corrections", WaitingCorrectionsReply.serializer()).corrections

suspend fun SchoolApi.approveCorrection(correctionId: String) {
    session.post("/v1/corrections/$correctionId/approve", "{}", JsonElement.serializer())
}

suspend fun SchoolApi.turnDownCorrection(correctionId: String, reason: String) {
    session.post("/v1/corrections/$correctionId/reject", json.encodeToString(TurnDownBody.serializer(), TurnDownBody(reason.trim())), JsonElement.serializer())
}

/** One line per changed item for an admin to read: "Item 3: B to C". Blank, two-marked and unset answers are named. */
fun itemLines(items: List<ChangedItem>): List<String> = items.map { "Item ${it.item}: ${keyLetters(it.from)} to ${keyLetters(it.to)}" }

private fun keyLetters(letters: String) = if (letters == "_") "not set" else letters.replace("/", " or ")

suspend fun SchoolApi.audit(before: Long?, actionPrefix: String?): AuditPage {
    val query = buildList {
        add("limit=30")
        if (before != null) add("before=$before")
        if (!actionPrefix.isNullOrEmpty()) add("action=${actionPrefix.encodeUrl()}")
    }.joinToString("&")
    return session.get("/v1/audit?$query", AuditPage.serializer())
}

suspend fun SchoolApi.verifyAudit(): AuditCheck = session.get("/v1/audit/verify", AuditCheck.serializer())

/** "Item 3: B to A, item 5: _ to C". Blank, multiple and partial marks are named. */
fun describeChanges(items: List<ChangedItem>): String = items.joinToString(", ") { "item ${it.item}: ${markName(it.from)} to ${markName(it.to)}" }

private fun markName(mark: String) = when (mark) { "_" -> "blank"; "*" -> "two marked"; "~" -> "partly shaded"; else -> mark }

fun reasonLabel(code: String) = when (code) {
    "misread" -> "Misread"
    "faint_pencil" -> "Faint pencil"
    "erasure" -> "Erasure"
    "multiple_marks" -> "More than one mark"
    else -> "Other"
}

/** The areas of the school screens a person gets: by role, and for faculty also by what their school switched on. */
fun areasFor(role: String, allows: (String) -> Boolean): List<SchoolArea> = when (role) {
    "superadmin" -> listOf(
        SchoolArea.People, SchoolArea.Teaching, SchoolArea.Corrections, SchoolArea.Releases, SchoolArea.StudentLinks,
        SchoolArea.Rechecks, SchoolArea.Calendar, SchoolArea.Permissions, SchoolArea.Audit,
    )
    "admin" -> listOf(
        SchoolArea.People, SchoolArea.Teaching, SchoolArea.Corrections, SchoolArea.Releases, SchoolArea.StudentLinks, SchoolArea.Rechecks,
    )
    "faculty" -> buildList {
        add(SchoolArea.StudentLinks)
        if (allows(Capabilities.RELEASE_RESULTS)) add(SchoolArea.Releases)
        if (allows(Capabilities.REVIEW_RECHECKS)) add(SchoolArea.Rechecks)
    }
    else -> emptyList()
}
