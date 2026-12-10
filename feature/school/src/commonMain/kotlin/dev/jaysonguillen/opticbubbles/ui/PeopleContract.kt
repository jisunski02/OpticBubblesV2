package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the People screen: the list (asked for again now and then), the invitations (asked for once, and again after one is sent or cancelled), and the actions.

data class PeopleState(
    /** Null until the first answer. */
    val users: List<SchoolUser>? = null,
    val invitations: List<PendingInvitation>? = null,
    val problem: String? = null,
    val inviting: Boolean = false,
    /** The person the "Switch off?" box is open for. */
    val switchingOff: SchoolUser? = null,
)

sealed interface PeopleIntent {
    data object Start : PeopleIntent

    /** Ask for the people again (the host sends it on a timer and when the app comes back on screen). */
    data object Refresh : PeopleIntent
    data object OpenInvite : PeopleIntent
    data object CloseInvite : PeopleIntent
    data class Invite(val email: String, val role: String) : PeopleIntent
    data class CancelInvitation(val invitationId: String) : PeopleIntent
    data class AskSwitchOff(val person: SchoolUser) : PeopleIntent
    data object CloseSwitchOff : PeopleIntent
    data class SwitchOff(val person: SchoolUser, val reason: String?) : PeopleIntent
    data class SwitchOn(val userId: String) : PeopleIntent
    data class SignOutEverywhere(val userId: String) : PeopleIntent
}

sealed interface PeopleResult {
    data class UsersLoaded(val users: List<SchoolUser>) : PeopleResult
    data class InvitationsLoaded(val invitations: List<PendingInvitation>) : PeopleResult
    data class Failed(val message: String) : PeopleResult
    data object ActionDone : PeopleResult
    data object InviteOpened : PeopleResult
    data object InviteClosed : PeopleResult
    data class SwitchOffAsked(val person: SchoolUser) : PeopleResult
    data object SwitchOffClosed : PeopleResult
}

fun reducePeople(state: PeopleState, result: PeopleResult): PeopleState = when (result) {
    is PeopleResult.UsersLoaded -> state.copy(users = result.users)
    is PeopleResult.InvitationsLoaded -> state.copy(invitations = result.invitations)
    is PeopleResult.Failed -> state.copy(problem = result.message)
    PeopleResult.ActionDone -> state.copy(problem = null)
    PeopleResult.InviteOpened -> state.copy(inviting = true)
    PeopleResult.InviteClosed -> state.copy(inviting = false)
    is PeopleResult.SwitchOffAsked -> state.copy(switchingOff = result.person)
    PeopleResult.SwitchOffClosed -> state.copy(switchingOff = null)
}

class PeopleStore(
    private val loadPeople: LoadPeople,
    private val loadInvitations: LoadPeopleInvitations,
    private val invitePerson: InvitePerson,
    private val cancelInvitation: CancelPeopleInvitation,
    private val switchOffPerson: SwitchOffPerson,
    private val switchOnPerson: SwitchOnPerson,
    private val signOutPerson: SignOutPersonEverywhere,
    scope: CoroutineScope,
) : MviStore<PeopleState, PeopleIntent, PeopleResult, Nothing>(PeopleState(), scope) {

    override fun reduce(state: PeopleState, result: PeopleResult) = reducePeople(state, result)

    override fun onIntent(intent: PeopleIntent) {
        when (intent) {
            PeopleIntent.Start -> scope.launch { reloadUsers(); reloadInvitations() }
            PeopleIntent.Refresh -> scope.launch { reloadUsers() }
            PeopleIntent.OpenInvite -> dispatch(PeopleResult.InviteOpened)
            PeopleIntent.CloseInvite -> dispatch(PeopleResult.InviteClosed)
            is PeopleIntent.Invite -> { dispatch(PeopleResult.InviteClosed); act { invitePerson(intent.email, intent.role) } }
            is PeopleIntent.CancelInvitation -> act { cancelInvitation(intent.invitationId) }
            is PeopleIntent.AskSwitchOff -> dispatch(PeopleResult.SwitchOffAsked(intent.person))
            PeopleIntent.CloseSwitchOff -> dispatch(PeopleResult.SwitchOffClosed)
            is PeopleIntent.SwitchOff -> { dispatch(PeopleResult.SwitchOffClosed); act { switchOffPerson(intent.person.id, intent.reason) } }
            is PeopleIntent.SwitchOn -> act { switchOnPerson(intent.userId) }
            is PeopleIntent.SignOutEverywhere -> act { signOutPerson(intent.userId) }
        }
    }

    /** Runs an action; when it worked both lists are asked for again, when it didn't the server's words are shown. */
    private fun act(action: suspend () -> SchoolOutcome<Unit>) {
        scope.launch {
            when (val outcome = action()) {
                is SchoolOutcome.Success -> { dispatch(PeopleResult.ActionDone); reloadUsers(); reloadInvitations() }
                is SchoolOutcome.Failure -> dispatch(PeopleResult.Failed(outcome.message))
            }
        }
    }

    private suspend fun reloadUsers() {
        when (val outcome = loadPeople()) {
            is SchoolOutcome.Success -> dispatch(PeopleResult.UsersLoaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(PeopleResult.Failed(outcome.message))
        }
    }

    private suspend fun reloadInvitations() {
        when (val outcome = loadInvitations()) {
            is SchoolOutcome.Success -> dispatch(PeopleResult.InvitationsLoaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(PeopleResult.Failed(outcome.message))
        }
    }
}
