package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The Faculty features screen's layers: the rules, the reducer and the store against a fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminFacultyFeaturesMviTest {
    private fun data(board: Boolean = true, scanning: Boolean = true, vararg teachers: AdminScanningTeacher) = AdminFacultyFeaturesData(
        listOf(AdminFacultyFeature(Capabilities.BOARD_EXAMS, "Board exams", board), AdminFacultyFeature(Capabilities.SCAN_SHEETS, "Scanning sheets", scanning)), teachers.toList(),
    )

    @Test
    fun scanningIsOnForAllUnlessTheSchoolWideSwitchSaysOffAndAnUnknownAnswerCountsAsOn() {
        assertTrue(data().scanningForAll)
        assertFalse(data(scanning = false).scanningForAll)
        assertTrue(AdminFacultyFeaturesData().scanningForAll, "nothing said, nothing switched off")
        assertEquals("Board exams", data().feature(Capabilities.BOARD_EXAMS)?.label)
    }

    @Test
    fun aTeachersLineSaysWhyTheirSwitchCannotBeOnAndOtherwiseTheirEmail() {
        val on = AdminScanningTeacher("T1", "Mr. Reyes", "reyes@school.test", allowed = true)
        val off = on.copy(allowed = false)

        assertEquals("reyes@school.test", adminScanningTeacherLine(on, scanningForAll = true))
        assertEquals("Switched off for this teacher", adminScanningTeacherLine(off, scanningForAll = true))
        assertEquals("Off for all faculty", adminScanningTeacherLine(on, scanningForAll = false), "the school-wide switch comes first")
    }

    @Test
    fun theReducerLoadsWaitsAndShowsAProblem() {
        var state = reduceAdminFacultyFeatures(AdminFacultyFeaturesState(), AdminFacultyFeaturesResult.Working("T1"))
        assertEquals("T1", state.working)
        state = reduceAdminFacultyFeatures(state, AdminFacultyFeaturesResult.Loaded(data()))
        assertTrue(state.working == null && !state.loading)
        state = reduceAdminFacultyFeatures(state, AdminFacultyFeaturesResult.Failed("Not allowed."))
        assertEquals("Not allowed.", state.problem)
        assertNotNull(state.data, "what was on screen stays")
    }

    private class FakeFeatures(var board: Boolean = true, var scanning: Boolean = true, var refuse: String? = null) : AdminFacultyFeaturesRepository {
        val calls = mutableListOf<String>()
        val teachers = mutableMapOf("T1" to true, "T2" to true)
        override suspend fun load() = AdminFacultyFeaturesData(
            listOf(AdminFacultyFeature(Capabilities.BOARD_EXAMS, "Board exams", board), AdminFacultyFeature(Capabilities.SCAN_SHEETS, "Scanning sheets", scanning)),
            teachers.map { (id, allowed) -> AdminScanningTeacher(id, "Teacher $id", "$id@school.test", allowed) },
        )
        override suspend fun setFeature(code: String, allowed: Boolean) {
            refuse?.let { throw IllegalStateException(it) }
            calls += "$code=$allowed"
            if (code == Capabilities.BOARD_EXAMS) board = allowed else scanning = allowed
        }
        override suspend fun setTeacherScanning(teacherId: String, allowed: Boolean) { calls += "$teacherId=$allowed"; teachers[teacherId] = allowed }
    }

    private fun store(fake: AdminFacultyFeaturesRepository, scope: kotlinx.coroutines.CoroutineScope) =
        AdminFacultyFeaturesStore(LoadFacultyFeatures(fake), ChangeFacultyFeature(fake), ChangeTeacherScanning(fake), scope)

    @Test
    fun startingLoadsAndEachSwitchIsSentThenTheScreenReadsWhatTheSchoolNowSays() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeFeatures()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminFacultyFeaturesIntent.Start)
        assertEquals(2, store.state.value.data?.scanningTeachers?.size)

        store.onIntent(AdminFacultyFeaturesIntent.ToggleFeature(Capabilities.BOARD_EXAMS, false))
        store.onIntent(AdminFacultyFeaturesIntent.ToggleTeacher("T2", false))

        assertEquals(listOf("board_exams=false", "T2=false"), fake.calls)
        assertFalse(store.state.value.data!!.feature(Capabilities.BOARD_EXAMS)!!.allowed)
        assertEquals(false, store.state.value.data!!.scanningTeachers.first { it.id == "T2" }.allowed)
        assertTrue(store.state.value.working == null)
    }

    @Test
    fun aRefusedChangeShowsTheReasonAndTheScreenComesBackAsItWas() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeFeatures(refuse = "Only an admin can do that.")
        val store = store(fake, backgroundScope)
        store.onIntent(AdminFacultyFeaturesIntent.Start)

        store.onIntent(AdminFacultyFeaturesIntent.ToggleFeature(Capabilities.SCAN_SHEETS, false))

        assertNotNull(store.state.value.problem)
        assertTrue(store.state.value.data!!.scanningForAll, "nothing changed")
        assertTrue(store.state.value.working == null)
    }
}
