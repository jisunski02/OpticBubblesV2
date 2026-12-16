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

/** The Permissions screen: which switches each role gets, the reducer, the store against a fake school, and the data layer. */
@OptIn(ExperimentalCoroutinesApi::class)
class SuperadminPermissionsMviTest {
    private class FakePermissions : SuperadminPermissionsRepository {
        var matrix = mapOf("faculty" to mapOf(Capabilities.MANAGE_KEYS to Capability(true)))
        var failure: Exception? = null
        val changes = mutableListOf<List<Any>>()
        override suspend fun matrix() = matrix
        override suspend fun change(role: String, capabilityId: String, allowed: Boolean, requiresApproval: Boolean) {
            failure?.let { throw it }
            changes += listOf(role, capabilityId, allowed, requiresApproval)
            matrix = mapOf(role to mapOf(capabilityId to Capability(allowed, requiresApproval)))
        }
    }

    @Test
    fun eachRoleOnlyGetsTheSwitchesThatAreItsOwn() {
        fun shown(role: String) = PERMISSION_CAPABILITY_IDS.filter { permissionSwitchShown(role, it) }
        assertTrue(Capabilities.MANAGE_KEYS in shown("faculty"))
        assertFalse(Capabilities.MANAGE_KEYS in shown("admin"))
        assertFalse(Capabilities.MANAGE_KEYS in shown("student"))
        assertTrue(FACULTY_TOOL_IDS.all { it in shown("faculty") && it in shown("admin") })
        assertTrue(FACULTY_TOOL_IDS.none { it in shown("student") })
        assertEquals(listOf(Capabilities.RECHECK_REQUESTS), shown("student").filter { it == Capabilities.RECHECK_REQUESTS })
        assertFalse(Capabilities.RECHECK_REQUESTS in shown("faculty") || Capabilities.RECHECK_REQUESTS in shown("admin"))
        assertTrue(Capabilities.CORRECT_SCORES in shown("student"))
    }

    @Test
    fun theReducerKeepsTheMatrixWhenASwitchFailsAndDropsItWhenLoadingFails() {
        val matrix = mapOf("faculty" to mapOf("x" to Capability(true)))
        var state = reduceSuperadminPermissions(SuperadminPermissionsState(), SuperadminPermissionsResult.Loaded(matrix))
        state = reduceSuperadminPermissions(state, SuperadminPermissionsResult.ChangeFailed("No."))
        assertEquals(matrix, state.matrix)
        assertEquals("No.", state.problem)
        state = reduceSuperadminPermissions(state, SuperadminPermissionsResult.Changed)
        assertNull(state.problem)
        state = reduceSuperadminPermissions(state, SuperadminPermissionsResult.LoadFailed("Offline."))
        assertNull(state.matrix)
        assertEquals("Offline.", state.problem)
    }

    @Test
    fun flippingASwitchSavesItAndReloadsTheMatrix() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakePermissions()
        val repository: SuperadminPermissionsRepository = fake
        val store = SuperadminPermissionsStore(LoadPermissions(repository), ChangePermission(repository), backgroundScope)
        store.onIntent(SuperadminPermissionsIntent.Start)
        assertEquals(true, store.state.value.matrix?.get("faculty")?.get(Capabilities.MANAGE_KEYS)?.allowed)
        store.onIntent(SuperadminPermissionsIntent.Flip("faculty", Capabilities.MANAGE_KEYS, false, false))
        assertEquals(listOf(listOf<Any>("faculty", Capabilities.MANAGE_KEYS, false, false)), fake.changes)
        assertEquals(false, store.state.value.matrix?.get("faculty")?.get(Capabilities.MANAGE_KEYS)?.allowed)

        fake.failure = IllegalStateException("boom")
        store.onIntent(SuperadminPermissionsIntent.Flip("faculty", Capabilities.MANAGE_KEYS, true, false))
        assertTrue(store.state.value.problem != null)
        assertEquals(false, store.state.value.matrix?.get("faculty")?.get(Capabilities.MANAGE_KEYS)?.allowed, "the matrix is as it was")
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
    fun theMatrixIsReadAndASwitchIsSentWithApprovalOnlyWhenAllowed() = runTest {
        replies["GET /v1/capabilities"] = """{"roles":{"faculty":{"manage_keys":{"allowed":true,"requires_approval":false}}}}"""
        val repository = SuperadminPermissionsServerRepository(api())
        assertEquals(true, repository.matrix()["faculty"]?.get("manage_keys")?.allowed)
        repository.change("faculty", "manage_keys", false, true)
        val put = seen.last { it.method.value == "PUT" }
        assertEquals("/v1/capabilities/faculty/manage_keys", put.url.encodedPath)
        assertTrue((put.body as TextContent).text.contains("\"allowed\":false"))
        assertTrue((put.body as TextContent).text.contains("\"requires_approval\":false"), "approval can't be asked for when it isn't allowed")
    }
}
