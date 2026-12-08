package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.data.ScanResult
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnswerStabilizerTest {
    private fun row(vararg fills: Float) = listOf(floatArrayOf(*fills))

    @Test fun aSteadyReadingPassesStraightThrough() {
        val s = AnswerStabilizer()
        repeat(5) { assertEquals("B", s.update(row(0f, 0.95f, 0f))) }
    }

    @Test fun aSingleOddPictureDoesNotChangeTheReading() {
        val s = AnswerStabilizer()
        assertEquals("B", s.update(row(0f, 0.95f, 0f)))
        // One picture where the mark looks lighter: still B.
        assertEquals("B", s.update(row(0f, 0.4f, 0f)))
        assertEquals("B", s.update(row(0f, 0.95f, 0f)))
    }

    @Test fun aReadingThatChangesForGoodIsFollowedAfterAFewPictures() {
        val s = AnswerStabilizer(hold = 3)
        assertEquals("B", s.update(row(0f, 0.95f, 0f)))
        assertEquals("B", s.update(row(0f, 0.3f, 0f)))
        assertEquals("B", s.update(row(0f, 0.3f, 0f)))
        assertEquals("" + ScanResult.PARTIAL, s.update(row(0f, 0.3f, 0f)))
    }

    @Test fun aMarkSittingOnTheEdgeOfTheThresholdNoLongerFlickers() {
        // Ink readings wobbling either side of the line that makes an answer, as a half-shaded bubble does on a live camera.
        val rnd = Random(7)
        val line = AnswerReader.SOLID_FILL
        val readings = List(60) { row(0f, line + (rnd.nextFloat() - 0.5f) * 0.12f, 0f) }
        val raw = readings.map { AnswerReader.read(it[0]) }
        assertTrue(raw.zipWithNext().count { it.first != it.second } > 10, "the raw readings should flicker for this test to mean anything")

        val s = AnswerStabilizer(hold = 3)
        val steady = readings.map { s.update(it) }
        val changes = steady.zipWithNext().count { it.first != it.second }
        assertTrue(changes <= 6, "the steady reading changed $changes times")
    }

    @Test fun aNewSheetStartsFromItsOwnFirstReading() {
        val s = AnswerStabilizer()
        assertEquals("B", s.update(row(0f, 0.95f, 0f)))
        s.reset()
        assertEquals("C", s.update(row(0f, 0f, 0.95f)))
    }
}
