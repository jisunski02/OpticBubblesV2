package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.scan.ScanStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WrongKeyWatchTest {
    private val wrong = ScanStatus.WrongSheet()

    @Test
    fun aWrongSheetIsRememberedAndShownOnceItSettles() {
        var state = reduceWrongKeyWatch(WrongKeyWatchState(), WrongKeyWatchEvent.Status(wrong))
        assertEquals(wrong, state.lastWrong)
        assertTrue(!state.showing)
        state = reduceWrongKeyWatch(state, WrongKeyWatchEvent.Settled)
        assertTrue(state.showing)
    }

    @Test
    fun aMissingSheetKeepsItButAGoodReadingClearsEverything() {
        var state = reduceWrongKeyWatch(WrongKeyWatchState(), WrongKeyWatchEvent.Status(wrong))
        state = reduceWrongKeyWatch(state, WrongKeyWatchEvent.Settled)
        assertEquals(state, reduceWrongKeyWatch(state, WrongKeyWatchEvent.Status(ScanStatus.Searching)))
        assertEquals(WrongKeyWatchState(), reduceWrongKeyWatch(state, WrongKeyWatchEvent.Status(ScanStatus.Reading(1, 3))))
        assertEquals(WrongKeyWatchState(), reduceWrongKeyWatch(state, WrongKeyWatchEvent.Status(ScanStatus.NextSheet)))
    }

    @Test
    fun dismissingHidesItUntilAGoodReadingAndChoosingAKeyForgetsTheSheet() {
        val shown = WrongKeyWatchState(wrong, showing = true)
        val dismissed = reduceWrongKeyWatch(shown, WrongKeyWatchEvent.Dismissed)
        assertTrue(dismissed.dismissed && !dismissed.showing)
        val chosen = reduceWrongKeyWatch(shown, WrongKeyWatchEvent.KeyChosen)
        assertEquals(WrongKeyWatchState(lastWrong = null, showing = false), chosen)
    }
}
