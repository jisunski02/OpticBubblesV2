package dev.jaysonguillen.opticbubbles.ui

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.openDatabase
import dev.jaysonguillen.opticbubbles.db.OpticBubblesDb
import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KeyPublisherTest {
    private val repository = Repository(openDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { OpticBubblesDb.Schema.create(it) }), now = { 1000L })
    private val calls = mutableListOf<Pair<String, String>>()
    private var submitStatus = "pending"
    private var failWith: HttpStatusCode? = null

    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"faculty"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""

    private suspend fun session(): SessionManager {
        val session = SessionManager(
            MockEngine { request ->
                val path = request.url.encodedPath
                if (path == "/v1/auth/login") return@MockEngine respond(login, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                calls += path to ((request.body as? TextContent)?.text ?: "")
                failWith?.let { return@MockEngine respond("""{"error":{"code":"forbidden","message":"You are not allowed to do that."}}""", it, headersOf(HttpHeaders.ContentType, "application/json")) }
                val reply = if (path.endsWith("/submit")) """{"id":"K1","status":"$submitStatus"}""" else """{"id":"K1","status":"draft"}"""
                respond(reply, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")
        return session
    }

    private fun schoolSubject(): Long {
        val subject = repository.saveDownloadedSubject("SUB1", "Mathematics", null).id
        return subject
    }

    private fun completeKey(subject: Long, name: String = "Quiz 1", passingMark: Int? = null) =
        repository.addKey(subject, name, SheetSpec(20, 4), "ABCDABCDABCDABCDABCD", passingMark = passingMark)

    @Test
    fun aCompleteKeyIsSentThenSubmittedAndBecomesTheSchools() = runTest {
        val key = completeKey(schoolSubject())
        val message = KeyPublisher(session(), repository).publish(key)

        assertEquals(listOf("/v1/subjects/SUB1/keys", "/v1/keys/K1/submit"), calls.map { it.first })
        assertTrue(calls[0].second.contains("\"answers\":\"ABCDABCDABCDABCDABCD\""))
        assertFalse(calls[0].second.contains("passing_mark"), "no mark is sent when none was chosen")
        assertEquals("Sent to your school. It can be used for scanning once an admin approves it.", message)
        assertTrue(repository.isSchoolKey(key))
    }

    @Test
    fun aKeyThatNeedsNoApprovalIsSaidToBeApproved() = runTest {
        submitStatus = "approved"
        assertEquals("Sent to your school and approved.", KeyPublisher(session(), repository).publish(completeKey(schoolSubject())))
    }

    @Test
    fun aChosenPassingMarkAndExtraAcceptedLettersTravelWithTheKey() = runTest {
        val subject = schoolSubject()
        val key = repository.addKey(subject, "Quiz 2", SheetSpec(20, 4), "ABCDABCDABCDABCDABCD", alsoAccept = "B" + ",".repeat(19), maxCorrect = 2, passingMark = 60)
        KeyPublisher(session(), repository).publish(key)
        assertTrue(calls[0].second.contains("\"passing_mark\":60"))
        assertTrue(calls[0].second.contains("\"max_correct\":2"))
        assertTrue(calls[0].second.contains("\"also_accept\":[\"B\","))
    }

    @Test
    fun anIncompleteKeyIsNotSentAndIsTriedAgainWhenSavedAgain() = runTest {
        val subject = schoolSubject()
        val key = repository.addKey(subject, "Half", SheetSpec(20, 4))
        val message = KeyPublisher(session(), repository).publish(key)

        assertEquals(emptyList(), calls)
        assertTrue(message.contains("Set every answer"))
        assertFalse(repository.isSchoolKey(key), "so it can still be edited")
    }

    @Test
    fun aKeyInASubjectMadeOnTheDeviceStaysThere() = runTest {
        val own = repository.addSubject("Own")
        val message = KeyPublisher(session(), repository).publish(completeKey(own))
        assertEquals(emptyList(), calls)
        assertTrue(message.contains("stays on this device"))
    }

    @Test
    fun aKeyThatAlreadyBelongsToTheSchoolIsNotSentAgain() = runTest {
        val key = completeKey(schoolSubject())
        val publisher = KeyPublisher(session(), repository)
        publisher.publish(key)
        calls.clear()
        assertEquals("This key already belongs to your school.", publisher.publish(key))
        assertEquals(emptyList(), calls)
    }

    @Test
    fun whenTheSchoolRefusesTheKeyStaysHereAndSavingAgainRetries() = runTest {
        val key = completeKey(schoolSubject())
        failWith = HttpStatusCode.Forbidden
        val message = KeyPublisher(session(), repository).publish(key)

        assertTrue(message.startsWith("Saved on this device, but your school didn't get it:"), message)
        assertTrue(message.endsWith("Save it again to retry."))
        assertFalse(repository.isSchoolKey(key))
    }

    @Test
    fun theSchoolsIdOfASubjectIsKnownOnlyForOnesThatCameFromIt() {
        val school = schoolSubject()
        val own = repository.addSubject("Own")
        assertEquals("SUB1", repository.remoteIdOfSubject(school))
        assertEquals(null, repository.remoteIdOfSubject(own))
    }
}
