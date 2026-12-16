package dev.jaysonguillen.opticbubbles.ui

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanSource
import dev.jaysonguillen.opticbubbles.data.openDatabase
import dev.jaysonguillen.opticbubbles.db.OpticBubblesDb
import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScanUploaderTest {
    private var nextId = 0
    private val repository = Repository(
        openDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { OpticBubblesDb.Schema.create(it) }),
        now = { 1_767_000_000_000L }, newId = { "00000000-0000-4000-8000-${(++nextId).toString().padStart(12, '0')}" },
    )

    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"faculty"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
    private val sent = mutableListOf<Pair<String, JsonObject>>()
    private var respondWith: (String) -> Pair<HttpStatusCode, String> = { path -> if (path.endsWith("/assign")) HttpStatusCode.OK to "{}" else HttpStatusCode.Created to """{"id":"SCAN${sent.size}"}""" }
    private var offline = false

    private val subjects = """{"subjects":[{"id":"SUB1","name":"Math"}]}"""
    private val years = """{"school_years":[{"id":"Y1","label":"2026","is_current":true}]}"""
    private val classes = """{"classes":[{"id":"C1","name":"7-Rose","subject":{"id":"SUB1"}}]}"""
    private val roster = """{"students":[{"id":"ST1","name":"Ana Cruz"},{"id":"ST2","name":"Ben Reyes"}]}"""
    private val keyList = """{"keys":[{"id":"K1","status":"approved"}]}"""
    private val key = """{"id":"K1","name":"Quiz 1","questions":20,"choices":4,"answers":"ABCDABCDABCDABCDABCD"}"""

    private suspend fun signedIn(): SessionManager {
        val session = SessionManager(
            MockEngine { request ->
                val path = request.url.encodedPath + (request.url.encodedQuery.takeIf { it.isNotEmpty() }?.let { "?$it" } ?: "")
                if (offline) throw RuntimeException("no route")
                val text = when (path) {
                    "/v1/auth/login" -> login
                    "/v1/subjects" -> subjects
                    "/v1/school-years" -> years
                    "/v1/classes?school_year=Y1" -> classes
                    "/v1/classes/C1/students" -> roster
                    "/v1/classes/C1/scans?limit=100&offset=0" -> """{"scans":[]}"""
                    "/v1/subjects/SUB1/keys" -> keyList
                    "/v1/keys/K1" -> key
                    else -> null
                }
                if (text != null) return@MockEngine respond(text, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                val body = (request.body as TextContent).text
                sent += path to Json.parseToJsonElement(body).jsonObject
                val (status, reply) = respondWith(path)
                respond(reply, status, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("android", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")
        return session
    }

    private data class Setup(val session: SessionManager, val classId: Long, val key: AnswerKey, val ana: Long)

    private suspend fun downloaded(): Setup {
        val session = signedIn()
        SchoolDownload(session, repository).run()
        val subject = repository.subjects().first().single()
        val classId = repository.classes(subject.id).first().single().id
        val ana = repository.students(classId).first().first { it.name == "Ana Cruz" }.id
        return Setup(session, classId, repository.keys(subject.id).first().single(), ana)
    }

    private fun save(setup: Setup, studentId: Long?, answers: String = "ABCDABCDABCDABCDABCA", image: ByteArray? = byteArrayOf(1, 2, 3), nameImage: ByteArray? = null, source: ScanSource = ScanSource.Camera) =
        repository.saveResult(setup.classId, studentId, setup.key, answers, image, nameImage, scanNo = 3, source = source)

    @Test
    fun aScanFromTheSchoolsKeyAndClassIsQueuedButOnesMadeHereAreNot() = runTest {
        val setup = downloaded()
        save(setup, setup.ana)
        val ownSubject = repository.addSubject("Own")
        val ownClass = repository.addClass(ownSubject, "Mine")
        repository.addKey(ownSubject, "Own key", setup.key.spec)
        val ownKey = repository.keys(ownSubject).first().single()
        repository.saveResult(ownClass, null, ownKey, "ABCDABCDABCDABCDABCD")

        assertEquals(1, repository.uploadCounts().first().waiting)
    }

    @Test
    fun theUploadCarriesTheServersIdsTheAnswersAndThePicturesButNoScore() = runTest {
        val setup = downloaded()
        save(setup, setup.ana, nameImage = byteArrayOf(9))

        val report = ScanUploader(setup.session, repository).run()

        assertEquals(UploadReport(uploaded = 1, named = 0, refused = 0, stoppedEarly = false), report)
        val (path, body) = sent.single()
        assertEquals("/v1/scans", path)
        assertEquals("K1", body["key_id"]!!.jsonPrimitive.content)
        assertEquals("C1", body["class_id"]!!.jsonPrimitive.content)
        assertEquals("ST1", body["student_id"]!!.jsonPrimitive.content)
        assertEquals("ABCDABCDABCDABCDABCA", body["answers"]!!.jsonPrimitive.content)
        assertEquals("android", body["platform"]!!.jsonPrimitive.content)
        assertEquals(3, body["scan_no"]!!.jsonPrimitive.content.toInt())
        assertEquals("2025-12-29T09:20:00Z", body["scanned_at"]!!.jsonPrimitive.content)
        assertEquals("AQID", body["images"]!!.jsonObject["marked"]!!.jsonPrimitive.content)
        assertEquals("CQ==", body["images"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertFalse(body.containsKey("score"), "the server scores it itself")
        assertEquals(0, repository.uploadCounts().first().waiting)
    }

    @Test
    fun theUploadSaysHowTheSheetWasTaken() = runTest {
        val setup = downloaded()
        save(setup, setup.ana)                                      // nothing said: a camera scan
        save(setup, null, source = ScanSource.Upload)
        ScanUploader(setup.session, repository).run()
        assertEquals(listOf("camera", "upload"), sent.map { it.second["source"]!!.jsonPrimitive.content })
    }

    @Test
    fun aLostConnectionKeepsTheScanQueuedAndTheRetryUsesTheSameId() = runTest {
        val setup = downloaded()
        save(setup, setup.ana)
        offline = true
        val first = ScanUploader(setup.session, repository).run()
        assertTrue(first.stoppedEarly)
        assertEquals(1, repository.uploadCounts().first().waiting)

        offline = false
        respondWith = { HttpStatusCode.Created to """{"id":"SCAN9"}""" }
        ScanUploader(setup.session, repository).run()
        ScanUploader(setup.session, repository).run()

        assertEquals(1, sent.size, "once it is sent it is never sent again")
        assertEquals("00000000-0000-4000-8000-000000000001", sent.single().second["client_uuid"]!!.jsonPrimitive.content)
    }

    @Test
    fun aRetryOfASheetTheServerAlreadyHasIsAcceptedAsDone() = runTest {
        val setup = downloaded()
        save(setup, setup.ana)
        respondWith = { HttpStatusCode.OK to """{"id":"SCAN1"}""" }   // 200: already stored from an earlier try
        val report = ScanUploader(setup.session, repository).run()
        assertEquals(1, report.uploaded)
        assertEquals(0, repository.uploadCounts().first().waiting)
    }

    @Test
    fun aSheetNamedAfterItWasSentIsSentAgainOnlyAsAnAssignment() = runTest {
        val setup = downloaded()
        save(setup, studentId = null)
        ScanUploader(setup.session, repository).run()
        assertNull(sent.single().second["student_id"])

        val resultId = repository.results(setup.classId).first().single().id
        repository.assignResult(resultId, setup.ana)
        assertEquals(1, repository.uploadCounts().first().waiting)
        val report = ScanUploader(setup.session, repository).run()

        assertEquals(1, report.named)
        assertEquals(2, sent.size)
        assertEquals("/v1/scans/SCAN1/assign", sent[1].first)
        assertEquals("ST1", sent[1].second["student_id"]!!.jsonPrimitive.content)
        assertEquals(0, repository.uploadCounts().first().waiting)
        ScanUploader(setup.session, repository).run()
        assertEquals(2, sent.size, "nothing more to send")
    }

    @Test
    fun aSheetTheServerRefusesIsKeptWithItsReasonAndNotTriedAgainUntilAsked() = runTest {
        val setup = downloaded()
        save(setup, setup.ana)
        save(setup, repository.students(setup.classId).first().first { it.name == "Ben Reyes" }.id)
        var calls = 0
        respondWith = {
            calls++
            if (calls == 1) HttpStatusCode.UnprocessableEntity to """{"error":{"code":"invalid_input","message":"That key belongs to a different subject than the class."}}"""
            else HttpStatusCode.Created to """{"id":"SCAN2"}"""
        }
        val report = ScanUploader(setup.session, repository).run()

        assertEquals(UploadReport(uploaded = 1, named = 0, refused = 1, stoppedEarly = false), report, "the second sheet still went")
        val counts = repository.uploadCounts().first()
        assertEquals(0, counts.waiting)
        assertEquals(1, counts.failed)
        assertEquals("That key belongs to a different subject than the class.", counts.firstError)
        ScanUploader(setup.session, repository).run()
        assertEquals(2, sent.size, "the refused one is left alone")

        repository.retryFailedUploads()
        assertEquals(1, repository.uploadCounts().first().waiting)
    }

    @Test
    fun aSheetForAStudentWhoAlreadyHasAScoreIsRefusedWithTheSchoolsWordsAndNotTriedAgain() = runTest {
        val setup = downloaded()
        save(setup, setup.ana)
        val reason = "Ana Cruz already has a score for this exam (Online, Dec 9). A student can only take an exam once."
        respondWith = { HttpStatusCode.Conflict to """{"error":{"code":"already_taken","message":"$reason"}}""" }
        val report = ScanUploader(setup.session, repository).run()

        assertEquals(UploadReport(uploaded = 0, named = 0, refused = 1, stoppedEarly = false), report)
        val counts = repository.uploadCounts().first()
        assertEquals(0, counts.waiting)
        assertEquals(1, counts.failed)
        assertEquals(reason, counts.firstError)
        ScanUploader(setup.session, repository).run()
        assertEquals(1, sent.size, "the refused one is not sent again")
    }

    @Test
    fun anOnlineAssessmentInProgressRefusesTheUploadWithTheSchoolsWords() = runTest {
        val setup = downloaded()
        save(setup, setup.ana)
        val reason = "Ana Cruz is taking this exam online and has not finished."
        respondWith = { HttpStatusCode.Conflict to """{"error":{"code":"taking_online","message":"$reason"}}""" }
        val report = ScanUploader(setup.session, repository).run()
        assertEquals(1, report.refused)
        assertEquals(reason, repository.uploadCounts().first().firstError)
    }

    @Test
    fun namingASentSheetAfterwardsIsRefusedTheSameWayWhenTheStudentAlreadyHasAScore() = runTest {
        val setup = downloaded()
        save(setup, studentId = null)
        ScanUploader(setup.session, repository).run()
        repository.assignResult(repository.results(setup.classId).first().single().id, setup.ana)
        val reason = "Ana Cruz already has a score for this exam (Camera, Dec 9). A student can only take an exam once."
        respondWith = { HttpStatusCode.Conflict to """{"error":{"code":"already_taken","message":"$reason"}}""" }
        val report = ScanUploader(setup.session, repository).run()
        assertEquals(1, report.refused)
        assertEquals(reason, repository.uploadCounts().first().firstError)
        ScanUploader(setup.session, repository).run()
        assertEquals(2, sent.size, "the refused naming is not sent again")
    }

    @Test
    fun aServerOutageOrAnEndedSignInStopsThePassAndLeavesEverythingQueued() = runTest {
        val setup = downloaded()
        save(setup, setup.ana)
        save(setup, null)
        respondWith = { HttpStatusCode.ServiceUnavailable to """{"error":{"code":"unavailable","message":"Try later."}}""" }
        val report = ScanUploader(setup.session, repository).run()

        assertTrue(report.stoppedEarly)
        assertEquals(1, sent.size, "it stopped at the first trouble")
        assertEquals(2, repository.uploadCounts().first().waiting)
        assertEquals(0, repository.uploadCounts().first().failed)
    }

    @Test
    fun deletingAScanOnTheDeviceRemovesItFromTheQueue() = runTest {
        val setup = downloaded()
        save(setup, setup.ana)
        repository.deleteResult(repository.results(setup.classId).first().single().id)
        assertEquals(0, repository.uploadCounts().first().waiting)
        assertEquals(0, ScanUploader(setup.session, repository).run().uploaded)
    }

    @Test
    fun eachScanGetsItsOwnId() = runTest {
        val setup = downloaded()
        save(setup, setup.ana)
        save(setup, setup.ana)
        ScanUploader(setup.session, repository).run()
        assertEquals(2, sent.map { it.second["client_uuid"]!!.jsonPrimitive.content }.toSet().size)
        assertNotEquals(sent[0].second["client_uuid"], sent[1].second["client_uuid"])
    }

    @Test
    fun theStatusLineReadsPlainly() {
        assertEquals("1 scan is waiting to be sent.", uploadStatus(1, 0))
        assertEquals("3 scans are waiting to be sent. 2 scans were refused by the school and are kept on this device.", uploadStatus(3, 2))
        assertEquals("Everything has been sent.", uploadStatus(0, 0))
    }
}
