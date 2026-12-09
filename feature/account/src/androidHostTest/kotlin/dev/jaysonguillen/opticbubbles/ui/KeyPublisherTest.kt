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
    private val methods = mutableListOf<String>()
    private var historyReply = """{"edits":[]}"""
    private var facultyReply = """{"owner":"Mia","named":[{"id":"P1","name":"Cara"}],"available":[{"id":"P2","name":"Dan"}]}"""
    private var failWith: HttpStatusCode? = null
    private var editReply = """{"id":"K1","status":"locked"}"""
    private var canEdit = true

    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"faculty"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""

    private suspend fun session(): SessionManager {
        val session = SessionManager(
            MockEngine { request ->
                val path = request.url.encodedPath
                if (path == "/v1/auth/login") return@MockEngine respond(login, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                calls += path to ((request.body as? TextContent)?.text ?: "")
                methods += request.method.value
                if (path.endsWith("/history")) return@MockEngine respond(historyReply, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                failWith?.let { return@MockEngine respond("""{"error":{"code":"forbidden","message":"You are not allowed to do that."}}""", it, headersOf(HttpHeaders.ContentType, "application/json")) }
                if (path.contains("/faculty")) return@MockEngine respond(facultyReply, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                val reply = if (request.method.value == "PATCH") editReply else if (request.method.value == "GET") """{"id":"K1","status":"approved","can_edit":$canEdit}""" else """{"id":"K1","status":"approved"}"""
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
    fun aCompleteKeyIsSentOnceAndBecomesTheSchoolsWithNothingToSubmitOrApprove() = runTest {
        val key = completeKey(schoolSubject())
        val message = KeyPublisher(session(), repository).publish(key)

        assertEquals(listOf("/v1/subjects/SUB1/keys"), calls.map { it.first }, "nobody approves a key, so there is no second step")
        assertTrue(calls[0].second.contains("\"answers\":\"ABCDABCDABCDABCDABCD\""))
        assertFalse(calls[0].second.contains("passing_mark"), "no mark is sent when none was chosen")
        assertEquals("Sent to your school. It is ready to scan with.", message)
        assertTrue(repository.isSchoolKey(key))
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

    private suspend fun schoolKey(): Long {
        val key = completeKey(schoolSubject())
        KeyPublisher(session(), repository).publish(key)
        calls.clear()
        methods.clear()
        return key
    }

    @Test
    fun changingASchoolKeyIsSentAsAPatchWithEverythingAndNoReason() = runTest {
        val key = schoolKey()
        val problem = KeyPublisher(session(), repository).edit(key, "Quiz 1", "BBCDABCDABCDABCDABCD", "", 1, null)

        assertEquals(null, problem, "null means the school made the change")
        assertEquals(listOf("PATCH"), methods)
        assertEquals("/v1/keys/K1", calls.single().first)
        val body = calls.single().second
        assertTrue(body.contains("\"answers\":\"BBCDABCDABCDABCDABCD\""), body)
        assertFalse(body.contains("reason"), "no reason is asked for or sent: $body")
        assertTrue(body.contains("\"passing_mark\":null"), "no passing mark of its own is sent as an explicit null, not left out: $body")
        assertTrue(body.contains("\"also_accept\":[]"), "no extra letters is sent as an empty list: $body")
    }

    @Test
    fun extraLettersTravelPerItem() = runTest {
        val key = schoolKey()
        KeyPublisher(session(), repository).edit(key, "Quiz 1", "ABCDABCDABCDABCDABCD", "B" + ",".repeat(19), 2, 60)
        val body = calls.single().second
        assertTrue(body.contains("\"also_accept\":[\"B\",\"\","), body)
        assertTrue(body.contains("\"passing_mark\":60") && body.contains("\"max_correct\":2"), body)
    }

    @Test
    fun whenTheSchoolRefusesTheChangeItsWordsAreReturned() = runTest {
        val key = schoolKey()
        failWith = HttpStatusCode.Forbidden
        val problem = KeyPublisher(session(), repository).edit(key, "Quiz 1", "BBCDABCDABCDABCDABCD", "", 1, null)
        assertTrue(!problem.isNullOrBlank(), "the person is told: $problem")
    }

    @Test
    fun theSchoolSaysWhetherThisPersonMayChangeTheKeyAndNullMeansItCouldNotBeAsked() = runTest {
        val key = schoolKey()
        assertEquals(true, KeyPublisher(session(), repository).canChange(key))
        canEdit = false
        assertEquals(false, KeyPublisher(session(), repository).canChange(key))
        failWith = HttpStatusCode.InternalServerError
        assertEquals(null, KeyPublisher(session(), repository).canChange(key), "unknown: what is known stands")
        assertEquals(null, KeyPublisher(session(), repository).canChange(completeKey(repository.addSubject("Own"))), "not a school key")
    }

    @Test
    fun adminsReadWhoMayChangeTheKeyAndNameOrRemoveFaculty() = runTest {
        val key = schoolKey()
        val publisher = KeyPublisher(session(), repository)
        val people = publisher.faculty(key)!!
        assertEquals(listOf("Mia", "Cara", "Dan"), listOf(people.owner) + people.named.map { it.name } + people.available.map { it.name })
        assertEquals("/v1/keys/K1/faculty", calls.last().first)

        assertTrue(publisher.setFaculty(key, "P2", named = true) != null)
        assertEquals(listOf("PUT", "/v1/keys/K1/faculty/P2"), listOf(methods.last(), calls.last().first))
        assertTrue(publisher.setFaculty(key, "P1", named = false) != null)
        assertTrue(methods.contains("DELETE") && calls.any { it.first == "/v1/keys/K1/faculty/P1" })

        failWith = HttpStatusCode.Forbidden
        assertEquals(null, publisher.setFaculty(key, "P2", named = true), "refused: nothing is claimed")
        assertEquals(null, publisher.faculty(completeKey(repository.addSubject("Own"))), "not a school key")
    }

    @Test
    fun aKeyThatIsNotTheSchoolsCannotBeEditedThroughTheSchool() = runTest {
        val own = repository.addSubject("Own")
        val key = completeKey(own)
        assertEquals("This key isn't on your school's server.", KeyPublisher(session(), repository).edit(key, "x", "ABCDABCDABCDABCDABCD", "", 1, null))
        assertEquals(emptyList(), calls)
    }

    @Test
    fun theHistoryIsReadAsLinesWithTheItemsAndTheRecalculatedSheets() = runTest {
        val key = schoolKey()
        historyReply = """{"edits":[{"at":"2026-12-09T09:23:00Z","by":"admin@school.test","items":[{"item":1,"from":"A","to":"B"},{"item":3,"from":"C","to":"D"}],"sheets_recalculated":2},{"at":"2026-12-08T01:00:00Z","by":"mia@school.test","reason":null,"items":[],"sheets_recalculated":0}]}"""
        val lines = KeyPublisher(session(), repository).history(key)!!

        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("admin@school.test") && lines[0].contains("item 1 A to B, item 3 C to D") && lines[0].contains("2 sheet score(s) recalculated"), lines[0])
        assertTrue(lines[0].contains(" AM") || lines[0].contains(" PM"), "the time is on a 12-hour clock: ${lines[0]}")
        assertTrue(lines[1].contains("mia@school.test") && lines[1].contains("details changed") && !lines[1].contains("reason"), lines[1])
        assertEquals(null, KeyPublisher(session(), repository).history(completeKey(repository.addSubject("Own"))), "a key that isn't the school's has none")
    }
}
