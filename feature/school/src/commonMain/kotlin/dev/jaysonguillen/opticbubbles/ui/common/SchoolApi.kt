package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.Capability
import dev.jaysonguillen.opticbubbles.network.SessionManager
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

@Serializable
data class SchoolUser(
    val id: String, val name: String, val email: String, val role: String, val status: String,
    @SerialName("last_login_at") val lastLoginAt: String? = null,
    /** Has a session that hasn't ended. */
    @SerialName("signed_in") val signedIn: Boolean = false,
    /** Their app asked the server within the last few minutes. */
    val online: Boolean = false,
    @SerialName("last_active_at") val lastActiveAt: String? = null,
    /** The department (college) a faculty member belongs to; null for an admin or the superadmin. */
    val department: SchoolDepartmentRef? = null,
)

/** A department named: where a faculty member belongs. */
@Serializable data class SchoolDepartmentRef(val id: String, val name: String = "")

@Serializable
data class PendingInvitation(
    val id: String, val email: String, val role: String, val status: String, @SerialName("expires_at") val expiresAt: String = "",
    /** The department an invited faculty member will join. */
    val department: SchoolDepartmentRef? = null,
)

/** An answer key an admin is asked to approve. */
@Serializable
data class ReadyKey(
    val id: String, val name: String, val subject: SubjectRef, val questions: Int, val choices: Int,
    @SerialName("created_by") val createdBy: String? = null,
)

@Serializable data class SubjectRef(val id: String, val name: String = "")


@Serializable data class StudentEntry(val id: String, val name: String, @SerialName("student_no") val studentNo: String? = null, val archived: Boolean = false)

/**
 * Whether a student has a link, how it has been used and when it expires. While it has not expired the server also sends the link and the PIN ([url], [pin]) so
 * they can be copied again; an expired link, or one made before links could be copied, comes without them.
 */
@Serializable
data class LinkStatus(
    val active: Boolean = false,
    @SerialName("issued_at") val issuedAt: String? = null, @SerialName("last_viewed_at") val lastViewedAt: String? = null,
    @SerialName("view_count") val viewCount: Int = 0, val locked: Boolean = false,
    @SerialName("expires_at") val expiresAt: String? = null, val expired: Boolean = false, val url: String? = null, val pin: String? = null,
) {
    /** True when there is a live link that has not expired and the server handed it over, so it can be copied as it is. */
    val canCopy: Boolean get() = active && !expired && url != null && pin != null
}

/** The link and PIN to hand to a student, and whether making them needed a new link (the old one had expired, was taken back, or could not be copied). */
data class CopyableLink(val url: String, val pin: String, val madeNew: Boolean)

/** A new link and its PIN, shown once. */
@Serializable data class IssuedLink(val url: String, val pin: String)

@Serializable internal data class SchoolSubjectsReply(val subjects: List<SubjectRef>)
@Serializable internal data class ReadyKeysReply(val keys: List<ReadyKey>)
@Serializable private data class StudentSearchReply(val students: List<StudentEntry>)
@Serializable private data class UsersReply(val users: List<SchoolUser>)
@Serializable private data class InvitationsReply(val invitations: List<PendingInvitation>)
@Serializable private data class CapabilitiesReply(val roles: Map<String, Map<String, Capability>>)
@Serializable private data class InviteBody(val email: String, val role: String, @SerialName("department_id") val departmentId: String? = null)
@Serializable private data class ReasonBody(val reason: String? = null)
@Serializable private data class CapabilityBody(val allowed: Boolean, @SerialName("requires_approval") val requiresApproval: Boolean)

/** The roles an invitation can be for, by who is inviting: a superadmin brings in admins and faculty, an admin brings in faculty. */
fun rolesThatCanBeInvitedBy(role: String): List<String> = when (role) {
    "superadmin" -> listOf("admin", "faculty")
    "admin" -> listOf("faculty")
    else -> emptyList()
}

/** What each role's school screens offer: a faculty member gets none, an admin the people, a superadmin the people and the permissions. */
enum class SchoolArea { People, Departments, Teaching, Corrections, FacultyFeatures, PassingRates, BoardRules, Overrides, Keys, AnswerSheets, BoardExams, ClassResults, OnlineAssessment, Questionnaires, Releases, StudentLinks, Rechecks, Calendar, Permissions, Audit }

fun schoolAreasFor(role: String, allows: (String) -> Boolean = { true }): List<SchoolArea> = areasFor(role, allows)

/** Only a superadmin may switch an account off or on, or sign it out everywhere. */
fun canManageAccounts(role: String) = role == "superadmin"

