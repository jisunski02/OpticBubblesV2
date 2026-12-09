package dev.jaysonguillen.opticbubbles.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class KeyShadingTest {
    @Test
    fun eachItemWithALetterIsShadedAtItsChoiceCountedFromZeroAndItemsAreCountedFromOne() {
        assertEquals(mapOf(1 to setOf(0), 2 to setOf(1), 3 to setOf(3)), keyShading("A,B,D"))
    }

    @Test
    fun itemsStillUnsetShowNothing() {
        assertEquals(mapOf(1 to setOf(2), 3 to setOf(0)), keyShading("C,,A"))
        assertEquals(emptyMap(), keyShading(",,"))
        assertEquals(emptyMap(), keyShading(""))
    }

    @Test
    fun aFiveChoiceKeyReachesChoiceIndexFour() {
        assertEquals(mapOf(1 to setOf(4)), keyShading("E"))
    }

    @Test
    fun anItemThatTakesMoreThanOneRightAnswerShadesEveryOne() {
        assertEquals(mapOf(1 to setOf(0), 2 to setOf(1, 2), 3 to setOf(0, 1, 3)), keyShading("A,BC,ABD"))
    }

    @Test
    fun theTextAKeyIsPreviewedFromRoundTrips() {
        assertEquals("A,BC,", keyAnswersText(listOf("A", "BC", "")))
        assertEquals(mapOf(1 to setOf(0), 2 to setOf(1, 2)), keyShading(keyAnswersText(listOf("A", "BC", ""))))
    }
}
