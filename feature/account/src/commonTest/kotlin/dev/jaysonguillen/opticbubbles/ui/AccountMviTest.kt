package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.ApiException
import dev.jaysonguillen.opticbubbles.network.Account
import dev.jaysonguillen.opticbubbles.network.DepartmentInfo
import dev.jaysonguillen.opticbubbles.network.DepartmentRef
import dev.jaysonguillen.opticbubbles.network.PersonRef
import dev.jaysonguillen.opticbubbles.network.Capability
import dev.jaysonguillen.opticbubbles.network.Policy
import dev.jaysonguillen.opticbubbles.network.SchoolInfo
import dev.jaysonguillen.opticbubbles.network.SessionState
import dev.jaysonguillen.opticbubbles.network.SignedOutReason
import dev.jaysonguillen.opticbubbles.network.UserInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The account screens (sign-in, signed-in view, blocked screen): the reducers and the stores against fake repositories. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountMviTest {
    private val signedOut = AccountSessionView.SignedOut(null)
    private val signedIn = AccountSessionView.SignedIn("Mapua High", "Ana Cruz", "Faculty", "Ana Cruz · Faculty", "ana@example.test", "https://school.example", false, null, listOf("Add students: On"))

    private class FakeAccountRepository(initial: AccountSessionView) : AccountSignInRepository, AccountSignedInRepository {
        val session = MutableStateFlow(initial)
        val counts = MutableStateFlow(AccountUploadCounts(0, 0, null))
        val calls = mutableListOf<String>()
        var failure: Exception? = null
        var stoppedEarly = false
        override fun currentSession() = session.value
        override fun sessionChanges() = session
        override suspend fun signIn(serverUrl: String, school: String, email: String, password: String) {
            calls += "sign in $serverUrl $school $email"
            failure?.let { throw it }
            session.value = AccountSessionView.SignedIn("School", "Person", "Faculty", "Person", email, serverUrl, false, null, emptyList())
        }
        override suspend fun acceptInvitation(serverUrl: String, code: String, name: String, password: String) {
            calls += "accept $code $name"
            failure?.let { throw it }
        }
        override suspend fun refresh() { calls += "refresh"; failure?.let { throw it } }
        override suspend fun signOut() { calls += "sign out"; session.value = AccountSessionView.SignedOut(null) }
        override suspend fun downloadClasses(): String { calls += "download"; failure?.let { throw it }; return "Downloaded 2 classes." }
        override suspend fun sendWaitingScans(): AccountSendReport { calls += "send"; failure?.let { throw it }; return AccountSendReport(stoppedEarly) }
        override fun uploadCounts() = counts
        override fun retryRefusedScans() { calls += "retry" }
    }

    private fun signInStore(fake: FakeAccountRepository, scope: CoroutineScope) =
        AccountSignInStore(fake.currentSession(), fake.sessionChanges(), SignInToSchool(fake), AcceptSchoolInvitation(fake), scope)

    private fun signedInStore(fake: FakeAccountRepository, scope: CoroutineScope) = AccountSignedInStore(
        fake.currentSession(), fake.sessionChanges(), fake.uploadCounts(),
        RefreshAccount(fake), SignOutOfAccount(fake), DownloadMyClasses(fake), SendWaitingScans(fake), RetryRefusedScans(fake), scope,
    )

    @Test
    fun theSessionIsMappedToWhatTheScreensShow() {
        val policy = Policy(1, "disabled", mapOf("b" to Capability(true, requiresApproval = true), "a" to Capability(false)), "2030-01-01")
        val view = accountSessionViewOf(SessionState.SignedIn(Account(UserInfo("u", "Ana Cruz", "ana@example.test", "faculty"), SchoolInfo("s", "Mapua High"), policy), "https://x", offline = true))
        view as AccountSessionView.SignedIn
        assertEquals("Ana Cruz · Faculty", view.personLine)
        assertEquals("Ana Cruz", view.personName)
        assertEquals("Faculty", view.roleTitle)
        assertEquals("This account is disabled.", view.statusProblem)
        assertTrue(view.offline)
        assertEquals(2, view.capabilityLines.size)
        assertTrue(view.capabilityLines[0].endsWith(": Off"))
        assertTrue(view.capabilityLines[1].endsWith(": On, needs approval"))
        assertEquals("Your session ended. Sign in again.", (accountSessionViewOf(SessionState.SignedOut(SignedOutReason.SessionEnded)) as AccountSessionView.SignedOut).notice)
    }

    @Test
    fun theSignInReducerTracksWorkingAndTheProblem() {
        var state = reduceAccountSignIn(AccountSignInState(signedOut), AccountSignInResult.SignInStarted)
        assertTrue(state.working)
        state = reduceAccountSignIn(state, AccountSignInResult.SignInFailed("Nope"))
        assertFalse(state.working)
        assertEquals("Nope", state.problem)
        state = reduceAccountSignIn(state, AccountSignInResult.InvitationOpened)
        state = reduceAccountSignIn(state, AccountSignInResult.InvitationJoined("You're in."))
        assertFalse(state.invitationOpen)
        assertEquals("You're in.", state.invitationReport)
        val cleared = reduceAccountSignIn(state, AccountSignInResult.Cleared)
        assertNull(cleared.problem)
        assertNull(cleared.invitationReport)
        assertEquals(signedOut, cleared.session)
    }

    @Test
    fun aWrongPasswordShowsTheSameWordingAsBefore() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAccountRepository(signedOut).apply { failure = ApiException(401, "invalid_credentials", "x") }
        val store = signInStore(fake, backgroundScope)
        store.onIntent(AccountSignInIntent.SignIn("https://school.example", "mapua", "ana@example.test", "secret"))
        assertEquals("That school, email or password isn't right.", store.state.value.problem)
        assertFalse(store.state.value.working)
    }

    @Test
    fun signingInFollowsTheSessionAndStartNeverSignsIn() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAccountRepository(signedOut)
        val store = signInStore(fake, backgroundScope)
        store.onIntent(AccountSignInIntent.Start)
        assertEquals(emptyList(), fake.calls)
        store.onIntent(AccountSignInIntent.SignIn("https://school.example", "mapua", "ana@example.test", "secret"))
        assertTrue(store.state.value.session is AccountSessionView.SignedIn)
        assertFalse(store.state.value.working)
        assertNull(store.state.value.problem)
    }

    @Test
    fun anInvitationIsAcceptedOrRefusedWithAReason() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAccountRepository(signedOut)
        val store = signInStore(fake, backgroundScope)
        store.onIntent(AccountSignInIntent.OpenInvitation)
        assertTrue(store.state.value.invitationOpen)
        fake.failure = ApiException(400, "bad_code", "That code isn't right.")
        store.onIntent(AccountSignInIntent.AcceptInvitation("https://school.example", "123", "Ana", "longpassword"))
        assertTrue(store.state.value.invitationFailed)
        assertEquals("That code isn't right.", store.state.value.invitationReport)
        assertTrue(store.state.value.invitationOpen)

        fake.failure = null
        store.onIntent(AccountSignInIntent.AcceptInvitation("https://school.example", "123", "Ana", "longpassword"))
        assertFalse(store.state.value.invitationFailed)
        assertEquals("You're in. Sign in above with your email and this password.", store.state.value.invitationReport)
        assertFalse(store.state.value.invitationOpen)
    }

    @Test
    fun theSignedInStoreDownloadsSendsAndRetries() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAccountRepository(signedIn)
        val store = signedInStore(fake, backgroundScope)
        assertEquals(AccountUploadCounts(0, 0, null), store.state.value.uploads)

        store.onIntent(AccountSignedInIntent.DownloadClasses)
        assertEquals("Downloaded 2 classes.", store.state.value.downloadReport)
        assertFalse(store.state.value.downloadFailed)
        fake.failure = ApiException(500, "internal", "x")
        store.onIntent(AccountSignedInIntent.DownloadClasses)
        assertTrue(store.state.value.downloadFailed)
        assertEquals("The server had a problem. Try again in a moment.", store.state.value.downloadReport)

        fake.failure = null
        fake.counts.value = AccountUploadCounts(2, 1, "Key is gone")
        assertEquals(2, store.state.value.uploads?.waiting)
        store.onIntent(AccountSignedInIntent.SendNow)
        assertEquals("Sent.", store.state.value.sendReport)
        fake.stoppedEarly = true
        store.onIntent(AccountSignedInIntent.SendNow)
        assertEquals("Couldn't reach the school. The rest will be sent when it can.", store.state.value.sendReport)
        assertFalse(store.state.value.sending)
        store.onIntent(AccountSignedInIntent.RetryRefused)
        assertEquals("retry", fake.calls.last())
    }

    @Test
    fun refreshingShowsAProblemAndSigningOutGoesBackToSignedOut() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAccountRepository(signedIn).apply { failure = ApiException(500, "internal", "x") }
        val store = signedInStore(fake, backgroundScope)
        store.onIntent(AccountSignedInIntent.Refresh)
        assertEquals("The server had a problem. Try again in a moment.", store.state.value.problem)
        assertFalse(store.state.value.refreshing)
        fake.failure = null
        store.onIntent(AccountSignedInIntent.Refresh)
        assertNull(store.state.value.problem)
        store.onIntent(AccountSignedInIntent.SignOut)
        assertEquals(signedOut, store.state.value.session)
    }

    @Test
    fun theBlockedStoreRetriesAndSignsOut() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAccountRepository(signedIn).apply { failure = ApiException(500, "internal", "x") }
        val store = AccountBlockedStore(RefreshAccount(fake), SignOutOfAccount(fake), backgroundScope)
        store.onIntent(AccountBlockedIntent.TryAgain)
        assertEquals("The server had a problem. Try again in a moment.", store.state.value.problem)
        assertFalse(store.state.value.checking)
        fake.failure = null
        store.onIntent(AccountBlockedIntent.TryAgain)
        assertNull(store.state.value.problem)
        store.onIntent(AccountBlockedIntent.SignOut)
        assertEquals(listOf("refresh", "refresh", "sign out"), fake.calls)
    }

    @Test
    fun theBlockedReducerChecksAndClears() {
        var state = reduceAccountBlocked(AccountBlockedState(), AccountBlockedResult.CheckStarted)
        assertTrue(state.checking)
        state = reduceAccountBlocked(state, AccountBlockedResult.CheckEnded("Offline"))
        assertEquals(AccountBlockedState(false, "Offline"), state)
        assertEquals(AccountBlockedState(), reduceAccountBlocked(state, AccountBlockedResult.Cleared))
    }

    @Test
    fun theSignedInReducerClearsMessagesButKeepsWhatIsWaiting() {
        val counts = AccountUploadCounts(1, 0, null)
        var state = reduceAccountSignedIn(AccountSignedInState(signedIn), AccountSignedInResult.UploadsChanged(counts))
        state = reduceAccountSignedIn(state, AccountSignedInResult.SendEnded("Sent."))
        val cleared = reduceAccountSignedIn(state, AccountSignedInResult.Cleared)
        assertNull(cleared.sendReport)
        assertEquals(counts, cleared.uploads)
    }

    @Test
    fun theAccountLeadsWithThePersonAndTheirRoleNotTheSchool() {
        assertEquals("AC", accountInitials("Ana Cruz"))
        assertEquals("DT", accountInitials("  Demo   Teacher "))
        assertEquals("M", accountInitials("Madonna"))
        assertEquals("?", accountInitials("  "))
        val views = accountCapabilityViews(listOf("Add students: On", "Release results: On, needs approval", "Make answer keys: Off"))
        assertEquals(listOf(true, true, false), views.map { it.on })
        assertEquals("Release results", views[1].label)
        assertEquals("On, needs approval", views[1].note)
    }

    @Test
    fun aFacultyMembersDepartmentAndItsHeadAndAnAdminsHeadshipsAreCarriedToTheScreen() {
        val policy = Policy(1, "active", emptyMap(), "2030-01-01")
        val faculty = UserInfo("u", "Ana Cruz", "ana@example.test", "faculty", department = DepartmentInfo("d", "College of Engineering", PersonRef("h", "Dean Reyes")))
        val facultyView = accountSessionViewOf(SessionState.SignedIn(Account(faculty, SchoolInfo("s", "Mapua High"), policy), "https://x")) as AccountSessionView.SignedIn
        assertEquals(Triple("College of Engineering", "Dean Reyes", emptyList<String>()), Triple(facultyView.departmentName, facultyView.departmentHead, facultyView.headOf))

        val admin = UserInfo("a", "Dean Reyes", "dean@example.test", "admin", heads = listOf(DepartmentRef("d", "College of Engineering"), DepartmentRef("e", "College of Business Administration")))
        val adminView = accountSessionViewOf(SessionState.SignedIn(Account(admin, SchoolInfo("s", "Mapua High"), policy), "https://x")) as AccountSessionView.SignedIn
        assertEquals(listOf("College of Engineering", "College of Business Administration"), adminView.headOf)
        assertEquals(null, adminView.departmentName)

        val none = accountSessionViewOf(SessionState.SignedIn(Account(UserInfo("o", "Old", "o@example.test", "faculty"), SchoolInfo("s", "Mapua High"), policy), "https://x")) as AccountSessionView.SignedIn
        assertEquals(null, none.departmentName, "an older server tells nothing: the account screen simply shows no department")
    }
}