/** The school management calls: the people, invitations and what each role may do. The server decides who may; this just asks. */
class SchoolApi(internal val session: SessionManager) {
    internal val json = Json { encodeDefaults = true; explicitNulls = false }

    suspend fun users(): List<SchoolUser> = session.get("/v1/users", UsersReply.serializer()).users
    suspend fun invitations(): List<PendingInvitation> = session.get("/v1/invitations", InvitationsReply.serializer()).invitations

    /** Faculty are invited into a department ([departmentId]); an admin has none. */
    suspend fun invite(email: String, role: String, departmentId: String? = null) {
        session.post("/v1/invitations", json.encodeToString(InviteBody.serializer(), InviteBody(email.trim(), role, departmentId)), JsonElement.serializer())
    }

    suspend fun cancelInvitation(id: String) = session.delete("/v1/invitations/$id")

    suspend fun disable(userId: String, reason: String?) {
        session.post("/v1/users/$userId/disable", json.encodeToString(ReasonBody.serializer(), ReasonBody(reason?.trim()?.takeIf { it.isNotEmpty() })), JsonElement.serializer())
    }

    suspend fun enable(userId: String) {
        session.post("/v1/users/$userId/enable", "{}", JsonElement.serializer())
    }

    suspend fun signOutEverywhere(userId: String) {
        session.post("/v1/users/$userId/sign-out", "{}", JsonElement.serializer())
    }

    /** Answer keys waiting for approval, across every subject. */
    suspend fun students(search: String): List<StudentEntry> {
        val query = if (search.isBlank()) "" else "&search=" + search.trim().encodeUrl()
        return session.get("/v1/students?limit=50$query", StudentSearchReply.serializer()).students
    }

    /** A student's link belongs to one subject (its page shows only that subject's scores); no [subjectId] asks for an older link that shows every subject. */
    suspend fun linkStatus(studentId: String, subjectId: String? = null): LinkStatus =
        session.get("/v1/students/$studentId/access-link" + subjectQuery(subjectId), LinkStatus.serializer())

    private fun subjectQuery(subjectId: String?): String = if (subjectId.isNullOrBlank()) "" else "?subject_id=" + subjectId.encodeUrl()

    /**
     * What "Copy link" does: asks the server right now whether the student's link is still good, and hands it over if it is. Only when it has expired (or there is
     * none, or it was made before links could be copied) is a new link made, and that one is handed over instead.
     */
    suspend fun linkToCopy(studentId: String, subjectId: String? = null): CopyableLink {
        val current = linkStatus(studentId, subjectId)
        if (current.canCopy) return CopyableLink(current.url!!, current.pin!!, madeNew = false)
        val made = issueLink(studentId, subjectId)
        return CopyableLink(made.url, made.pin, madeNew = true)
    }

    /** Makes a new link and PIN, ending any earlier one. They are shown once, then only a hash is kept on the server. */
    suspend fun issueLink(studentId: String, subjectId: String? = null): IssuedLink =
        session.post("/v1/students/$studentId/access-link", if (subjectId.isNullOrBlank()) "{}" else """{"subject_id":"$subjectId"}""", IssuedLink.serializer())

    suspend fun revokeLink(studentId: String, subjectId: String? = null) = session.delete("/v1/students/$studentId/access-link" + subjectQuery(subjectId))

    /** What each role may do: role, then capability. */
    suspend fun capabilities(): Map<String, Map<String, Capability>> = session.get("/v1/capabilities", CapabilitiesReply.serializer()).roles

    suspend fun setCapability(role: String, capability: String, allowed: Boolean, requiresApproval: Boolean) {
        session.put("/v1/capabilities/$role/$capability", json.encodeToString(CapabilityBody.serializer(), CapabilityBody(allowed, requiresApproval && allowed)), JsonElement.serializer())
    }
}

/** Percent-encodes [this] for a query string. */
internal fun String.encodeUrl(): String = buildString {
    for (byte in this@encodeUrl.encodeToByteArray()) {
        val value = byte.toInt() and 0xff
        val char = value.toChar()
        if (char.isLetterOrDigit() && value < 128 || char in "-._~") append(char) else append('%').append(value.toString(16).uppercase().padStart(2, '0'))
    }
}

/** An answer key's letters in groups of ten, such as "1-10: ABCDABCDAB", so a reviewer can check them against a paper key. */
fun answerRows(answers: String): List<String> = answers.chunked(10).mapIndexed { index, group -> "${index * 10 + 1}-${index * 10 + group.length}: $group" }
