package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class CheckExamsMviTest {
    private class FakeCheckExams(classes: List<CheckExamsClass>) : CheckExamsRepository {
        val classes = MutableStateFlow(classes)
        val results = MutableStateFlow<List<ScanResult>>(emptyList())
        override fun classes(): Flow<List<CheckExamsClass>> = classes
        override fun students(classId: Long): Flow<List<Student>> = MutableStateFlow(listOf(scanTestStudent(5), scanTestStudent(6)))
        override fun keys(subjectId: Long): Flow<List<AnswerKey>> = MutableStateFlow(listOf(scanTestKey(1)))
        override fun results(classId: Long): Flow<List<ScanResult>> = results
    }

    private val science = CheckExamsClass(subjectId = 1, subjectName = "Science", classId = 10, className = "7-Tulip")
    private val math = CheckExamsClass(subjectId = 2, subjectName = "Math", classId = 20, className = "7-Rose")

    private fun store(fake: FakeCheckExams, scope: kotlinx.coroutines.CoroutineScope) =
        CheckExamsStore(ObserveCheckExamsClasses(fake), ObserveCheckExamsStudents(fake), ObserveCheckExamsKeys(fake), ObserveCheckExamsResults(fake), scope)

    @Test
    fun theStepsGoClassThenExamThenWho() {
        assertEquals(CheckExamsStep.PickClass, checkExamsStep(null, null, true, null))
        assertEquals(CheckExamsStep.PickKey, checkExamsStep(10, null, true, null))
        assertEquals(CheckExamsStep.Ready, checkExamsStep(10, 1, true, null))
        assertEquals(CheckExamsStep.PickStudent, checkExamsStep(10, 1, false, null))
        assertEquals(CheckExamsStep.AlreadyTaken, checkExamsStep(10, 1, false, 6, studentTaken = true))
        assertEquals(CheckExamsStep.Ready, checkExamsStep(10, 1, true, null, studentTaken = true), "a whole class is never blocked")
    }

    @Test
    fun choosingAnotherClassDropsTheExamAndStudentOfTheFirst() {
        val chosen = CheckExamsState(classId = 10, keyId = 1, wholeClass = false, studentId = 5)
        val moved = reduceCheckExams(chosen, CheckExamsResult.ClassChosen(20))
        assertEquals(20L, moved.classId)
        assertNull(moved.keyId)
        assertNull(moved.studentId)
        assertEquals(true, moved.wholeClass)
        assertEquals(chosen, reduceCheckExams(chosen, CheckExamsResult.ClassChosen(10)), "the same class changes nothing")
    }

    @Test
    fun aSingleClassIsChosenByItselfAndSeveralAreNot() = runTest(UnconfinedTestDispatcher()) {
        val one = store(FakeCheckExams(listOf(science)), backgroundScope)
        one.onIntent(CheckExamsIntent.Start)
        assertEquals(10L, one.state.value.classId)
        val several = store(FakeCheckExams(listOf(science, math)), backgroundScope)
        several.onIntent(CheckExamsIntent.Start)
        assertNull(several.state.value.classId)
        assertEquals(CheckExamsStep.PickClass, several.state.value.step)
    }

    @Test
    fun openedFromAClassItStartsWithThatClassChosenEvenBeforeTheClassesAreKnown() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeCheckExams(emptyList())
        val store = store(fake, backgroundScope)
        store.onIntent(CheckExamsIntent.Start)
        store.onIntent(CheckExamsIntent.StartWith(20))
        assertNull(store.state.value.classId, "the classes are not known yet")
        fake.classes.value = listOf(science, math)
        assertEquals(20L, store.state.value.classId)
        assertEquals(CheckExamsStep.PickKey, store.state.value.step)
        store.onIntent(CheckExamsIntent.StartWith(10))
        assertEquals(10L, store.state.value.classId, "known classes are switched at once")
    }

    @Test
    fun beginSendsTheSubjectClassStudentAndExamOnlyWhenReady() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeCheckExams(listOf(science, math))
        val store = store(fake, backgroundScope)
        store.onIntent(CheckExamsIntent.Start)
        store.onIntent(CheckExamsIntent.Begin)
        store.onIntent(CheckExamsIntent.PickClass(20))
        assertEquals(listOf(scanTestKey(1).id), store.state.value.keys.map { it.id })
        store.onIntent(CheckExamsIntent.Begin)
        store.onIntent(CheckExamsIntent.PickKey(1))
        store.onIntent(CheckExamsIntent.Begin)
        assertEquals(CheckExamsEffect.Started(subjectId = 2, classId = 20, studentId = null, keyId = 1), store.effects.first(), "the early Begins sent nothing")
    }

    @Test
    fun aStudentWithAScoreForTheExamIsRefusedAndTheProgressCountsThem() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeCheckExams(listOf(science))
        fake.results.value = listOf(scanTestResult(1, 6, keyId = 1))
        val store = store(fake, backgroundScope)
        store.onIntent(CheckExamsIntent.Start)
        store.onIntent(CheckExamsIntent.PickKey(1))
        store.onIntent(CheckExamsIntent.PickOneStudent)
        store.onIntent(CheckExamsIntent.PickStudent(6))
        assertEquals(CheckExamsStep.AlreadyTaken, store.state.value.step)
        val progress = checkExamsProgress(store.state.value.results, store.state.value.students, 1)
        assertEquals(CheckExamsProgress(checked = 1, students = 2), progress)
        assertEquals("1 of 2 checked", progress.line)
    }
}
