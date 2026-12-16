package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class KeyEditorMviTest {
    private class FakeKeyEditorRepository(var key: AnswerKey? = null) : KeyEditorRepository {
        val calls = mutableListOf<String>()
        val subjectMark = MutableStateFlow<Int?>(70)
        var keyReads = 0
        override fun key(keyId: Long): Flow<AnswerKey?> { keyReads++; return MutableStateFlow(key) }
        override fun subjectPassingMark(subjectId: Long): Flow<Int?> = subjectMark.map { it }
        override suspend fun addKey(subjectId: Long, name: String, spec: SheetSpec, answers: String, alsoAccept: String, maxCorrect: Int, passingMark: Int?): Long {
            calls += "add $subjectId $name ${spec.questions}/${spec.choices} $answers $alsoAccept $maxCorrect $passingMark"
            return 99
        }
        override suspend fun updateKey(keyId: Long, name: String, spec: SheetSpec, answers: String, alsoAccept: String, maxCorrect: Int, passingMark: Int?) {
            calls += "update $keyId $name $answers"
        }
        override suspend fun setKeyWeight(keyId: Long, weight: Int) { calls += "weight $keyId $weight" }
        var otherNames: List<String> = emptyList()
        override suspend fun otherKeyNames(subjectId: Long, exceptKeyId: Long?): List<String> = otherNames
    }

    private fun storeFor(fake: FakeKeyEditorRepository, keyId: Long?, scope: kotlinx.coroutines.CoroutineScope) = KeyEditorStore(
        subjectId = 5, keyId = keyId, loadKey = LoadKeyForEditing(fake), observeSubjectMark = ObserveKeySubjectMark(fake),
        saveOnDevice = SaveKeyOnDevice(fake), saveWithSchool = SaveKeyWithSchool(fake), loadHistory = LoadKeyEditHistory(), scope = scope,
    )

    private fun storedKey() = AnswerKey(id = 7, subjectId = 5, name = "Quiz", spec = SheetSpec(20, 4), answers = "ABCD" + "A".repeat(16), maxCorrect = 1, passingMark = 60)

    @Test
    fun answersAreFittedToTheSizeTheChoicesAndTheLimit() {
        val state = KeyEditorState(questionsText = "20", choices = 3, accepted = listOf("AD", "BC") + List(18) { "" }, maxCorrect = 1)
        // D is not a choice on a 3-choice sheet, and only one letter may stay when one answer is allowed.
        assertEquals(listOf("A", "B"), state.shown?.take(2))
        assertEquals(2, state.answered)
        assertEquals(20, state.shown?.size)
    }

    @Test
    fun savingNeedsANameAValidSizeAndNoLockOrSendingInProgress() {
        val ready = KeyEditorState(name = "Quiz", loaded = true)
        assertTrue(ready.canSave(locked = false, board = false))
        assertFalse(ready.canSave(locked = true, board = false))
        assertFalse(ready.copy(name = " ").canSave(locked = false, board = false))
        assertFalse(ready.copy(sending = true).canSave(locked = false, board = false))
        assertFalse(ready.copy(questionsText = "3").canSave(locked = false, board = false))
        assertFalse(ready.copy(weightText = "").canSave(locked = false, board = true))
        assertTrue(ready.copy(weightText = "40").canSave(locked = false, board = true))
    }

    @Test
    fun theReducerLoadsAKeyIntoTheDraftAndRemembersItsOriginalAnswers() {
        val state = reduceKeyEditor(KeyEditorState(), KeyEditorResult.Loaded(storedKey()))
        assertTrue(state.loaded)
        assertEquals("Quiz", state.name)
        assertEquals(60, state.passingMark)
        assertEquals("B", state.accepted[1])
        assertEquals(state.accepted, state.originalAnswers)
        assertTrue(reduceKeyEditor(KeyEditorState(), KeyEditorResult.Loaded(null)).loaded)
    }

    @Test
    fun theReducerHandlesNameWeightSheetAndSending() {
        var state = reduceKeyEditor(KeyEditorState(onSheet = true), KeyEditorResult.NameMissingFlagged)
        assertTrue(state.nameMissing)
        assertFalse(state.onSheet)
        state = reduceKeyEditor(state, KeyEditorResult.NameChanged("Midterm"))
        assertFalse(state.nameMissing)
        assertEquals("12", reduceKeyEditor(state, KeyEditorResult.WeightChanged("1a2x")).weightText)
        assertEquals("123", reduceKeyEditor(state, KeyEditorResult.WeightChanged("12345")).weightText)
        state = reduceKeyEditor(state, KeyEditorResult.SendStarted)
        assertTrue(state.sending)
        state = reduceKeyEditor(state, KeyEditorResult.SendFailed("Refused"))
        assertFalse(state.sending)
        assertEquals("Refused", state.sendError)
        assertNull(reduceKeyEditor(state, KeyEditorResult.SendStarted).sendError)
    }

    @Test
    fun startLoadsTheKeyOnceSoTheDraftSurvivesComingBackFromThePreview() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeKeyEditorRepository(storedKey())
        val store = storeFor(fake, keyId = 7, scope = backgroundScope)
        store.onIntent(KeyEditorIntent.Start)
        assertEquals("Quiz", store.state.value.name)
        assertEquals(70, store.state.value.subjectMark)

        store.onIntent(KeyEditorIntent.ChangeName("Quiz, edited"))
        store.onIntent(KeyEditorIntent.OpenSheet)
        // Going to "Preview answers" and back shows the screen again, which sends Start again.
        store.onIntent(KeyEditorIntent.Start)
        assertEquals("Quiz, edited", store.state.value.name)
        assertTrue(store.state.value.onSheet)
        assertEquals(1, fake.keyReads)
    }

    @Test
    fun aNewKeyIsReadyAtOnceAndSavingItAddsAndTellsTheScreen() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeKeyEditorRepository()
        val store = storeFor(fake, keyId = null, scope = backgroundScope)
        assertTrue(store.state.value.loaded)
        val effects = mutableListOf<KeyEditorEffect>()
        backgroundScope.launch { store.effects.collect { effects += it } }
        store.onIntent(KeyEditorIntent.Start)
        store.onIntent(KeyEditorIntent.ChangeName("  Long quiz "))
        store.onIntent(KeyEditorIntent.ChangeAnswers(listOf("B")))
        store.onIntent(KeyEditorIntent.Save(board = false, schoolSend = null))
        val call = fake.calls.single()
        assertTrue(call.startsWith("add 5 "), call)
        assertTrue(call.contains("Long quiz"), call)
        assertTrue(call.contains("20/4 B" + "_".repeat(19) + "  1 null"), call)
        assertEquals(listOf<KeyEditorEffect>(KeyEditorEffect.Saved(99, created = true)), effects)
    }

    @Test
    fun aSubjectCannotHaveTwoKeysWithTheSameNameAndNothingIsSaved() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeKeyEditorRepository()
        fake.otherNames = listOf("Quiz 1", "Long Test")
        val store = storeFor(fake, keyId = null, scope = backgroundScope)
        store.onIntent(KeyEditorIntent.Start)
        store.onIntent(KeyEditorIntent.ChangeName("  quiz 1 "))
        store.onIntent(KeyEditorIntent.ChangeAnswers(listOf("B")))
        store.onIntent(KeyEditorIntent.Save(board = false, schoolSend = null))
        assertEquals(emptyList(), fake.calls, "the duplicate was not saved")
        assertTrue(store.state.value.sendError?.contains("already has an answer key called \"quiz 1\"") == true, store.state.value.sendError.toString())
        store.onIntent(KeyEditorIntent.ChangeName("Quiz 2"))
        store.onIntent(KeyEditorIntent.Save(board = false, schoolSend = null))
        assertTrue(fake.calls.single().startsWith("add 5 Quiz 2"))
        assertTrue(keyNameTaken(listOf("Quiz 1"), "QUIZ 1"))
        assertTrue(!keyNameTaken(listOf("Quiz 1"), "Quiz 2"))
    }

    @Test
    fun aBoardPartAlsoSavesItsWeight() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeKeyEditorRepository()
        val store = storeFor(fake, keyId = null, scope = backgroundScope)
        store.onIntent(KeyEditorIntent.ChangeName("Part 1"))
        store.onIntent(KeyEditorIntent.ChangeWeight("40"))
        store.onIntent(KeyEditorIntent.Save(board = true, schoolSend = null))
        assertEquals("weight 99 40", fake.calls.last())
    }

    @Test
    fun savingWithoutANameGoesBackToTheFormAndSavesNothing() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeKeyEditorRepository()
        val store = storeFor(fake, keyId = null, scope = backgroundScope)
        store.onIntent(KeyEditorIntent.OpenSheet)
        store.onIntent(KeyEditorIntent.Save(board = false, schoolSend = null))
        assertTrue(store.state.value.nameMissing)
        assertFalse(store.state.value.onSheet)
        assertTrue(fake.calls.isEmpty())
    }

    @Test
    fun aSchoolKeyIsSentFirstAndOnlyThenChangedHere() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeKeyEditorRepository(storedKey())
        val store = storeFor(fake, keyId = 7, scope = backgroundScope)
        val effects = mutableListOf<KeyEditorEffect>()
        backgroundScope.launch { store.effects.collect { effects += it } }
        store.onIntent(KeyEditorIntent.Start)

        // The school refuses: nothing changes here and the reason is shown.
        store.onIntent(KeyEditorIntent.Save(board = false, schoolSend = { _, _, _, _, _ -> "Not yours to change" }))
        assertEquals("Not yours to change", store.state.value.sendError)
        assertFalse(store.state.value.sending)
        assertTrue(fake.calls.isEmpty())
        assertTrue(effects.isEmpty())

        val sent = mutableListOf<String>()
        store.onIntent(KeyEditorIntent.Save(board = false, schoolSend = { name, answers, _, _, _ -> sent += "$name $answers"; null }))
        assertEquals(listOf("Quiz " + "ABCD" + "A".repeat(16)), sent)
        assertEquals(1, fake.calls.size)
        assertTrue(fake.calls.single().startsWith("update 7 Quiz"))
        assertNull(store.state.value.sendError)
        assertEquals(listOf<KeyEditorEffect>(KeyEditorEffect.Saved(7, created = false)), effects)
    }

    @Test
    fun theHistoryOpensLoadingAndFillsIn() = runTest(UnconfinedTestDispatcher()) {
        val store = storeFor(FakeKeyEditorRepository(), keyId = null, scope = backgroundScope)
        store.onIntent(KeyEditorIntent.OpenHistory { listOf("Item 3 changed") })
        assertTrue(store.state.value.showingHistory)
        assertEquals(listOf("Item 3 changed"), store.state.value.historyLines)
        store.onIntent(KeyEditorIntent.CloseHistory)
        assertFalse(store.state.value.showingHistory)
        store.onIntent(KeyEditorIntent.OpenHistory { null })
        assertEquals(emptyList(), store.state.value.historyLines)
    }

    @Test
    fun clearAllEmptiesEveryItemOfTheCurrentSize() = runTest(UnconfinedTestDispatcher()) {
        val store = storeFor(FakeKeyEditorRepository(), keyId = null, scope = backgroundScope)
        store.onIntent(KeyEditorIntent.ChangeQuestions("30"))
        store.onIntent(KeyEditorIntent.ChangeAnswers(List(30) { "A" }))
        assertEquals(30, store.state.value.answered)
        store.onIntent(KeyEditorIntent.ClearAnswers)
        assertEquals(0, store.state.value.answered)
        assertEquals(30, store.state.value.accepted.size)
    }
}
