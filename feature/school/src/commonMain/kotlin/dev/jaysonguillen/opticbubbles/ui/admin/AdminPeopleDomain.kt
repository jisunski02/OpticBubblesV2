package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.Dates

// The People screen: who is in the school, the invitations waiting, and what an admin can do about either. The server decides who may; this is the domain.

/** What the People screen needs from the server (the data layer implements it over [SchoolApi]). */
interface AdminPeopleRepository {
    suspend fun users(): List<SchoolUser>
    suspend fun invitations(): List<PendingInvitation>
    /** Faculty are invited into a department ([departmentId]); an admin has none. */
    suspend fun invite(email: String, role: String, departmentId: String?)
    suspend fun departments(): List<AdminDepartment>
    suspend fun cancelInvitation(invitationId: String)
    suspend fun switchOff(userId: String, reason: String?)
    suspend fun switchOn(userId: String)
    suspend fun signOutEverywhere(userId: String)
}

class LoadPeople(private val repository: AdminPeopleRepository) {
    suspend operator fun invoke(): SchoolOutcome<List<SchoolUser>> = schoolOutcomeOf { repository.users() }
}

class LoadPeopleInvitations(private val repository: AdminPeopleRepository) {
    suspend operator fun invoke(): SchoolOutcome<List<PendingInvitation>> = schoolOutcomeOf { repository.invitations() }
}

class InvitePerson(private val repository: AdminPeopleRepository) {
    suspend operator fun invoke(email: String, role: String, departmentId: String? = null): SchoolOutcome<Unit> {
        // A faculty member must have a department, so the school is not even asked without one.
        if (role == "faculty" && departmentId == null) return SchoolOutcome.Failure("Choose the department this faculty member will join.")
        return schoolOutcomeOf { repository.invite(email, role, departmentId) }
    }
}

class LoadPeopleDepartments(private val repository: AdminPeopleRepository) {
    suspend operator fun invoke(): SchoolOutcome<List<AdminDepartment>> = schoolOutcomeOf { repository.departments() }
}

class CancelPeopleInvitation(private val repository: AdminPeopleRepository) {
    suspend operator fun invoke(invitationId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.cancelInvitation(invitationId) }
}

class SwitchOffPerson(private val repository: AdminPeopleRepository) {
    suspend operator fun invoke(userId: String, reason: String?): SchoolOutcome<Unit> = schoolOutcomeOf { repository.switchOff(userId, reason) }
}

class SwitchOnPerson(private val repository: AdminPeopleRepository) {
    suspend operator fun invoke(userId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.switchOn(userId) }
}

class SignOutPersonEverywhere(private val repository: AdminPeopleRepository) {
    suspend operator fun invoke(userId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.signOutEverywhere(userId) }
}

class AdminPeopleServerRepository(private val api: SchoolApi) : AdminPeopleRepository {
    override suspend fun users() = api.users()
    override suspend fun invitations() = api.invitations()
    override suspend fun invite(email: String, role: String, departmentId: String?) = api.invite(email, role, departmentId)
    override suspend fun departments() = api.departments()
    override suspend fun cancelInvitation(invitationId: String) { api.cancelInvitation(invitationId) }
    override suspend fun switchOff(userId: String, reason: String?) = api.disable(userId, reason)
    override suspend fun switchOn(userId: String) = api.enable(userId)
    override suspend fun signOutEverywhere(userId: String) = api.signOutEverywhere(userId)
}

/**
 * One line about a person's account and whether they are using the app right now: "Online now", or "Offline" with when they were last seen. Offline covers
 * both pressing Sign out (shown at once) and an app that was just closed (shown after a few minutes); a session left open somewhere doesn't make anyone look
 * online. The time is on a 12-hour clock with AM or PM, in the time zone of this device (the server keeps UTC; [offsetMillis] is that zone's
 * offset from UTC, passed in only by tests).
 */
fun statusLine(person: SchoolUser, offsetMillis: Long? = null): String {
    val seen = (person.lastActiveAt ?: person.lastLoginAt)?.let { signedInAt(it, offsetMillis) }
    return when (person.status) {
        "active" -> when {
            person.online -> "Online now"
            seen != null -> "Offline · last seen $seen"
            else -> "Hasn't signed in yet"
        }
        "disabled" -> "Switched off"
        else -> person.status.replaceFirstChar { it.uppercase() }
    }
}

/** "Dec 9, 2026 5:23 PM" from the server's "2026-12-09T09:23:45Z"; if that can't be read, just the date part as given. */
internal fun signedInAt(serverTime: String, offsetMillis: Long? = null): String {
    val moment = runCatching { kotlin.time.Instant.parse(serverTime).toEpochMilliseconds() }.getOrNull() ?: return serverTime.take(10)
    return if (offsetMillis == null) Dates.shortWithTime(moment) else Dates.shortWithTime(moment, offsetMillis)
}
