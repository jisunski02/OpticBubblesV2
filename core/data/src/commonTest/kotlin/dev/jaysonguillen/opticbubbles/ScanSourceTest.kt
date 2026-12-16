package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.ScanSource
import kotlin.test.Test
import kotlin.test.assertEquals

class ScanSourceTest {
    @Test
    fun everyCodeReadsBackToItsSource() {
        for (source in ScanSource.entries) assertEquals(source, ScanSource.fromCode(source.code))
        assertEquals(listOf("camera", "upload", "online"), ScanSource.entries.map { it.code })
    }

    @Test
    fun anUnknownOrMissingCodeReadsAsCamera() {
        assertEquals(ScanSource.Camera, ScanSource.fromCode(null))
        assertEquals(ScanSource.Camera, ScanSource.fromCode("hologram"))
    }

    @Test
    fun labelsAreTheOnesShownToPeople() {
        assertEquals(listOf("Camera scan", "Uploaded picture", "Online assessment"), ScanSource.entries.map { it.label })
    }
}
