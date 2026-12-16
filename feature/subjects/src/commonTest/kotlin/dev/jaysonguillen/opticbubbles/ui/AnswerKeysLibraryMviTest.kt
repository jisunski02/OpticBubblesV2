package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Subject
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class AnswerKeysLibraryMviTest {
    private fun key(id: Long, subjectId: Long, name: String) = AnswerKey(id, subjectId, name, SheetSpec(20, 4), "A".repeat(20))
    private val science = AnswerKeysLibrarySubject(Subject(1, "Science"), listOf(key(1, 1, "Quiz 1"), key(2, 1, "Long Test")))
    private val math = AnswerKeysLibrarySubject(Subject(2, "Math"), listOf(key(3, 2, "Quiz 1")))

    private class Fake(initial: List<AnswerKeysLibrarySubject>) : AnswerKeysLibraryRepository {
        val flow = MutableStateFlow(initial)
        override fun subjects(): Flow<List<AnswerKeysLibrarySubject>> = flow
    }

    @Test
    fun searchingMatchesAKeyNameOrASubjectNameAndLeavesOutSubjectsWithNothing() {
        val all = listOf(science, math)
        assertEquals(all, answerKeysLibraryShown(all, "  "))
        assertEquals(listOf("Science", "Math"), answerKeysLibraryShown(all, "quiz").map { it.subject.name }, "the same key name can be in two subjects")
        assertEquals(listOf("Long Test"), answerKeysLibraryShown(all, "long").single().keys.map { it.name })
        assertEquals(listOf("Math"), answerKeysLibraryShown(all, "math").map { it.subject.name })
        assertEquals(emptyList(), answerKeysLibraryShown(all, "zzz"))
    }

    @Test
    fun theStoreLoadsOnceAndFollowsChangesAndSearch() = runTest(UnconfinedTestDispatcher()) {
        val fake = Fake(listOf(science))
        val store = AnswerKeysLibraryStore(ObserveAnswerKeysLibrary(fake), backgroundScope)
        store.onIntent(AnswerKeysLibraryIntent.Start)
        store.onIntent(AnswerKeysLibraryIntent.Start)
        assertEquals(2, store.state.value.keyCount)
        fake.flow.value = listOf(science, math)
        assertEquals(3, store.state.value.keyCount)
        store.onIntent(AnswerKeysLibraryIntent.Search("math"))
        assertEquals(listOf("Math"), store.state.value.shown.map { it.subject.name })
    }
}
