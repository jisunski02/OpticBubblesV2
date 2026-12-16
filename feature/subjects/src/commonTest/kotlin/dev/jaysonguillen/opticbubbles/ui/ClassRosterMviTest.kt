package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ClassOption
import dev.jaysonguillen.opticbubbles.data.ExamineeEntry
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import dev.jaysonguillen.opticbubbles.data.StudentSort
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A class's screen: the pure rules, the reducer and the store against a fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class ClassRosterMviTest {
    private val ana = Student(1, 1, "Ana Cruz", 10, "A-1")
    private val ben = Student(2, 1, "Ben Reyes", 10)
    private fun result(id: Long, studentId: Long?, keyId: Long, keyName: String, score: Int = 8) =
        ScanResult(id, studentId, studentId?.let { "S$it" }, keyId, keyName, score, 10, "", 1000L + id)
    private fun key(id: Long) = AnswerKey(id, 1, "Key $id", SheetSpec(20, 4), "A".repeat(20))

    private class FakeRoster : ClassRosterRepository {
        val students = MutableStateFlow(listOf<Student>())
        val keys = MutableStateFlow(listOf<AnswerKey>())
        val results = MutableStateFlow(listOf<ScanResult>())
        val sort = MutableStateFlow(StudentSort.LAST_NAME)
        val options = MutableStateFlow(listOf<ClassOption>())
        val classMark = MutableStateFlow<Int?>(null)
        val calls = mutableListOf<String>()
        override fun students(classId: Long) = students
        override fun keys(subjectId: Long) = keys
        override fun results(classId: Long) = results
        override fun studentSort() = sort
        override fun classOptions() = options
        override fun subjectPassingMark(subjectId: Long) = MutableStateFlow<Int?>(null)
        override fun classPassingMark(classId: Long) = classMark
        override suspend fun setStudentSort(sort: StudentSort) { calls += "sort $sort" }
        override suspend fun addStudent(classId: Long, name: String, examineeNo: String) { calls += "add $classId $name $examineeNo" }
        override suspend fun renameStudent(studentId: Long, name: String) { calls += "rename $studentId $name" }
        override suspend fun deleteStudent(studentId: Long) { calls += "delete student $studentId" }
        override suspend fun deleteResult(resultId: Long) { calls += "delete result $resultId" }
        override suspend fun setKeyPassingMark(keyId: Long, percent: Int?) { calls += "mark $keyId $percent" }
        override suspend fun addStudents(classId: Long, names: List<String>): Int { calls += "paste $names"; return names.size }
        override suspend fun addExaminees(classId: Long, entries: List<ExamineeEntry>): Int { calls += "examinees ${entries.size}"; return entries.size }
        override suspend fun newStudentCount(fromClassId: Long, toClassId: Long) = 2
        override suspend fun copyStudents(fromClassId: Long, toClassId: Long): Int { calls += "copy $fromClassId"; return 2 }
    }

    private fun store(fake: FakeRoster, scope: kotlinx.coroutines.CoroutineScope) = ClassRosterStore(
        1, 10, ObserveClassRoster(fake), SetRosterStudentSort(fake), AddRosterStudent(fake), RenameRosterStudent(fake), DeleteRosterStudent(fake), DeleteRosterResult(fake),
        SetRosterKeyPassingMark(fake), PasteRosterStudents(fake), PasteRosterExaminees(fake), CountNewRosterStudents(fake), CopyRosterStudents(fake), scope,
    )

    @Test
    fun searchIgnoresCaseAndMatchesTheExamineeNumber() {
        assertEquals(listOf(ana, ben), classRosterSearch(listOf(ana, ben), "  "))
        assertEquals(listOf(ana), classRosterSearch(listOf(ana, ben), "ANA  cruz"))
        assertEquals(listOf(ana), classRosterSearch(listOf(ana, ben), "a-1"))
        assertEquals(emptyList(), classRosterSearch(listOf(ana, ben), "zed"))
    }

    @Test
    fun hiddenStudentsTakeTheirScoresWithThem() {
        val scores = listOf(result(1, 1, 5, "Quiz"), result(2, 2, 5, "Quiz"), result(3, null, 5, "Quiz"))
        assertEquals(listOf(2L, 3L), classRosterVisibleResults(scores, emptySet(), setOf(1L)).map { it.id })
        assertEquals(listOf(1L, 3L), classRosterVisibleResults(scores, setOf(2L), emptySet()).map { it.id })
        assertEquals(listOf(2L), classRosterVisibleStudents(listOf(ana, ben), setOf(1L)).map { it.id })
    }

    @Test
    fun scanningNeedsKeysAndStudentsAndSaysWhatIsMissing() {
        assertTrue(classRosterCanScan(true, true))
        assertFalse(classRosterCanScan(false, true))
        assertEquals("Add an answer key to the subject and students to this class first", classRosterScanBlockedReason(false, false))
        assertEquals("Add an answer key to the subject first", classRosterScanBlockedReason(false, true))
        assertEquals("Add your students first", classRosterScanBlockedReason(true, false))
    }

    @Test
    fun examsAreGroupedSortedAndTheOnlyOneIsAnalysed() {
        val scores = listOf(result(1, 1, 5, "quiz"), result(2, 2, 5, "quiz"), result(3, 1, 6, "Final"))
        val exams = classRosterExams(scores)
        assertEquals(listOf(ClassRosterExam(6, "Final", 1), ClassRosterExam(5, "quiz", 2)), exams)
        assertNull(classRosterAnalysisKeyId(null, exams))
        assertEquals(5L, classRosterAnalysisKeyId(5, exams))
        assertEquals(6L, classRosterAnalysisKeyId(null, exams.take(1)))
        assertNull(classRosterActiveExam(99, scores))
        assertEquals(5L, classRosterActiveExam(5, scores))
    }

    @Test
    fun theSharedFileIsNamedAfterTheClassAndExam() {
        val share = classRosterShare("Math", "7-A", listOf(result(1, 1, 5, "Long quiz"), result(2, 1, 6, "Other")), 5)
        assertEquals("Math-7-A-Long-quiz-scores.csv", share.fileName)
        assertTrue(share.csv.contains("Long quiz"))
        assertFalse(share.csv.contains("Other"))
    }

    @Test
    fun pastedNamesAlreadyInTheClassAreLeftOut() {
        assertEquals(listOf("Cy"), studentNamesToAdd(listOf("ana cruz", "Ben"), listOf("Ana Cruz", "BEN", "Cy")))
        assertEquals("Added 1 student", classRosterAddedMessage(1, "student"))
        assertEquals("Added 2 examinees", classRosterAddedMessage(2, "examinee"))
        assertEquals("Everyone from 7-B is already here", classRosterCopiedMessage(0, "7-B"))
        assertEquals("Added 3 students from 7-B", classRosterCopiedMessage(3, "7-B"))
        assertEquals(listOf(7L), classRosterCopySources(listOf(ClassOption(10, "7-A", 3), ClassOption(7, "7-B", 2), ClassOption(8, "7-C", 0)), 10).map { it.id })
    }

    @Test
    fun theReducerKeepsTheFilterHiddenRowsAndNotice() {
        var state = ClassRosterState(classId = 10)
        state = reduceClassRoster(state, ClassRosterResult.Loaded(ClassRosterContent(listOf(ana, ben), listOf(key(5)), listOf(result(1, 1, 5, "Quiz"), result(2, 2, 5, "Quiz")))))
        state = reduceClassRoster(state, ClassRosterResult.Searched("ben"))
        assertEquals(listOf(ben), state.shownStudents)
        state = reduceClassRoster(state, ClassRosterResult.StudentHidden(2))
        assertEquals(listOf(1L), state.results.map { it.id })
        state = reduceClassRoster(state, ClassRosterResult.StudentRestored(2))
        state = reduceClassRoster(state, ClassRosterResult.ExamPicked(5))
        assertEquals(5L, state.activeExam)
        assertEquals(5L, state.viewKey?.id)
        state = reduceClassRoster(state, ClassRosterResult.Noticed("Added 2 students"))
        assertEquals("Added 2 students", state.notice)
        assertNull(reduceClassRoster(state, ClassRosterResult.NoticeCleared).notice)
    }

    @Test
    fun startLoadsAndASecondStartKeepsWhatIsThere() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoster().also { it.students.value = listOf(ana) }
        val store = store(fake, backgroundScope)
        store.onIntent(ClassRosterIntent.Start)
        store.onIntent(ClassRosterIntent.Search("an"))
        store.onIntent(ClassRosterIntent.Start)
        assertEquals(listOf(ana), store.state.value.students)
        assertEquals("an", store.state.value.query)
    }

    @Test
    fun deletesCommitOnlyWhenAskedAndWritesCloseTheirBox() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoster()
        val store = store(fake, backgroundScope)
        store.onIntent(ClassRosterIntent.HideStudent(1))
        assertEquals(emptyList(), fake.calls)
        store.onIntent(ClassRosterIntent.DeleteStudent(1))
        store.onIntent(ClassRosterIntent.DeleteResult(3))
        store.onIntent(ClassRosterIntent.AskAddStudent)
        store.onIntent(ClassRosterIntent.AddExaminee("7", "Cy"))
        assertNull(store.state.value.dialog)
        store.onIntent(ClassRosterIntent.RenameStudent(ana, "Anna"))
        store.onIntent(ClassRosterIntent.SortBy(StudentSort.FIRST_NAME))
        store.onIntent(ClassRosterIntent.SaveMark(5, 60))
        assertEquals(listOf("delete student 1", "delete result 3", "add 10 Cy 7", "rename 1 Anna", "sort FIRST_NAME", "mark 5 60"), fake.calls)
    }

    @Test
    fun pastingAndCopyingSayHowManyWereAdded() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoster().also { it.options.value = listOf(ClassOption(7, "7-B", 2)) }
        val store = store(fake, backgroundScope)
        store.onIntent(ClassRosterIntent.Start)
        store.onIntent(ClassRosterIntent.AskPaste)
        store.onIntent(ClassRosterIntent.PasteStudents(listOf("Cy", "Di")))
        assertNull(store.state.value.dialog)
        assertEquals("Added 2 students", store.state.value.notice)
        store.onIntent(ClassRosterIntent.AskCopy)
        assertEquals(ClassRosterDialog.Copying(mapOf(7L to 2)), store.state.value.dialog)
        store.onIntent(ClassRosterIntent.CopyFrom(ClassOption(7, "7-B", 2)))
        assertEquals("Added 2 students from 7-B", store.state.value.notice)
    }

    // ---- One passing rate ------------------------------------------------------------------------------------------------------------

    @Test
    fun aClassFromTheSchoolShowsItsOneRateWhateverTheExamsSayAndAClassMadeHereShowsTheExamsOrNothingWhenTheyDiffer() {
        assertEquals(75, classRosterShownPassingMark(classMark = 75, viewKeyMark = 60, examMarks = listOf(60, 80), appMark = 50), "the school's rate beats everything")
        assertEquals(60, classRosterShownPassingMark(null, viewKeyMark = 60, examMarks = listOf(60, 80), appMark = 50), "the exam in view")
        assertEquals(70, classRosterShownPassingMark(null, null, examMarks = listOf(70, 70), appMark = 50), "every exam shares it")
        assertEquals(50, classRosterShownPassingMark(null, null, examMarks = emptyList(), appMark = 50), "no exam yet: the app's")
        assertNull(classRosterShownPassingMark(null, null, examMarks = listOf(60, 80), appMark = 50), "the only case with more than one")
    }

    @Test
    fun theStoreCarriesTheClassesRateFromTheRepository() = kotlinx.coroutines.test.runTest(kotlinx.coroutines.test.UnconfinedTestDispatcher()) {
        val fake = FakeRoster()
        fake.classMark.value = 72
        val store = store(fake, backgroundScope)
        store.onIntent(ClassRosterIntent.Start)

        assertEquals(72, store.state.value.content.classPassingMark)
    }
}
