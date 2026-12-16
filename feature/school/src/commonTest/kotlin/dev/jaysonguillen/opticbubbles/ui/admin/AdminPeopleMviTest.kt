package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.Capability
import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The People screen: the reducer, the store against a fake school, and the data layer against a mock server. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminPeopleMviTest {
    private fun person(id: String, status: String = "active") = SchoolUser(id, "Person $id", "$id@s.test", "faculty", status)

    private class FakePeople : AdminPeopleRepository {
        var people = listOf(SchoolUser("A", "Ana", "a@s.test", "faculty", "active"))
        var invitations = listOf<PendingInvitation>()
        var failure: Exception? = null
        var usersAsked = 0
        val calls = mutableListOf<String>()
        override suspend fun users(): List<SchoolUser> { usersAsked++; failure?.let { throw it }; return people }
        override suspend fun invitations() = invitations
        override suspend fun invite(email: String, role: String, departmentId: String?) { failure?.let { throw it }; calls += "invite $email $role${departmentId?.let { " $it" }.orEmpty()}"; invitations = listOf(PendingInvitation("I1", email, role, "pending")) }
        override suspend fun departments() = listOf(AdminDepartment("D1", "College of Engineering"))
        override suspend fun cancelInvitation(invitationId: String) { calls += "cancel $invitationId"; invitations = emptyList() }
        override suspend fun switchOff(userId: String, reason: String?) { calls += "off $userId $reason"; people = people.map { it.copy(status = "disabled") } }
        override suspend fun switchOn(userId: String) { calls += "on $userId" }
        override suspend fun signOutEverywhere(userId: String) { calls += "signout $userId" }
    }

    private fun store(fake: FakePeople, scope: kotlinx.coroutines.CoroutineScope): AdminPeopleStore {
        val repository: AdminPeopleRepository = fake
        return AdminPeopleStore(
            LoadPeople(repository), LoadPeopleInvitations(repository), InvitePerson(repository), CancelPeopleInvitation(repository),
            SwitchOffPerson(repository), SwitchOnPerson(repository), SignOutPersonEverywhere(repository), scope, LoadPeopleDepartments(repository),
        )
    }

    @Test
    fun theReducerKeepsWhatWasLoadedAndOnlyAnActionClearsAProblem() {
        var state = reduceAdminPeople(AdminPeopleState(), AdminPeopleResult.Failed("No network."))
        state = reduceAdminPeople(state, AdminPeopleResult.UsersLoaded(listOf(person("A"))))
        assertEquals("No network.", state.problem, "a later list does not hide an earlier problem")
        assertEquals(listOf("A"), state.users?.map { it.id })
        state = reduceAdminPeople(state, AdminPeopleResult.ActionDone)
        assertNull(state.problem)
        state = reduceAdminPeople(state, AdminPeopleResult.InviteOpened)
        assertTrue(state.inviting)
        state = reduceAdminPeople(state, AdminPeopleResult.SwitchOffAsked(person("A")))
        assertEquals("A", state.switchingOff?.id)
        state = reduceAdminPeople(reduceAdminPeople(state, AdminPeopleResult.InviteClosed), AdminPeopleResult.SwitchOffClosed)
        assertFalse(state.inviting)
        assertNull(state.switchingOff)
    }

    @Test
    fun startLoadsThePeopleAndTheInvitationsAndRefreshAsksOnlyForThePeople() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakePeople().also { it.invitations = listOf(PendingInvitation("I0", "x@s.test", "faculty", "pending")) }
        val store = store(fake, backgroundScope)
        store.onIntent(AdminPeopleIntent.Start)
        assertEquals(listOf("A"), store.state.value.users?.map { it.id })
        assertEquals(listOf("I0"), store.state.value.invitations?.map { it.id })
        store.onIntent(AdminPeopleIntent.Refresh)
        assertEquals(2, fake.usersAsked)
    }

    @Test
    fun anActionIsSentTheDialogClosesAndTheListsAreAskedForAgain() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakePeople()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminPeopleIntent.Start)
        store.onIntent(AdminPeopleIntent.OpenInvite)
        store.onIntent(AdminPeopleIntent.Invite("new@s.test", "admin"))
        assertFalse(store.state.value.inviting)
        assertEquals(listOf("I1"), store.state.value.invitations?.map { it.id })
        store.onIntent(AdminPeopleIntent.CancelInvitation("I1"))
        assertEquals(emptyList(), store.state.value.invitations)

        store.onIntent(AdminPeopleIntent.AskSwitchOff(fake.people.single()))
        store.onIntent(AdminPeopleIntent.SwitchOff(fake.people.single(), "Left"))
        assertNull(store.state.value.switchingOff)
        assertEquals("disabled", store.state.value.users?.single()?.status)
        store.onIntent(AdminPeopleIntent.SwitchOn("A"))
        store.onIntent(AdminPeopleIntent.SignOutEverywhere("A"))
        assertEquals(listOf("invite new@s.test admin", "cancel I1", "off A Left", "on A", "signout A"), fake.calls)
    }

    @Test
    fun facultyAreInvitedIntoADepartmentAndNeverWithoutOneAndAnAdminNeedsNone() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakePeople()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminPeopleIntent.Start)
        assertEquals(listOf("College of Engineering"), store.state.value.departments.map { it.name }, "the departments to choose from are read with the people")

        store.onIntent(AdminPeopleIntent.Invite("teacher@s.test", "faculty"))
        assertTrue(store.state.value.problem != null, "a faculty member must have a department: the school is not even asked")
        assertEquals(emptyList(), fake.calls)

        store.onIntent(AdminPeopleIntent.Invite("teacher@s.test", "faculty", "D1"))
        store.onIntent(AdminPeopleIntent.Invite("dean@s.test", "admin"))
        assertEquals(listOf("invite teacher@s.test faculty D1", "invite dean@s.test admin"), fake.calls)
    }

    @Test
    fun aRefusedActionShowsTheProblemAndSendsNothingMore() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakePeople()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminPeopleIntent.Start)
        fake.failure = IllegalStateException("boom")
        val asked = fake.usersAsked
        store.onIntent(AdminPeopleIntent.Invite("new@s.test", "admin"))
        assertTrue(store.state.value.problem != null)
        assertEquals(asked, fake.usersAsked, "nothing is reloaded after a refusal")
    }

    @Test
    fun statusLinesSayOnlineOfflineAndSwitchedOff() {
        assertEquals("Online now", statusLine(person("A").copy(online = true)))
        assertEquals("Hasn't signed in yet", statusLine(person("A")))
        assertEquals("Switched off", statusLine(person("A", "disabled")))
        assertEquals("Offline · last seen Dec 9, 2026 5:23 PM", statusLine(person("A").copy(lastActiveAt = "2026-12-09T09:23:45Z"), offsetMillis = 8 * 3_600_000L))
    }

    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"superadmin"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
    private val seen = mutableListOf<HttpRequestData>()
    private val replies = mutableMapOf<String, String>()

    private suspend fun api(): SchoolApi {
        val session = SessionManager(
            MockEngine { request ->
                seen += request
                val key = "${request.method.value} ${request.url.encodedPath}"
                respond(if (key == "POST /v1/auth/login") login else replies[key] ?: "{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")
        seen.clear()
        return SchoolApi(session)
    }


    @Test
    fun peopleActionsGoToTheRightEndpoints() = runTest {
        replies["GET /v1/users"] = """{"users":[{"id":"A","name":"Ana","email":"a@s.test","role":"faculty","status":"active"}]}"""
        replies["GET /v1/invitations"] = """{"invitations":[{"id":"I1","email":"n@s.test","role":"faculty","status":"pending"}]}"""
        val repository = AdminPeopleServerRepository(api())
        assertEquals("Ana", repository.users().single().name)
        assertEquals("I1", repository.invitations().single().id)
        repository.invite(" n@s.test ", "faculty", "D1")
        repository.cancelInvitation("I1")
        repository.switchOff("A", "Left")
        repository.switchOn("A")
        repository.signOutEverywhere("A")
        val sent = seen.filter { it.method.value != "GET" }.map { "${it.method.value} ${it.url.encodedPath}" }
        assertEquals(
            listOf("POST /v1/invitations", "DELETE /v1/invitations/I1", "POST /v1/users/A/disable", "POST /v1/users/A/enable", "POST /v1/users/A/sign-out"), sent,
        )
        assertTrue((seen.first { it.url.encodedPath == "/v1/invitations" && it.method.value == "POST" }.body as TextContent).text.contains("n@s.test"))
        assertTrue((seen.first { it.url.encodedPath.endsWith("/disable") }.body as TextContent).text.contains("Left"))
    }
}
