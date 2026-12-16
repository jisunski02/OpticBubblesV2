package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.network.SessionState
import dev.jaysonguillen.opticbubbles.network.signInProblem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Domain of the account screens (sign-in, the signed-in view, the blocked screen): what the person sees of the session, what they can do, and the use cases.

/** What the screens show of the session, in plain terms (no network types). */
sealed interface AccountSessionView {
    /** [notice] is the line shown when the person was signed out without asking to be. */
    data class SignedOut(val notice: String?) : AccountSessionView

    data class SignedIn(
        val schoolName: String,
        /** The signed-in person's own name and role, which the account screen leads with (not the school's). */
        val personName: String,
        val roleTitle: String,
        val personLine: String,
        val email: String,
        val serverUrl: String,
        val offline: Boolean,
        /** Set when the school's account status is not active, for example "This account is disabled." */
        val statusProblem: String?,
        /** One line per capability, for example "Add students: On". Empty when nothing is switched on. */
        val capabilityLines: List<String>,
        /** A faculty member's department (college) and the admin who heads it; null for anyone without one. */
        val departmentName: String? = null,
        val departmentHead: String? = null,
        /** The departments an admin heads. */
        val headOf: List<String> = emptyList(),
    ) : AccountSessionView
}

/** The scans waiting to go to the school. */
data class AccountUploadCounts(val waiting: Int, val failed: Int, val firstError: String?)

/** How a pass of sending scans ended. */
data class AccountSendReport(val stoppedEarly: Boolean)

/** What both the blocked screen and the signed-in view do to the session. */
interface AccountSessionActions {
    suspend fun refresh()
    suspend fun signOut()
}

/** Signing in and accepting an invitation, for the sign-in screen and the signed-out account screen. */
interface AccountSignInRepository {
    fun currentSession(): AccountSessionView
    fun sessionChanges(): Flow<AccountSessionView>
    suspend fun signIn(serverUrl: String, school: String, email: String, password: String)
    suspend fun acceptInvitation(serverUrl: String, code: String, name: String, password: String)
}

/** The signed-in view: the session, downloading the school's classes, sending waiting scans. */
interface AccountSignedInRepository : AccountSessionActions {
    fun currentSession(): AccountSessionView
    fun sessionChanges(): Flow<AccountSessionView>

    /** Brings the classes, students and keys down and says what was done, as a sentence. */
    suspend fun downloadClasses(): String
    suspend fun sendWaitingScans(): AccountSendReport
    fun uploadCounts(): Flow<AccountUploadCounts>
    fun retryRefusedScans()
}

internal fun accountSessionViewOf(state: SessionState): AccountSessionView = when (state) {
    is SessionState.SignedOut -> AccountSessionView.SignedOut(signedOutNotice(state.reason))
    is SessionState.SignedIn -> AccountSessionView.SignedIn(
        schoolName = state.account.school.name,
        personName = state.account.user.name,
        roleTitle = roleLabel(state.account.user.role),
        personLine = "${state.account.user.name} · ${roleLabel(state.account.user.role)}",
        email = state.account.user.email,
        serverUrl = state.serverUrl,
        offline = state.offline,
        statusProblem = if (state.account.policy.status != "active") "This account is ${state.account.policy.status}." else null,
        departmentName = state.account.user.department?.name,
        departmentHead = state.account.user.department?.head?.name,
        headOf = state.account.user.heads.map { department -> department.name },
        capabilityLines = state.account.policy.capabilities.entries.sortedBy { capability -> capability.key }.map { (id, capability) ->
            val note = when {
                !capability.allowed -> "Off"
                capability.requiresApproval -> "On, needs approval"
                else -> "On"
            }
            "${capabilityLabel(id)}: $note"
        },
    )
}

class SessionAccountSessionActions(private val session: SessionManager) : AccountSessionActions {
    override suspend fun refresh() = session.refreshAccount()
    override suspend fun signOut() = session.signOut()
}

class SessionAccountSignInRepository(private val session: SessionManager) : AccountSignInRepository {
    override fun currentSession() = accountSessionViewOf(session.state.value)
    override fun sessionChanges() = session.state.map { state -> accountSessionViewOf(state) }
    override suspend fun signIn(serverUrl: String, school: String, email: String, password: String) = session.signIn(serverUrl, school, email, password)
    override suspend fun acceptInvitation(serverUrl: String, code: String, name: String, password: String) = session.acceptInvitation(serverUrl, code, name, password)
}

class SessionAccountSignedInRepository(
    private val session: SessionManager,
    private val repository: Repository,
) : AccountSignedInRepository, AccountSessionActions by SessionAccountSessionActions(session) {
    override fun currentSession() = accountSessionViewOf(session.state.value)
    override fun sessionChanges() = session.state.map { state -> accountSessionViewOf(state) }
    override suspend fun downloadClasses(): String = SchoolDownload(session, repository).run().describe()
    override suspend fun sendWaitingScans() = AccountSendReport(ScanUploader(session, repository).run().stoppedEarly)
    override fun uploadCounts() = repository.uploadCounts().map { counts -> AccountUploadCounts(counts.waiting, counts.failed, counts.firstError) }
    override fun retryRefusedScans() { repository.retryFailedUploads() }
}

/** Runs a call and turns a failure into the line the old screens showed (`signInProblem`), so nothing throws for an expected outcome. Cancellation still propagates. */
internal suspend inline fun <Value> accountOutcomeOf(call: () -> Value): SchoolOutcome<Value> = try {
    SchoolOutcome.Success(call())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    SchoolOutcome.Failure(signInProblem(failure))
}

class SignInToSchool(private val repository: AccountSignInRepository) {
    suspend operator fun invoke(serverUrl: String, school: String, email: String, password: String) = accountOutcomeOf { repository.signIn(serverUrl, school, email, password) }
}

class AcceptSchoolInvitation(private val repository: AccountSignInRepository) {
    suspend operator fun invoke(serverUrl: String, code: String, name: String, password: String) = accountOutcomeOf { repository.acceptInvitation(serverUrl, code, name, password) }
}

class RefreshAccount(private val actions: AccountSessionActions) {
    suspend operator fun invoke() = accountOutcomeOf { actions.refresh() }
}

class SignOutOfAccount(private val actions: AccountSessionActions) {
    suspend operator fun invoke() = accountOutcomeOf { actions.signOut() }
}

class DownloadMyClasses(private val repository: AccountSignedInRepository) {
    suspend operator fun invoke() = accountOutcomeOf { repository.downloadClasses() }
}

class SendWaitingScans(private val repository: AccountSignedInRepository) {
    suspend operator fun invoke() = accountOutcomeOf { repository.sendWaitingScans() }
}

class RetryRefusedScans(private val repository: AccountSignedInRepository) {
    operator fun invoke() = repository.retryRefusedScans()
}

/** One or two letters for the avatar: the first letters of the first and last words of the name; "?" for a blank name. */
fun accountInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when (words.size) {
        0 -> "?"
        1 -> words[0].take(1).uppercase()
        else -> (words.first().take(1) + words.last().take(1)).uppercase()
    }
}

/** A capability line such as "Add students: On, needs approval" split into its label and how it stands. */
data class AccountCapabilityView(val label: String, val note: String, val on: Boolean)

fun accountCapabilityViews(lines: List<String>): List<AccountCapabilityView> = lines.map { line ->
    val note = line.substringAfterLast(": ", "")
    AccountCapabilityView(line.substringBeforeLast(": "), note, on = note.startsWith("On"))
}
