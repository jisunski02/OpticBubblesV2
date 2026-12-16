package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.Capability

// What each role may do: the switch matrix the superadmin edits. The server keeps the matrix; this is the domain of showing and changing it.

/** The roles whose switches can be edited (a superadmin always can do everything). */
internal val PERMISSION_ROLES = listOf("faculty", "admin", "student")

/** The faculty tools: each one a switch of its own. They are for staff, so a student never has them. */
internal val FACULTY_TOOL_IDS = listOf(
    Capabilities.RELEASE_NOW, Capabilities.SCHEDULE_RELEASE, Capabilities.RELEASE_BULK, Capabilities.WITHDRAW_RELEASE, Capabilities.RELEASE_OVERRIDE,
    Capabilities.EXAM_PAGE_OPTIONS, Capabilities.REVIEW_RECHECKS, Capabilities.BOARD_EXAMS, Capabilities.SCAN_SHEETS,
)

internal val PERMISSION_CAPABILITY_IDS = listOf(
    Capabilities.MANAGE_KEYS, Capabilities.MANAGE_STUDENTS, Capabilities.CORRECT_SCORES,
    Capabilities.SET_PASSING_MARKS, Capabilities.RELEASE_RESULTS, Capabilities.SHOW_MARKED_SHEETS,
) + FACULTY_TOOL_IDS + Capabilities.RECHECK_REQUESTS

/** Whether [role] gets a switch for [capabilityId] at all. */
internal fun permissionSwitchShown(role: String, capabilityId: String): Boolean = when {
    // Only faculty make answer keys (admins and the superadmin look at them), so the switch is only theirs.
    capabilityId == Capabilities.MANAGE_KEYS -> role == "faculty"
    capabilityId in FACULTY_TOOL_IDS -> role != "student"
    // Asking for a recheck is the student's own switch.
    capabilityId == Capabilities.RECHECK_REQUESTS -> role == "student"
    else -> true
}

interface SuperadminPermissionsRepository {
    suspend fun matrix(): Map<String, Map<String, Capability>>
    suspend fun change(role: String, capabilityId: String, allowed: Boolean, requiresApproval: Boolean)
}

class LoadPermissions(private val repository: SuperadminPermissionsRepository) {
    suspend operator fun invoke(): SchoolOutcome<Map<String, Map<String, Capability>>> = schoolOutcomeOf { repository.matrix() }
}

class ChangePermission(private val repository: SuperadminPermissionsRepository) {
    suspend operator fun invoke(role: String, capabilityId: String, allowed: Boolean, requiresApproval: Boolean): SchoolOutcome<Unit> =
        schoolOutcomeOf { repository.change(role, capabilityId, allowed, requiresApproval) }
}

class SuperadminPermissionsServerRepository(private val api: SchoolApi) : SuperadminPermissionsRepository {
    override suspend fun matrix() = api.capabilities()
    override suspend fun change(role: String, capabilityId: String, allowed: Boolean, requiresApproval: Boolean) = api.setCapability(role, capabilityId, allowed, requiresApproval)
}
