package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ScanSetupMviTest {
    private class FakeSetup : ScanSetupRepository {
        val students = MutableStateFlow(listOf(scanTestStudent(5), scanTestStudent(6)))
        val keys = MutableStateFlow(listOf(scanTestKey(1)))
        var studentReads = 0
        override fun students(classId: Long): Flow<List<Student>> { studentReads++; return students }
        override fun keys(subjectId: Long): Flow<List<AnswerKey>> = keys
    }

    @Test
    fun theStepNeedsAKeyThenAStudentForASingleSheet() {
        assertEquals(ScanSetupStep.PickKey, scanSetupStep(null, true, null))
        assertEquals(ScanSetupStep.Ready, scanSetupStep(1, true, null))
        assertEquals(ScanSetupStep.PickStudent, scanSetupStep(1, false, null))
        assertEquals(ScanSetupStep.Ready, scanSetupStep(1, false, 5))
    }

    @Test
    fun theReducerKeepsEachChoice() {
        var state = reduceScanSetup(ScanSetupState(), ScanSetupResult.KeyChosen(3))
        state = reduceScanSetup(state, ScanSetupResult.ScopeChosen(false))
        state = reduceScanSetup(state, ScanSetupResult.StudentChosen(9))
        assertEquals(3L, state.keyId)
        assertEquals(false, state.wholeClass)
        assertEquals(9L, state.studentId)
        assertEquals(ScanSetupStep.Ready, state.step)
    }

    @Test
    fun theStoreLoadsOnceAndStartsOnlyWhenReady() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeSetup()
        val store = ScanSetupStore(1, 1, ObserveScanSetupStudents(fake), ObserveScanSetupKeys(fake), backgroundScope)
        store.onIntent(ScanSetupIntent.Start)
        store.onIntent(ScanSetupIntent.Start)
        assertEquals(1, fake.studentReads)
        assertEquals(2, store.state.value.students.size)
        assertEquals(1, store.state.value.keys.size)

        store.onIntent(ScanSetupIntent.Begin)
        store.onIntent(ScanSetupIntent.PickKey(1))
        store.onIntent(ScanSetupIntent.Begin)
        assertEquals(ScanSetupEffect.Started(null, 1), store.effects.first())

        store.onIntent(ScanSetupIntent.PickOneStudent)
        store.onIntent(ScanSetupIntent.PickStudent(6))
        store.onIntent(ScanSetupIntent.Begin)
        assertEquals(ScanSetupEffect.Started(6, 1), store.effects.first())

        fake.students.value = listOf(scanTestStudent(5))
        assertTrue(store.state.value.students.size == 1)
    }
}
