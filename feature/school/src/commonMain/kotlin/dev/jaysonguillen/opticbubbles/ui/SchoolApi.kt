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
)

@Serializable
data class PendingInvitation(val id: String, val email: String, val role: String, val status: String, @SerialName("expires_at") val expiresAt: String = "")

/** An answer key an admin is asked to approve. */
@Serializable
data class KeyToApprove(
    val id: String, val name: String, val subject: SubjectRef, val questions: Int, val choices: Int,
    @SerialName("created_by") val createdBy: String? = null,
)

@Serializable data class SubjectRef(val id: String, val name: String = "")

@Serializable data class KeyAnswers(val answers: String = "", @SerialName("also_accept") val alsoAccept: List<String> = emptyList())

@Serializable data class StudentEntry(val id: String, val name: String, @SerialName("student_no") val studentNo: String? = null, val archived: Boolean = false)

/** Whether a student has a link, and how it has been used. The link and PIN themselves are never kept, only shown when made. */
@Serializable
data class LinkStatus(
    val active: Boolean = false,
    @SerialName("issued_at") val issuedAt: String? = null, @SerialName("last_viewed_at") val lastViewedAt: String? = null,
    @SerialName("view_count") val viewCount: Int = 0, val locked: Boolean = false,
)

/** A new link and its PIN, shown once. */
@Serializable data class IssuedLink(val url: String, val pin: String)

@Serializable private data class SchoolSubjectsReply(val subjects: List<SubjectRef>)
@Serializable private data class KeysToApproveReply(val keys: List<KeyToApprove>)
@Serializable private data class StudentSearchReply(val students: List<StudentEntry>)
@Serializable private data class RejectBody(val reason: String)
@Serializable private data class UsersReply(val users: List<SchoolUser>)
@Serializable private data class InvitationsReply(val invitations: List<PendingInvitation>)
@Serializable private data class CapabilitiesReply(val roles: Map<String, Map<String, Capability>>)
@Serializable private data class InviteBody(val email: String, val role: String)
@Serializable private data class ReasonBody(val reason: String? = null)
@Serializable private data class CapabilityBody(val allowed: Boolean, @SerialName("requires_approval") val requiresApproval: Boolean)

/** The roles an invitation can be for, by who is inviting: a superadmin brings in admins and faculty, an admin brings in faculty. */
fun rolesThatCanBeInvitedBy(role: String): List<String> = when (role) {
    "superadmin" -> listOf("admin", "faculty")
    "admin" -> listOf("faculty")
    else -> emptyList()
}

/** What each role's school screens offer: a faculty member gets none, an admin the people, a superadmin the people and the permissions. */
enum class SchoolArea { People, Keys, StudentLinks, Permissions }

fun schoolAreasFor(role: String): List<SchoolArea> = when (role) {
    "superadmin" -> listOf(SchoolArea.People, SchoolArea.Keys, SchoolArea.StudentLinks, SchoolArea.Permissions)
    "admin" -> listOf(SchoolArea.People, SchoolArea.Keys, SchoolArea.StudentLinks)
    else -> emptyList()
}

/** Only a superadmin may switch an account off or on, or sign it out everywhere. */
fun canManageAccounts(role: String) = role == "superadmin"

/** The school management calls: the people, invitations and what each role may do. The server decides who may; this just asks. */
class SchoolApi(private val session: SessionManager) {
    private val json = Json { encodeDefaults = true; explicitNulls = false }

    suspend fun users(): List<SchoolUser> = session.get("/v1/users", UsersReply.serializer()).users
    suspend fun invitations(): List<PendingInvitation> = session.get("/v1/invitations", InvitationsReply.serializer()).invitations

    suspend fun invite(email: String, role: String) {
        session.post("/v1/invitations", json.encodeToString(InviteBody.serializer(), InviteBody(email.trim(), role)), JsonElement.serializer())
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
    suspend fun keysWaitingForApproval(): List<KeyToApprove> {
        val result = mutableListOf<KeyToApprove>()
        for (subject in session.get("/v1/subjects", SchoolSubjectsReply.serializer()).subjects) {
            result += session.get("/v1/subjects/${subject.id}/keys?status=pending", KeysToApproveReply.serializer()).keys
        }
        return result
    }

    suspend fun keyAnswers(keyId: String): KeyAnswers = session.get("/v1/keys/$keyId", KeyAnswers.serializer())

    suspend fun approveKey(keyId: String) {
        session.post("/v1/keys/$keyId/approve", "{}", JsonElement.serializer())
    }

    suspend fun sendKeyBack(keyId: String, reason: String) {
        session.post("/v1/keys/$keyId/reject", json.encodeToString(RejectBody.serializer(), RejectBody(reason.trim())), JsonElement.serializer())
    }

    suspend fun students(search: String): List<StudentEntry> {
        val query = if (search.isBlank()) "" else "&search=" + search.trim().encodeUrl()
        return session.get("/v1/students?limit=50$query", StudentSearchReply.serializer()).students
    }

    suspend fun linkStatus(studentId: String): LinkStatus = session.get("/v1/students/$studentId/access-link", LinkStatus.serializer())

    /** Makes a new link and PIN, ending any earlier one. They are shown once, then only a hash is kept on the server. */
    suspend fun issueLink(studentId: String): IssuedLink = session.post("/v1/students/$studentId/access-link", "{}", IssuedLink.serializer())

    suspend fun revokeLink(studentId: String) = session.delete("/v1/students/$studentId/access-link")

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
