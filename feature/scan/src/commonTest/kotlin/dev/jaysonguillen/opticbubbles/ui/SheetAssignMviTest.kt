package dev.jaysonguillen.opticbubbles.ui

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
class SheetAssignMviTest {
    private class FakeAssign : SheetAssignRepository {
        val studentList = MutableStateFlow(listOf(scanTestStudent(1), scanTestStudent(2), scanTestStudent(3)))
        val resultList = MutableStateFlow(listOf(scanTestResult(10, null, scannedAt = 5), scanTestResult(11, 1, scannedAt = 6)))
        val calls = mutableListOf<String>()
        var nameImageReads = 0
        override fun students(classId: Long): Flow<List<Student>> = studentList
        override fun results(classId: Long): Flow<List<ScanResult>> = resultList
        override suspend fun keyName(keyId: Long): String? = "Quiz $keyId"
        override fun nameImage(resultId: Long): ByteArray? { nameImageReads++; return byteArrayOf(1) }
        override fun assign(resultId: Long, studentId: Long) { calls += "assign $resultId $studentId" }
        override fun delete(resultId: Long) { calls += "delete $resultId" }
        override fun addStudent(classId: Long, name: String): Long { calls += "add $name"; return 99 }
    }

    private fun store(fake: FakeAssign, scope: kotlinx.coroutines.CoroutineScope, keyFilter: Long? = null) = SheetAssignStore(
        1, keyFilter, ObserveSheetAssignStudents(fake), ObserveSheetAssignResults(fake), LoadSheetAssignKeyName(fake), LoadSheetNameImage(fake),
        AssignSheetToStudent(fake), AssignSheetToNewStudent(fake), DeleteScannedSheet(fake), scope,
    )

    @Test
    fun unassignedSheetsAreOldestFirstAndCanBeLimitedToOneExam() {
        val results = listOf(scanTestResult(3, null, keyId = 2, scannedAt = 9), scanTestResult(2, null, scannedAt = 4), scanTestResult(1, 5))
        assertEquals(listOf(2L, 3L), unassignedSheets(results, null).map { it.id })
        assertEquals(listOf(3L), unassignedSheets(results, 2).map { it.id })
    }

    @Test
    fun latestScoreAndMissingStudentsFollowTheExam() {
        val results = listOf(scanTestResult(1, 1, scannedAt = 1), scanTestResult(2, 1, scannedAt = 8), scanTestResult(3, 2, keyId = 2))
        assertEquals(2L, latestScores(results, 1)[1]?.id)
        val students = listOf(scanTestStudent(1), scanTestStudent(2))
        assertEquals(listOf(2L), studentsWithoutScore(students, results, 1).map { it.id })
    }

    @Test
    fun theOwnerIsSuggestedOnlyWhenOneSheetAndOneStudentAreLeft() {
        val sheet = scanTestResult(1, null)
        assertEquals(2L, suggestedOwner(sheet, listOf(sheet), listOf(scanTestStudent(2)))?.id)
        assertNull(suggestedOwner(sheet, listOf(sheet), listOf(scanTestStudent(2), scanTestStudent(3))))
        assertNull(suggestedOwner(sheet, listOf(sheet, scanTestResult(2, null)), listOf(scanTestStudent(2))))
    }

    @Test
    fun thePanelExamIsTheFilterOrTheOnlyOneAmongTheSheets() {
        val one = listOf(scanTestResult(1, null, keyId = 4), scanTestResult(2, null, keyId = 4))
        assertEquals(4L, panelExamKeyId(null, one))
        assertEquals(9L, panelExamKeyId(9, one))
        assertNull(panelExamKeyId(null, one + scanTestResult(3, null, keyId = 5)))
    }

    @Test
    fun theStoreNamesThePanelExamAndAssignsThroughThePicker() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssign()
        val store = store(fake, backgroundScope)
        store.onIntent(SheetAssignIntent.Start)
        assertEquals("Quiz 1", store.state.value.panelKeyName)
        assertEquals(listOf(2L, 3L), store.state.value.missing.map { it.id })

        val sheet = store.state.value.unassigned.single()
        store.onIntent(SheetAssignIntent.Choose(sheet))
        store.onIntent(SheetAssignIntent.PickStudent(scanTestStudent(3)))
        assertNull(store.state.value.choosing)
        store.onIntent(SheetAssignIntent.Choose(sheet))
        store.onIntent(SheetAssignIntent.AddNewStudent("Mia"))
        store.onIntent(SheetAssignIntent.Assign(10, scanTestStudent(2)))
        store.onIntent(SheetAssignIntent.Delete(10))
        assertEquals(listOf("assign 10 3", "add Mia", "assign 10 99", "assign 10 2", "delete 10"), fake.calls)
    }

    @Test
    fun aNamePhotoIsLoadedOnceAndKept() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssign()
        val store = store(fake, backgroundScope)
        store.onIntent(SheetAssignIntent.LoadNameImage(10))
        store.onIntent(SheetAssignIntent.LoadNameImage(10))
        assertEquals(1, fake.nameImageReads)
        assertEquals(1, store.state.value.nameImages[10]?.size)
    }

    @Test
    fun theNamingDialogStoreReportsTheChosenOrNewlyAddedStudent() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssign()
        val store = NameSheetStore(1, ObserveSheetAssignStudents(fake), ObserveSheetAssignResults(fake), AddSheetStudent(fake), backgroundScope)
        store.onIntent(NameSheetIntent.Start)
        assertEquals(3, store.state.value.students.size)
        store.onIntent(NameSheetIntent.Pick(scanTestStudent(2)))
        assertEquals(NameSheetEffect.Chosen(2, "Student 2"), store.effects.first())
        store.onIntent(NameSheetIntent.AddNew("Mia"))
        assertEquals(NameSheetEffect.Chosen(99, "Mia"), store.effects.first())
    }
}
