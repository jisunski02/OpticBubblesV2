package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ClassSummary
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** One subject's screen: the hidden-key rule, the reducer and the store against a fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class SubjectDetailMviTest {
    private fun key(id: Long) = AnswerKey(id, 1, "Key $id", SheetSpec(20, 4), "A".repeat(20))
    private val classSeven = ClassSummary(5, 1, "7-A", 3, 2)

    private class FakeDetail : SubjectDetailRepository {
        val classes = MutableStateFlow(listOf<ClassSummary>())
        val keys = MutableStateFlow(listOf<AnswerKey>())
        val mark = MutableStateFlow<Int?>(null)
        val calls = mutableListOf<String>()
        override fun classSummaries(subjectId: Long) = classes
        override fun keys(subjectId: Long) = keys
        override fun subjectPassingMark(subjectId: Long) = mark
        override suspend fun setSubjectPassingMark(subjectId: Long, percent: Int?) { calls += "mark $subjectId $percent" }
        override suspend fun addClass(subjectId: Long, name: String) { calls += "add $subjectId $name" }
        override suspend fun renameClass(classId: Long, name: String) { calls += "rename $classId $name" }
        override suspend fun deleteClass(classId: Long) { calls += "delete class $classId" }
        override suspend fun deleteKey(keyId: Long) { calls += "delete key $keyId" }
    }

    private fun store(fake: FakeDetail, scope: kotlinx.coroutines.CoroutineScope) = SubjectDetailStore(
        1, ObserveSubjectDetail(fake), SetSubjectPassingMark(fake), AddSubjectClass(fake), RenameSubjectClass(fake), DeleteSubjectClass(fake), DeleteSubjectKey(fake), scope,
    )

    @Test
    fun aKeyWaitingForUndoIsHidden() {
        assertEquals(listOf(2L), subjectDetailVisibleKeys(listOf(key(1), key(2)), setOf(1L)).map { it.id })
    }

    @Test
    fun theReducerHidesAndRestoresKeysAndTracksBoxes() {
        var state = reduceSubjectDetail(SubjectDetailState(), SubjectDetailResult.Loaded(SubjectDetailContent(keys = listOf(key(1), key(2)))))
        state = reduceSubjectDetail(state, SubjectDetailResult.KeyHidden(1))
        assertEquals(listOf(2L), state.keys.map { it.id })
        state = reduceSubjectDetail(state, SubjectDetailResult.KeyRestored(1))
        assertEquals(2, state.keys.size)
        state = reduceSubjectDetail(state, SubjectDetailResult.Asked(SubjectDetailDialog.RenamingClass(classSeven)))
        assertEquals(SubjectDetailDialog.RenamingClass(classSeven), state.dialog)
        assertNull(reduceSubjectDetail(state, SubjectDetailResult.Dismissed).dialog)
    }

    @Test
    fun startLoadsClassesKeysAndTheMark() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeDetail()
        val store = store(fake, backgroundScope)
        store.onIntent(SubjectDetailIntent.Start)
        fake.classes.value = listOf(classSeven)
        fake.keys.value = listOf(key(9))
        fake.mark.value = 80
        assertEquals(listOf(classSeven), store.state.value.classes)
        assertEquals(listOf(9L), store.state.value.keys.map { it.id })
        assertEquals(80, store.state.value.content.subjectPassingMark)
    }

    @Test
    fun hidingAKeyThenDeletingItCallsTheRepositoryAndUndoBringsItBack() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeDetail().also { it.keys.value = listOf(key(1)) }
        val store = store(fake, backgroundScope)
        store.onIntent(SubjectDetailIntent.Start)
        store.onIntent(SubjectDetailIntent.HideKey(1))
        assertEquals(0, store.state.value.keys.size)
        store.onIntent(SubjectDetailIntent.RestoreKey(1))
        assertEquals(1, store.state.value.keys.size)
        store.onIntent(SubjectDetailIntent.DeleteKey(1))
        assertEquals(listOf("delete key 1"), fake.calls)
    }

    @Test
    fun classAndMarkWritesCloseTheirBox() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeDetail()
        val store = store(fake, backgroundScope)
        store.onIntent(SubjectDetailIntent.AskAddClass)
        store.onIntent(SubjectDetailIntent.AddClass("7-B"))
        assertNull(store.state.value.dialog)
        store.onIntent(SubjectDetailIntent.RenameClass(classSeven, "7-C"))
        store.onIntent(SubjectDetailIntent.DeleteClass(classSeven))
        store.onIntent(SubjectDetailIntent.AskSetMark)
        store.onIntent(SubjectDetailIntent.SaveMark(60))
        assertNull(store.state.value.dialog)
        assertEquals(listOf("add 1 7-B", "rename 5 7-C", "delete class 5", "mark 1 60"), fake.calls)
    }
}
