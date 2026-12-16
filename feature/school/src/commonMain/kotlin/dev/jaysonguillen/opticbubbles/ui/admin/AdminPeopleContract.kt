package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the People screen: the list (asked for again now and then), the invitations (asked for once, and again after one is sent or cancelled), and the actions.

data class AdminPeopleState(
    /** Null until the first answer. */
    val users: List<SchoolUser>? = null,
    val invitations: List<PendingInvitation>? = null,
    /** The departments faculty can be invited into. */
    val departments: List<AdminDepartment> = emptyList(),
    val problem: String? = null,
    val inviting: Boolean = false,
    /** The person the "Switch off?" box is open for. */
    val switchingOff: SchoolUser? = null,
)

sealed interface AdminPeopleIntent {
    data object Start : AdminPeopleIntent

    /** Ask for the people again (the host sends it on a timer and when the app comes back on screen). */
    data object Refresh : AdminPeopleIntent
    data object OpenInvite : AdminPeopleIntent
    data object CloseInvite : AdminPeopleIntent
    data class Invite(val email: String, val role: String, val departmentId: String? = null) : AdminPeopleIntent
    data class CancelInvitation(val invitationId: String) : AdminPeopleIntent
    data class AskSwitchOff(val person: SchoolUser) : AdminPeopleIntent
    data object CloseSwitchOff : AdminPeopleIntent
    data class SwitchOff(val person: SchoolUser, val reason: String?) : AdminPeopleIntent
    data class SwitchOn(val userId: String) : AdminPeopleIntent
    data class SignOutEverywhere(val userId: String) : AdminPeopleIntent
}

sealed interface AdminPeopleResult {
    data class UsersLoaded(val users: List<SchoolUser>) : AdminPeopleResult
    data class InvitationsLoaded(val invitations: List<PendingInvitation>) : AdminPeopleResult
    data class DepartmentsLoaded(val departments: List<AdminDepartment>) : AdminPeopleResult
    data class Failed(val message: String) : AdminPeopleResult
    data object ActionDone : AdminPeopleResult
    data object InviteOpened : AdminPeopleResult
    data object InviteClosed : AdminPeopleResult
    data class SwitchOffAsked(val person: SchoolUser) : AdminPeopleResult
    data object SwitchOffClosed : AdminPeopleResult
}

fun reduceAdminPeople(state: AdminPeopleState, result: AdminPeopleResult): AdminPeopleState = when (result) {
    is AdminPeopleResult.UsersLoaded -> state.copy(users = result.users)
    is AdminPeopleResult.InvitationsLoaded -> state.copy(invitations = result.invitations)
    is AdminPeopleResult.DepartmentsLoaded -> state.copy(departments = result.departments)
    is AdminPeopleResult.Failed -> state.copy(problem = result.message)
    AdminPeopleResult.ActionDone -> state.copy(problem = null)
    AdminPeopleResult.InviteOpened -> state.copy(inviting = true)
    AdminPeopleResult.InviteClosed -> state.copy(inviting = false)
    is AdminPeopleResult.SwitchOffAsked -> state.copy(switchingOff = result.person)
    AdminPeopleResult.SwitchOffClosed -> state.copy(switchingOff = null)
}

class AdminPeopleStore(
    private val loadPeople: LoadPeople,
    private val loadInvitations: LoadPeopleInvitations,
    private val invitePerson: InvitePerson,
    private val cancelInvitation: CancelPeopleInvitation,
    private val switchOffPerson: SwitchOffPerson,
    private val switchOnPerson: SwitchOnPerson,
    private val signOutPerson: SignOutPersonEverywhere,
    scope: CoroutineScope,
    /** Not needed by a screen that never invites faculty (and by older callers). */
    private val loadDepartments: LoadPeopleDepartments? = null,
) : MviStore<AdminPeopleState, AdminPeopleIntent, AdminPeopleResult, Nothing>(AdminPeopleState(), scope) {

    override fun reduce(state: AdminPeopleState, result: AdminPeopleResult) = reduceAdminPeople(state, result)

    override fun onIntent(intent: AdminPeopleIntent) {
        when (intent) {
            AdminPeopleIntent.Start -> scope.launch { reloadUsers(); reloadInvitations(); reloadDepartments() }
            AdminPeopleIntent.Refresh -> scope.launch { reloadUsers() }
            AdminPeopleIntent.OpenInvite -> dispatch(AdminPeopleResult.InviteOpened)
            AdminPeopleIntent.CloseInvite -> dispatch(AdminPeopleResult.InviteClosed)
            is AdminPeopleIntent.Invite -> { dispatch(AdminPeopleResult.InviteClosed); act { invitePerson(intent.email, intent.role, intent.departmentId) } }
            is AdminPeopleIntent.CancelInvitation -> act { cancelInvitation(intent.invitationId) }
            is AdminPeopleIntent.AskSwitchOff -> dispatch(AdminPeopleResult.SwitchOffAsked(intent.person))
            AdminPeopleIntent.CloseSwitchOff -> dispatch(AdminPeopleResult.SwitchOffClosed)
            is AdminPeopleIntent.SwitchOff -> { dispatch(AdminPeopleResult.SwitchOffClosed); act { switchOffPerson(intent.person.id, intent.reason) } }
            is AdminPeopleIntent.SwitchOn -> act { switchOnPerson(intent.userId) }
            is AdminPeopleIntent.SignOutEverywhere -> act { signOutPerson(intent.userId) }
        }
    }

    /** Runs an action; when it worked both lists are asked for again, when it didn't the server's words are shown. */
    private fun act(action: suspend () -> SchoolOutcome<Unit>) {
        scope.launch {
            when (val outcome = action()) {
                is SchoolOutcome.Success -> { dispatch(AdminPeopleResult.ActionDone); reloadUsers(); reloadInvitations() }
                is SchoolOutcome.Failure -> dispatch(AdminPeopleResult.Failed(outcome.message))
            }
        }
    }

    private suspend fun reloadUsers() {
        when (val outcome = loadPeople()) {
            is SchoolOutcome.Success -> dispatch(AdminPeopleResult.UsersLoaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(AdminPeopleResult.Failed(outcome.message))
        }
    }

    private suspend fun reloadDepartments() {
        // Only for an admin or the superadmin; a refusal here is not worth a message, the invite box simply has no department to offer.
        val outcome = loadDepartments?.invoke() ?: return
        if (outcome is SchoolOutcome.Success) dispatch(AdminPeopleResult.DepartmentsLoaded(outcome.value))
    }

    private suspend fun reloadInvitations() {
        when (val outcome = loadInvitations()) {
            is SchoolOutcome.Success -> dispatch(AdminPeopleResult.InvitationsLoaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(AdminPeopleResult.Failed(outcome.message))
        }
    }
}
