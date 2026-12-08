package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.data.ScanResult
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnswerReaderTest {
    private fun read(vararg fills: Float) = AnswerReader.read(floatArrayOf(*fills))

    // ---- A clean answer
    @Test fun oneClearlyShaded() = assertEquals('C', read(0.02f, 0.05f, 0.85f, 0.0f))
    @Test fun oneSolidMarkWithOnlyNoiseBesideItIsAnAnswer() = assertEquals('B', read(0.04f, 0.9f, 0.08f, 0.11f))
    @Test fun eachChoiceCanBeTheAnswer() {
        for (c in 0 until 5) assertEquals('A' + c, AnswerReader.read(FloatArray(5) { if (it == c) 0.95f else 0f }))
    }

    // ---- Nothing
    @Test fun allEmptyIsBlank() = assertEquals(ScanResult.BLANK, read(0f, 0.02f, 0.04f, 0.01f))
    @Test fun noiseJustUnderTheFloorIsBlank() = assertEquals(ScanResult.BLANK, read(0.11f, 0.1f, 0f))

    // ---- Two solid marks
    @Test fun twoShadedIsMultiple() = assertEquals(ScanResult.MULTIPLE, read(0.9f, 0.8f, 0f, 0f))
    @Test fun threeShadedIsMultiple() = assertEquals(ScanResult.MULTIPLE, read(0.9f, 0.9f, 0.9f, 0f))
    @Test fun twoSolidMarksAndAPartialOneAreStillMultiple() = assertEquals(ScanResult.MULTIPLE, read(0.95f, 0.9f, 0.4f, 0f))

    // ---- Partly shaded: never an answer, whatever else is in the row
    @Test fun aHalfFilledBubbleAloneIsPartial() = assertEquals(ScanResult.PARTIAL, read(0f, 0.5f, 0f, 0f))
    @Test fun aTickOrCrossIsPartial() = assertEquals(ScanResult.PARTIAL, read(0f, 0f, 0.3f, 0f))
    @Test fun aSpeckIsPartial() = assertEquals(ScanResult.PARTIAL, read(0.16f, 0f, 0f, 0f))
    @Test fun twoHalfFilledBubblesArePartialNotAMultiple() = assertEquals(ScanResult.PARTIAL, read(0f, 0.47f, 0.47f, 0f))
    @Test fun justUnderSolidIsPartialAndJustOverIsAnAnswer() {
        assertEquals(ScanResult.PARTIAL, read(0f, AnswerReader.SOLID_FILL - 0.01f, 0f))
        assertEquals('B', read(0f, AnswerReader.SOLID_FILL + 0.01f, 0f))
    }

    // ---- One fully shaded bubble and a partly shaded one in the same row: wrong
    @Test fun fullPlusHalfShadedIsPartial() = assertEquals(ScanResult.PARTIAL, read(1f, 0.47f, 0f, 0f))
    @Test fun fullPlusAFaintSecondMarkIsPartial() = assertEquals(ScanResult.PARTIAL, read(0.95f, 0.4f, 0f))
    @Test fun fullPlusATickOrCrossIsPartial() = assertEquals(ScanResult.PARTIAL, read(0f, 0f, 1f, 0.3f))
    @Test fun fullPlusASpeckIsPartial() = assertEquals(ScanResult.PARTIAL, read(0.16f, 0f, 0f, 1f))
    @Test fun fullPlusAMarkJustAboveTheNoiseFloorIsPartial() = assertEquals(ScanResult.PARTIAL, read(1f, AnswerReader.DOUBT_FROM + 0.01f, 0f))
    @Test fun aSecondMarkLighterThanTheFirstButNotPartialByTheAbsoluteLineIsStillNotAnAnswer() {
        // 0.95 and 0.62: the second is over the solid line on its own but far lighter than the first, so it can't be called
        // a clean single answer either way.
        assertEquals(ScanResult.PARTIAL, read(0.95f, 0.62f, 0f))
    }
    @Test fun barelySolidPlusAPartialIsPartial() = assertEquals(ScanResult.PARTIAL, read(0.61f, 0.5f, 0f))
    @Test fun partialMarksOnSeveralOtherBubblesArePartial() = assertEquals(ScanResult.PARTIAL, read(0.2f, 1f, 0.3f, 0.25f))

    // ---- The flag the review screen uses
    @Test fun isDoubtfulIsExactlyWhenARowReadsAsPartial() {
        assertTrue(AnswerReader.isDoubtful(floatArrayOf(1f, 0.47f, 0f, 0f)))
        assertTrue(AnswerReader.isDoubtful(floatArrayOf(0f, 0.5f, 0f, 0f)))
        assertFalse(AnswerReader.isDoubtful(floatArrayOf(0.02f, 0.05f, 0.92f, 0f)))
        assertFalse(AnswerReader.isDoubtful(floatArrayOf(0f, 0f, 0f, 0f)))
        assertFalse(AnswerReader.isDoubtful(floatArrayOf(0.9f, 0.85f, 0f, 0f)))
    }

    // ---- The rule, over rows of every shape
    @Test fun aRowWithAPartlyShadedBubbleIsNeverAnAnswer() {
        val rnd = Random(42)
        repeat(20_000) {
            val n = 3 + rnd.nextInt(3)
            val fills = FloatArray(n) { if (rnd.nextInt(3) == 0) rnd.nextFloat() else 0f }
            val partly = fills.any { it >= AnswerReader.DOUBT_FROM && it < AnswerReader.SOLID_FILL }
            val r = AnswerReader.read(fills)
            if (partly) assertTrue(r == ScanResult.PARTIAL || r == ScanResult.MULTIPLE, "${fills.toList()} has a partly shaded bubble but read as $r")
            if (r in 'A'..'Z') {
                val at = r - 'A'
                assertTrue(fills[at] >= AnswerReader.SOLID_FILL, "${fills.toList()} read as $r but that bubble isn't solid")
                assertTrue(fills.indices.all { it == at || fills[it] < AnswerReader.DOUBT_FROM }, "${fills.toList()} read as $r with another bubble marked")
            }
        }
    }
}
