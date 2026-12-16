package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.ScanSource
import kotlin.test.Test
import kotlin.test.assertEquals

class ScanSourceChipTextTest {
    @Test
    fun eachSourceHasItsShortWord() {
        assertEquals(listOf("Camera", "Upload", "Online"), ScanSource.entries.map { scanSourceChipText(it, fromFiles = false) })
    }

    @Test
    fun aComputerNeverTalksAboutACamera() {
        assertEquals(listOf("Scan", "Upload", "Online"), ScanSource.entries.map { scanSourceChipText(it, fromFiles = true) })
    }
}
