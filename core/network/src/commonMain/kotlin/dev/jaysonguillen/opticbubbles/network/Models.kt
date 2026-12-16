package dev.jaysonguillen.opticbubbles.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Who is signed in, as the server describes them. A faculty member also has a [department], an admin the departments they head ([heads]). */
@Serializable
data class UserInfo(
    val id: String, val name: String, val email: String, val role: String,
    val department: DepartmentInfo? = null,
    val heads: List<DepartmentRef> = emptyList(),
)

/** A department (college) as a faculty member sees theirs: its name and the admin who heads it. */
@Serializable
data class DepartmentInfo(val id: String, val name: String, val head: PersonRef? = null)

/** A person named, such as a department's head. */
@Serializable
data class PersonRef(val id: String, val name: String)

/** A department named, such as one an admin heads. */
@Serializable
data class DepartmentRef(val id: String, val name: String)

@Serializable
data class SchoolInfo(val id: String, val name: String)

@Serializable
data class Capability(val allowed: Boolean, @SerialName("requires_approval") val requiresApproval: Boolean = false)

/**
 * What this person may do, as downloaded from the server. [version] rises whenever anything in it changes, and [validUntil] is how long
 * a device may go on trusting it while offline.
 */
@Serializable
data class Policy(
    val version: Int,
    val status: String,
    val capabilities: Map<String, Capability> = emptyMap(),
    @SerialName("valid_until") val validUntil: String,
) {
    fun allows(capability: String): Boolean = capabilities[capability]?.allowed == true
    fun needsApproval(capability: String): Boolean = capabilities[capability]?.requiresApproval == true
}

/** What the app shows and remembers about the signed-in person. */
@Serializable
data class Account(val user: UserInfo, val school: SchoolInfo, val policy: Policy) {
    /**
     * A name for this person's local database, so each account on a device has its own and one account never sees another's data. The ids are the
     * server's (unique ULIDs), reduced to letters and digits so the name is safe in a file name.
     */
    fun databaseKey(): String = "${school.id}-${user.id}".filter { it.isLetterOrDigit() || it == '-' }
}

@Serializable
internal data class DeviceBody(val uuid: String, val platform: String, val label: String, @SerialName("app_version") val appVersion: String)

@Serializable
internal data class LoginBody(val school: String, val email: String, val password: String, val device: DeviceBody)

@Serializable
internal data class RefreshBody(@SerialName("refresh_token") val refreshToken: String)

/** The answer to signing in or refreshing. */
@Serializable
internal data class TokenReply(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    val user: UserInfo,
    val school: SchoolInfo,
    val policy: Policy,
)

@Serializable
internal data class AcceptBody(val token: String, val name: String, val password: String)

/** `GET /v1/me`. The school here also carries its time zone, which the app does not need yet. */
@Serializable
internal data class MeReply(val user: UserInfo, val school: SchoolInfo, val policy: Policy)

@Serializable
internal data class ErrorEnvelope(val error: ErrorBody)

@Serializable
internal data class ErrorBody(val code: String, val message: String, @SerialName("request_id") val requestId: String? = null)

/** What this device is, sent when signing in so the school can see which devices are in use. */
data class DeviceInfo(val platform: String, val label: String, val appVersion: String)
