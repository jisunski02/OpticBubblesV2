package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

// MVI for the account screens. What was typed (server, school, email, password, invitation code) stays in the form's own fields: it is throw-away input and the
// password must never sit in a place that could be saved. The intent carries it to the store once, when the person taps the button.

// ---- Sign-in form and invitation (SignInScreen, and the signed-out AccountScreen) ----------------------------------------------------------------------------

data class AccountSignInState(
    val session: AccountSessionView,
    val working: Boolean = false,
    val problem: String? = null,
    val invitationOpen: Boolean = false,
    val invitationWorking: Boolean = false,
    val invitationReport: String? = null,
    val invitationFailed: Boolean = false,
)

sealed interface AccountSignInIntent {
    /** Back on the screen: clears what an earlier visit left (an error, an open invitation box). Never signs in. */
    data object Start : AccountSignInIntent
    data class SignIn(val serverUrl: String, val school: String, val email: String, val password: String) : AccountSignInIntent
    data object OpenInvitation : AccountSignInIntent
    data class AcceptInvitation(val serverUrl: String, val code: String, val name: String, val password: String) : AccountSignInIntent
}

sealed interface AccountSignInResult {
    data object Cleared : AccountSignInResult
    data class SessionChanged(val session: AccountSessionView) : AccountSignInResult
    data object SignInStarted : AccountSignInResult
    data object SignInEnded : AccountSignInResult
    data class SignInFailed(val message: String) : AccountSignInResult
    data object InvitationOpened : AccountSignInResult
    data object InvitationStarted : AccountSignInResult
    data class InvitationJoined(val report: String) : AccountSignInResult
    data class InvitationFailed(val message: String) : AccountSignInResult
}

fun reduceAccountSignIn(state: AccountSignInState, result: AccountSignInResult): AccountSignInState = when (result) {
    AccountSignInResult.Cleared -> AccountSignInState(state.session)
    is AccountSignInResult.SessionChanged -> state.copy(session = result.session)
    AccountSignInResult.SignInStarted -> state.copy(working = true, problem = null)
    AccountSignInResult.SignInEnded -> state.copy(working = false)
    is AccountSignInResult.SignInFailed -> state.copy(working = false, problem = result.message)
    AccountSignInResult.InvitationOpened -> state.copy(invitationOpen = true)
    AccountSignInResult.InvitationStarted -> state.copy(invitationWorking = true, invitationReport = null)
    is AccountSignInResult.InvitationJoined -> state.copy(invitationWorking = false, invitationFailed = false, invitationReport = result.report, invitationOpen = false)
    is AccountSignInResult.InvitationFailed -> state.copy(invitationWorking = false, invitationFailed = true, invitationReport = result.message)
}

class AccountSignInStore(
    initialSession: AccountSessionView,
    sessionChanges: Flow<AccountSessionView>,
    private val signIn: SignInToSchool,
    private val acceptInvitation: AcceptSchoolInvitation,
    scope: CoroutineScope,
) : MviStore<AccountSignInState, AccountSignInIntent, AccountSignInResult, Nothing>(AccountSignInState(initialSession), scope) {
    init {
        scope.launch { sessionChanges.collect { session -> dispatch(AccountSignInResult.SessionChanged(session)) } }
    }

    override fun reduce(state: AccountSignInState, result: AccountSignInResult) = reduceAccountSignIn(state, result)

    override fun onIntent(intent: AccountSignInIntent) {
        when (intent) {
            AccountSignInIntent.Start -> dispatch(AccountSignInResult.Cleared)
            is AccountSignInIntent.SignIn -> {
                dispatch(AccountSignInResult.SignInStarted)
                scope.launch {
                    when (val outcome = signIn(intent.serverUrl, intent.school, intent.email, intent.password)) {
                        is SchoolOutcome.Success -> dispatch(AccountSignInResult.SignInEnded)
                        is SchoolOutcome.Failure -> dispatch(AccountSignInResult.SignInFailed(outcome.message))
                    }
                }
            }
            AccountSignInIntent.OpenInvitation -> dispatch(AccountSignInResult.InvitationOpened)
            is AccountSignInIntent.AcceptInvitation -> {
                dispatch(AccountSignInResult.InvitationStarted)
                scope.launch {
                    when (val outcome = acceptInvitation(intent.serverUrl, intent.code, intent.name, intent.password)) {
                        is SchoolOutcome.Success -> dispatch(AccountSignInResult.InvitationJoined("You're in. Sign in above with your email and this password."))
                        is SchoolOutcome.Failure -> dispatch(AccountSignInResult.InvitationFailed(outcome.message))
                    }
                }
            }
        }
    }
}

