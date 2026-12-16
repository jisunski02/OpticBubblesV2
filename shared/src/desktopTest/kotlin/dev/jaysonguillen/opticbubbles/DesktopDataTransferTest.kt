package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.ui.FileChooser
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopDataTransferTest {
    private val folder: File = Files.createTempDirectory("opticbubbles-transfer").toFile()

    /** Answers the dialogs without showing any. */
    private class FakeChooser(var toOpen: File? = null, var toSave: File? = null) : FileChooser {
        var savedAs: String? = null
        override fun open(title: String, extensions: List<String>, multiple: Boolean) = listOfNotNull(toOpen)
        override fun save(title: String, suggestedName: String): File? { savedAs = suggestedName; return toSave }
    }

    private val chooser = FakeChooser()
    private val transfer = DesktopDataTransfer(chooser)

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    @Test
    fun sharingTextWritesItWhereTheTeacherChoseAndCleansTheName() {
        chooser.toSave = File(folder, "scores.csv")
        transfer.shareText("Math 7 / Quiz #1.csv", "text/csv", "name,score\nAna,9")

        assertEquals("Math_7_Quiz_1.csv", chooser.savedAs)
        assertEquals("name,score\nAna,9", File(folder, "scores.csv").readText())
    }

    @Test
    fun cancellingTheSaveDialogWritesNothing() {
        chooser.toSave = null
        transfer.shareBytes("picture.jpg", "image/jpeg", byteArrayOf(1, 2, 3))

        assertEquals(emptyList(), folder.list()!!.toList(), "nothing was written")
    }

    @Test
    fun pickingAClassListHandsBackItsTextWithoutTheByteOrderMark() {
        chooser.toOpen = File(folder, "class.csv").apply { writeText("﻿Ana Cruz\nBen Reyes") }
        var received: String? = null

        transfer.pickText { received = it }

        assertEquals("Ana Cruz\nBen Reyes", received)
    }
}
