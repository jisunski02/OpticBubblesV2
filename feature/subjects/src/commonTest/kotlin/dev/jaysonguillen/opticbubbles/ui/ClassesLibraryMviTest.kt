package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ClassesLibraryMviTest {
    private val tulip = ClassesLibraryClass(1, "Science", 10, "7-Tulip", 12)
    private val rose = ClassesLibraryClass(1, "Science", 11, "7-Rose", 15)
    private val mathRose = ClassesLibraryClass(2, "Math", 20, "7-Rose", 15)

    private class Fake(initial: List<ClassesLibraryClass>) : ClassesLibraryRepository {
        val flow = MutableStateFlow(initial)
        override fun classes(): Flow<List<ClassesLibraryClass>> = flow
    }

    @Test
    fun searchingMatchesAClassOrASubjectName() {
        val all = listOf(tulip, rose, mathRose)
        assertEquals(all, classesLibraryShown(all, " "))
        assertEquals(listOf(rose, mathRose), classesLibraryShown(all, "rose"))
        assertEquals(listOf(tulip, rose), classesLibraryShown(all, "science"))
        assertEquals(emptyList(), classesLibraryShown(all, "zzz"))
    }

    @Test
    fun theStoreLoadsOnceFollowsChangesAndFilters() = runTest(UnconfinedTestDispatcher()) {
        val fake = Fake(listOf(tulip))
        val store = ClassesLibraryStore(ObserveClassesLibrary(fake), backgroundScope)
        store.onIntent(ClassesLibraryIntent.Start)
        store.onIntent(ClassesLibraryIntent.Start)
        assertEquals(listOf(tulip), store.state.value.shown)
        fake.flow.value = listOf(tulip, mathRose)
        store.onIntent(ClassesLibraryIntent.Search("math"))
        assertEquals(listOf(mathRose), store.state.value.shown)
    }
}