// ---- The signed-in view of AccountScreen ------------------------------------------------------------------------------------------------------------------------

data class AccountSignedInState(
    val session: AccountSessionView,
    val uploads: AccountUploadCounts? = null,
    val refreshing: Boolean = false,
    val problem: String? = null,
    val downloading: Boolean = false,
    val downloadReport: String? = null,
    val downloadFailed: Boolean = false,
    val sending: Boolean = false,
    val sendReport: String? = null,
)

sealed interface AccountSignedInIntent {
    data object Start : AccountSignedInIntent
    data object Refresh : AccountSignedInIntent
    data object DownloadClasses : AccountSignedInIntent
    data object SendNow : AccountSignedInIntent
    data object RetryRefused : AccountSignedInIntent
    data object SignOut : AccountSignedInIntent
}

sealed interface AccountSignedInResult {
    data object Cleared : AccountSignedInResult
    data class SessionChanged(val session: AccountSessionView) : AccountSignedInResult
    data class UploadsChanged(val uploads: AccountUploadCounts) : AccountSignedInResult
    data object RefreshStarted : AccountSignedInResult
    data class ProblemShown(val message: String?) : AccountSignedInResult
    data object DownloadStarted : AccountSignedInResult
    data class DownloadEnded(val report: String, val failed: Boolean) : AccountSignedInResult
    data object SendStarted : AccountSignedInResult
    data class SendEnded(val report: String) : AccountSignedInResult
}

fun reduceAccountSignedIn(state: AccountSignedInState, result: AccountSignedInResult): AccountSignedInState = when (result) {
    AccountSignedInResult.Cleared -> AccountSignedInState(state.session, state.uploads)
    is AccountSignedInResult.SessionChanged -> state.copy(session = result.session)
    is AccountSignedInResult.UploadsChanged -> state.copy(uploads = result.uploads)
    AccountSignedInResult.RefreshStarted -> state.copy(refreshing = true, problem = null)
    is AccountSignedInResult.ProblemShown -> state.copy(refreshing = false, problem = result.message)
    AccountSignedInResult.DownloadStarted -> state.copy(downloading = true, downloadReport = null)
    is AccountSignedInResult.DownloadEnded -> state.copy(downloading = false, downloadReport = result.report, downloadFailed = result.failed)
    AccountSignedInResult.SendStarted -> state.copy(sending = true)
    is AccountSignedInResult.SendEnded -> state.copy(sending = false, sendReport = result.report)
}

