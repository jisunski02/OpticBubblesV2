package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.StudentList
import kotlin.test.Test
import kotlin.test.assertEquals

class StudentListTest {
    @Test
    fun onePerLineWithBlanksAndRepeatsRemoved() {
        assertEquals(listOf("Ana Cruz", "Ben Reyes"), StudentList.parse("Ana Cruz\n\n  Ben Reyes \r\nana cruz\n"))
    }

    @Test
    fun listNumberingAndBulletsAreStripped() {
        val pasted = "1. Ana Cruz\n2) Ben Reyes\n3 - Carla Santos\n- Dan Lim\n\u2022 Ella Torres\n 10. Faye Ramos"
        assertEquals(listOf("Ana Cruz", "Ben Reyes", "Carla Santos", "Dan Lim", "Ella Torres", "Faye Ramos"), StudentList.parse(pasted))
    }

    @Test
    fun aPastedSpreadsheetRowKeepsTheNameCellsAndDropsRowNumbers() {
        assertEquals(listOf("Cruz Ana", "Reyes Ben"), StudentList.parse("1\tCruz\tAna\n2\tReyes\tBen"))
    }

    @Test
    fun namesWithHyphensAndNumbersInsideAreLeftAlone() {
        assertEquals(listOf("Mary-Ann Lim", "Juan dela Cruz III"), StudentList.parse("Mary-Ann Lim\nJuan dela Cruz III"))
    }

    @Test
    fun emptyTextGivesNothing() {
        assertEquals(emptyList(), StudentList.parse("  \n\n"))
    }
}
