package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Teaching screen: reducer, store against a fake repository, and the teacher calls against a mock server. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminTeachingMviTest {
    private val rose = SubjectRef("S1", "Math")
    private val year = YearEntry("Y1", "2026-2027", isCurrent = true)
    private fun schoolClass(teachers: List<TeacherRef> = emptyList()) = ClassEntry("C1", "7-Rose", rose, YearRef("Y1"), teachers)
    private val ana = SchoolUser("T1", "Ana", "a@s.test", "faculty", "active")

    private class FakeTeaching(var classes: List<ClassEntry>) : AdminTeachingRepository {
        val calls = mutableListOf<String>()
        var refuse: String? = null
        override suspend fun snapshot() = TeachingSnapshot(YearEntry("Y1", "2026-2027", isCurrent = true), listOf(SubjectRef("S1", "Math")), classes, listOf(SchoolUser("T1", "Ana", "a@s.test", "faculty", "active")))
        private fun record(call: String) { calls += call; refuse?.let { throw IllegalStateException(it) } }
        override suspend fun createSubject(name: String) = record("subject $name")
        override suspend fun createClass(subjectId: String, name: String, yearId: String) = record("class $subjectId $name $yearId")
        override suspend fun addStudent(classId: String, name: String, studentNo: String) = record("student $classId $name $studentNo")
        override suspend fun assignTeacher(classId: String, teacherId: String) = record("assign $classId $teacherId")
        override suspend fun removeTeacher(classId: String, teacherId: String) = record("remove $classId $teacherId")
    }

    private fun storeOf(fake: AdminTeachingRepository, scope: kotlinx.coroutines.CoroutineScope) =
        AdminTeachingStore(LoadTeaching(fake), CreateTeachingSubject(fake), CreateTeachingClass(fake), AddTeachingStudent(fake), ChangeClassTeacher(fake), scope)

    @Test
    fun theTeachersLineNamesWhoTeaches() {
        assertEquals("No teacher yet", teachersLine(schoolClass()))
        assertEquals("Taught by Ana, Ben", teachersLine(schoolClass(listOf(TeacherRef("T1", "Ana"), TeacherRef("T2", "Ben")))))
    }

    @Test
    fun theReducerTicksAndUnticksTeachersInTheOpenBox() {
        var state = reduceAdminTeaching(AdminTeachingState(), AdminTeachingResult.Asked(AdminTeachingDialog.Teachers(schoolClass(), setOf("T1"))))
        state = reduceAdminTeaching(state, AdminTeachingResult.TeacherTicked("T2", true))
        state = reduceAdminTeaching(state, AdminTeachingResult.TeacherTicked("T1", false))
        assertEquals(setOf("T2"), (state.dialog as AdminTeachingDialog.Teachers).teacherIds)
        state = reduceAdminTeaching(state, AdminTeachingResult.Failed("No."))
        assertEquals("No.", state.problem)
        state = reduceAdminTeaching(state, AdminTeachingResult.Loaded(TeachingSnapshot(year, emptyList(), emptyList(), emptyList())))
        assertNull(state.problem)
        assertTrue(!state.loading)
    }

    @Test
    fun theStoreCreatesThingsAndReloadsAndAddsStudentsWithoutReloading() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeTeaching(listOf(schoolClass()))
        val store = storeOf(fake, backgroundScope)
        store.onIntent(AdminTeachingIntent.Start)
        assertEquals(1, store.state.value.snapshot?.classesOf(rose)?.size)

        store.onIntent(AdminTeachingIntent.AskNewSubject)
        store.onIntent(AdminTeachingIntent.CreateSubject("Science"))
        store.onIntent(AdminTeachingIntent.AskNewClass(rose))
        store.onIntent(AdminTeachingIntent.CreateClass(rose, "7-Lily"))
        store.onIntent(AdminTeachingIntent.AddStudent(schoolClass(), "Zed", ""))

        assertEquals(listOf("subject Science", "class S1 7-Lily Y1", "student C1 Zed "), fake.calls)
        assertNull(store.state.value.dialog)
        assertNull(store.state.value.problem)
    }

    @Test
    fun ticking_a_teacher_calls_the_server_and_a_refusal_puts_the_box_back() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeTeaching(listOf(schoolClass()))
        val store = storeOf(fake, backgroundScope)
        store.onIntent(AdminTeachingIntent.Start)
        store.onIntent(AdminTeachingIntent.AskTeachers(schoolClass()))
        store.onIntent(AdminTeachingIntent.ToggleTeacher("T1", true))
        assertEquals(setOf("T1"), (store.state.value.dialog as AdminTeachingDialog.Teachers).teacherIds)
        fake.refuse = "Not allowed"
        store.onIntent(AdminTeachingIntent.ToggleTeacher("T1", false))
        assertEquals(listOf("assign C1 T1", "remove C1 T1"), fake.calls)
        assertEquals(setOf("T1"), (store.state.value.dialog as AdminTeachingDialog.Teachers).teacherIds, "the refused change was undone")
        assertTrue(store.state.value.problem != null)
        store.onIntent(AdminTeachingIntent.FinishTeachers)
        assertNull(store.state.value.dialog)
    }

    private val seen = mutableListOf<HttpRequestData>()
    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"admin"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""

    @Test
    fun teachersAreAssignedWithPutAndRemovedWithDelete() = runTest {
        val session = SessionManager(
            MockEngine { request ->
                seen += request
                respond(if (request.url.encodedPath == "/v1/auth/login") login else "{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")
        seen.clear()
        val repository = AdminTeachingServerRepository(SchoolApi(session))
        repository.assignTeacher("C1", "T1")
        repository.removeTeacher("C1", "T1")
        assertEquals(listOf("PUT /v1/classes/C1/faculty/T1", "DELETE /v1/classes/C1/faculty/T1"), seen.map { "${it.method.value} ${it.url.encodedPath}" })
    }
}