class AccountSignedInStore(
    initialSession: AccountSessionView,
    sessionChanges: Flow<AccountSessionView>,
    uploadCounts: Flow<AccountUploadCounts>,
    private val refreshAccount: RefreshAccount,
    private val signOut: SignOutOfAccount,
    private val downloadClasses: DownloadMyClasses,
    private val sendWaitingScans: SendWaitingScans,
    private val retryRefusedScans: RetryRefusedScans,
    scope: CoroutineScope,
) : MviStore<AccountSignedInState, AccountSignedInIntent, AccountSignedInResult, Nothing>(AccountSignedInState(initialSession), scope) {
    init {
        scope.launch { sessionChanges.collect { session -> dispatch(AccountSignedInResult.SessionChanged(session)) } }
        scope.launch { uploadCounts.collect { counts -> dispatch(AccountSignedInResult.UploadsChanged(counts)) } }
    }

    override fun reduce(state: AccountSignedInState, result: AccountSignedInResult) = reduceAccountSignedIn(state, result)

    override fun onIntent(intent: AccountSignedInIntent) {
        when (intent) {
            AccountSignedInIntent.Start -> dispatch(AccountSignedInResult.Cleared)
            AccountSignedInIntent.Refresh -> {
                dispatch(AccountSignedInResult.RefreshStarted)
                scope.launch { dispatch(AccountSignedInResult.ProblemShown((refreshAccount() as? SchoolOutcome.Failure)?.message)) }
            }
            AccountSignedInIntent.DownloadClasses -> {
                dispatch(AccountSignedInResult.DownloadStarted)
                scope.launch {
                    when (val outcome = downloadClasses()) {
                        is SchoolOutcome.Success -> dispatch(AccountSignedInResult.DownloadEnded(outcome.value, failed = false))
                        is SchoolOutcome.Failure -> dispatch(AccountSignedInResult.DownloadEnded(outcome.message, failed = true))
                    }
                }
            }
            AccountSignedInIntent.SendNow -> {
                dispatch(AccountSignedInResult.SendStarted)
                scope.launch {
                    val report = when (val outcome = sendWaitingScans()) {
                        is SchoolOutcome.Success -> if (outcome.value.stoppedEarly) "Couldn't reach the school. The rest will be sent when it can." else "Sent."
                        is SchoolOutcome.Failure -> outcome.message
                    }
                    dispatch(AccountSignedInResult.SendEnded(report))
                }
            }
            AccountSignedInIntent.RetryRefused -> retryRefusedScans()
            AccountSignedInIntent.SignOut -> scope.launch {
                (signOut() as? SchoolOutcome.Failure)?.let { failure -> dispatch(AccountSignedInResult.ProblemShown(failure.message)) }
            }
        }
    }
}

// ---- BlockedScreen ----------------------------------------------------------------------------------------------------------------------------------------

data class AccountBlockedState(val checking: Boolean = false, val problem: String? = null)

sealed interface AccountBlockedIntent {
    data object Start : AccountBlockedIntent
    data object TryAgain : AccountBlockedIntent
    data object SignOut : AccountBlockedIntent
}

sealed interface AccountBlockedResult {
    data object Cleared : AccountBlockedResult
    data object CheckStarted : AccountBlockedResult
    data class CheckEnded(val problem: String?) : AccountBlockedResult
}

fun reduceAccountBlocked(state: AccountBlockedState, result: AccountBlockedResult): AccountBlockedState = when (result) {
    AccountBlockedResult.Cleared -> AccountBlockedState()
    AccountBlockedResult.CheckStarted -> state.copy(checking = true, problem = null)
    is AccountBlockedResult.CheckEnded -> state.copy(checking = false, problem = result.problem)
}

class AccountBlockedStore(
    private val refreshAccount: RefreshAccount,
    private val signOut: SignOutOfAccount,
    scope: CoroutineScope,
) : MviStore<AccountBlockedState, AccountBlockedIntent, AccountBlockedResult, Nothing>(AccountBlockedState(), scope) {
    override fun reduce(state: AccountBlockedState, result: AccountBlockedResult) = reduceAccountBlocked(state, result)

    override fun onIntent(intent: AccountBlockedIntent) {
        when (intent) {
            AccountBlockedIntent.Start -> dispatch(AccountBlockedResult.Cleared)
            AccountBlockedIntent.TryAgain -> {
                dispatch(AccountBlockedResult.CheckStarted)
                scope.launch { dispatch(AccountBlockedResult.CheckEnded((refreshAccount() as? SchoolOutcome.Failure)?.message)) }
            }
            AccountBlockedIntent.SignOut -> scope.launch {
                (signOut() as? SchoolOutcome.Failure)?.let { failure -> dispatch(AccountBlockedResult.CheckEnded(failure.message)) }
            }
        }
    }
}
