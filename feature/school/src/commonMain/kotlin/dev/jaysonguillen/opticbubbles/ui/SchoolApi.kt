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
enum class SchoolArea { People, Permissions }

fun schoolAreasFor(role: String): List<SchoolArea> = when (role) {
    "superadmin" -> listOf(SchoolArea.People, SchoolArea.Permissions)
    "admin" -> listOf(SchoolArea.People)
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

    /** What each role may do: role, then capability. */
    suspend fun capabilities(): Map<String, Map<String, Capability>> = session.get("/v1/capabilities", CapabilitiesReply.serializer()).roles

    suspend fun setCapability(role: String, capability: String, allowed: Boolean, requiresApproval: Boolean) {
        session.put("/v1/capabilities/$role/$capability", json.encodeToString(CapabilityBody.serializer(), CapabilityBody(allowed, requiresApproval && allowed)), JsonElement.serializer())
    }
}
