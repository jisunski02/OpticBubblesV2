package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Corrections screen: the turn-down rule, the reducer and the store against a fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class CorrectionsMviTest {
    private fun correction(id: String) = WaitingCorrection(id, "SC$id", "Ana", "Quiz 1", "7-Rose", "Mr. Cruz", "misread", null, 10, 11, 20, listOf(ChangedItem(3, "B", "C")))

    private class FakeCorrections(val waiting: MutableList<WaitingCorrection>) : CorrectionsRepository {
        val calls = mutableListOf<String>()
        var refuse: String? = null
        override suspend fun waiting() = waiting.toList()
        override suspend fun approve(correctionId: String) { refuse?.let { throw IllegalStateException(it) }; calls += "approve $correctionId"; waiting.removeAll { it.id == correctionId } }
        override suspend fun turnDown(correctionId: String, reason: String) { calls += "turn down $correctionId $reason"; waiting.removeAll { it.id == correctionId } }
    }

    private fun storeOf(fake: CorrectionsRepository, scope: kotlinx.coroutines.CoroutineScope) =
        CorrectionsStore(LoadWaitingCorrections(fake), ApproveWaitingCorrection(fake), TurnDownWaitingCorrection(fake), scope)

    @Test
    fun aTurnDownNeedsAReason() {
        assertFalse(CorrectionTurnDown(correction("1")).canConfirm)
        assertFalse(CorrectionTurnDown(correction("1"), "  ").canConfirm)
        assertTrue(CorrectionTurnDown(correction("1"), "Scan is clear").canConfirm)
    }

    @Test
    fun theReducerKeepsTheReasonWhileTheBoxIsOpen() {
        var state = reduceCorrections(CorrectionsState(), CorrectionsResult.Loaded(listOf(correction("1"))))
        assertEquals(1, state.waiting?.size)
        state = reduceCorrections(state, CorrectionsResult.Asked(correction("1")))
        state = reduceCorrections(state, CorrectionsResult.ReasonChanged("No"))
        assertEquals("No", state.turningDown?.reason)
        state = reduceCorrections(state, CorrectionsResult.Cancelled)
        assertNull(state.turningDown)
        state = reduceCorrections(state, CorrectionsResult.Failed("Offline"))
        assertEquals("Offline", state.problem)
    }

    @Test
    fun approvingAndTurningDownSendTheCallAndReloadTheQueue() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeCorrections(mutableListOf(correction("1"), correction("2"), correction("3")))
        val store = storeOf(fake, backgroundScope)
        store.onIntent(CorrectionsIntent.Start)
        assertEquals(3, store.state.value.waiting?.size)

        store.onIntent(CorrectionsIntent.Approve(correction("1")))
        assertEquals(listOf("2", "3"), store.state.value.waiting?.map { it.id })

        store.onIntent(CorrectionsIntent.AskTurnDown(correction("2")))
        store.onIntent(CorrectionsIntent.ConfirmTurnDown)
        assertEquals(listOf("approve 1"), fake.calls, "no reason yet, nothing sent")
        store.onIntent(CorrectionsIntent.ChangeReason(" Not a misread "))
        store.onIntent(CorrectionsIntent.ConfirmTurnDown)

        assertEquals(listOf("approve 1", "turn down 2  Not a misread "), fake.calls)
        assertEquals(listOf("3"), store.state.value.waiting?.map { it.id })
        assertNull(store.state.value.turningDown)
    }

    @Test
    fun aRefusedApprovalShowsTheProblemAndKeepsTheList() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeCorrections(mutableListOf(correction("1")))
        val store = storeOf(fake, backgroundScope)
        store.onIntent(CorrectionsIntent.Start)
        fake.refuse = "Already decided"
        store.onIntent(CorrectionsIntent.Approve(correction("1")))
        assertTrue(store.state.value.problem != null)
        assertEquals(1, store.state.value.waiting?.size)
    }
}
