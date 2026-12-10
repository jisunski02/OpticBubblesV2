package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.KIND_BOARD
import dev.jaysonguillen.opticbubbles.data.SubjectSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The subjects list: the pure rules, the reducer and the store against a fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class SubjectsMviTest {
    private fun summary(id: Long, name: String, students: Int = 0, scans: Int = 0, kind: String = "class") = SubjectSummary(id, name, "", students, 0, scans, 0, kind)

    private class FakeSubjects : SubjectsRepository {
        val subjects = MutableStateFlow(listOf<SubjectSummary>())
        val students = MutableStateFlow(0)
        val calls = mutableListOf<String>()
        var failure: Exception? = null
        override fun subjectSummaries() = subjects
        override fun distinctStudentCount() = students
        override suspend fun addSubject(name: String) { failure?.let { throw it }; calls += "add $name" }
        override suspend fun renameSubject(id: Long, name: String, section: String) { calls += "rename $id $name" }
        override suspend fun deleteSubject(id: Long) { calls += "delete $id" }
    }

    private fun store(fake: FakeSubjects, scope: kotlinx.coroutines.CoroutineScope) =
        SubjectsStore(ObserveSubjectsOverview(fake), AddSubject(fake), RenameSubject(fake), DeleteSubject(fake), scope)

    @Test
    fun boardExamsAreCountedApartFromTheSubjects() {
        val overview = subjectsOverviewOf(listOf(summary(1, "Math"), summary(2, "Board", kind = KIND_BOARD)), 7)
        assertEquals(listOf("Math"), overview.subjects.map { it.name })
        assertEquals(1, overview.boardExamCount)
        assertEquals(7, overview.studentCount)
    }

    @Test
    fun theBackupReminderNeedsOverdueNotDismissedAndSomethingToSave() {
        val used = listOf(summary(1, "Math", students = 2))
        assertTrue(subjectsBackupReminderShown(true, false, used))
        assertFalse(subjectsBackupReminderShown(false, false, used))
        assertFalse(subjectsBackupReminderShown(true, true, used))
        assertFalse(subjectsBackupReminderShown(true, false, listOf(summary(1, "Empty"))))
        assertFalse(subjectsBackupReminderShown(true, false, null))
    }

    @Test
    fun theReducerLoadsOpensAndClosesBoxes() {
        val subject = summary(1, "Math")
        var state = reduceSubjects(SubjectsState(), SubjectsResult.Loaded(SubjectsOverview(listOf(subject), 0, 3)))
        assertEquals(listOf(subject), state.subjects)
        state = reduceSubjects(state, SubjectsResult.Asked(SubjectsDialog.Deleting(subject)))
        assertEquals(SubjectsDialog.Deleting(subject), state.dialog)
        state = reduceSubjects(state, SubjectsResult.Dismissed)
        assertNull(state.dialog)
        assertTrue(reduceSubjects(state, SubjectsResult.ReminderDismissed).reminderDismissed)
        state = reduceSubjects(state, SubjectsResult.Failed("No"))
        assertEquals("No", state.notice)
        assertNull(reduceSubjects(state, SubjectsResult.NoticeCleared).notice)
    }

    @Test
    fun startShowsTheSubjectsAndFollowsChanges() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeSubjects()
        val store = store(fake, backgroundScope)
        assertNull(store.state.value.subjects)
        store.onIntent(SubjectsIntent.Start)
        store.onIntent(SubjectsIntent.Start)
        assertEquals(emptyList(), store.state.value.subjects)
        fake.subjects.value = listOf(summary(1, "Math"))
        fake.students.value = 4
        assertEquals(listOf("Math"), store.state.value.subjects?.map { it.name })
        assertEquals(4, store.state.value.overview?.studentCount)
    }

    @Test
    fun addingRenamingAndDeletingCloseTheBoxAndCallTheRepository() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeSubjects()
        val store = store(fake, backgroundScope)
        val subject = summary(1, "Math")
        store.onIntent(SubjectsIntent.AskAdd)
        assertEquals(SubjectsDialog.Adding, store.state.value.dialog)
        store.onIntent(SubjectsIntent.Add("Science"))
        assertNull(store.state.value.dialog)
        store.onIntent(SubjectsIntent.Rename(subject, "Maths"))
        store.onIntent(SubjectsIntent.Delete(subject))
        assertEquals(listOf("add Science", "rename 1 Maths", "delete 1"), fake.calls)
    }

    @Test
    fun aRefusedWriteBecomesANoticeThatIsShownOnce() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeSubjects().also { it.failure = IllegalStateException("Disk full") }
        val store = store(fake, backgroundScope)
        store.onIntent(SubjectsIntent.Add("Math"))
        assertEquals("Disk full", store.state.value.notice)
        store.onIntent(SubjectsIntent.NoticeShown)
        assertNull(store.state.value.notice)
        assertNotNull(store.state)
    }
}
