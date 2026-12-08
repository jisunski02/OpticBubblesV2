package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.DesktopLocalDatabase
import dev.jaysonguillen.opticbubbles.data.RestoreResult
import dev.jaysonguillen.opticbubbles.ui.FileChooser
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopDataTransferTest {
    private val folder: File = Files.createTempDirectory("opticbubbles-transfer").toFile()
    private val database = DesktopLocalDatabase(File(folder, "app/opticbubbles.db"))
    private var clock = 1_700_000_000_000L
    private var restoredFile: File? = null
    private var undoRequested = false

    /** Answers the dialogs without showing any. */
    private class FakeChooser(var toOpen: File? = null, var toSave: File? = null) : FileChooser {
        var savedAs: String? = null
        override fun open(title: String, extensions: List<String>, multiple: Boolean) = listOfNotNull(toOpen)
        override fun save(title: String, suggestedName: String): File? { savedAs = suggestedName; return toSave }
    }

    private val chooser = FakeChooser()
    private val transfer = DesktopDataTransfer(database, chooser, onRestoreFile = { restoredFile = it }, onUndoRestore = { undoRequested = true }, now = { clock })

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

        assertEquals(listOf("app"), folder.list()!!.toList(), "only the database folder exists")
    }

    @Test
    fun pickingAClassListHandsBackItsTextWithoutTheByteOrderMark() {
        chooser.toOpen = File(folder, "class.csv").apply { writeText("﻿Ana Cruz\nBen Reyes") }
        var received: String? = null

        transfer.pickText { received = it }

        assertEquals("Ana Cruz\nBen Reyes", received)
    }

    @Test
    fun aBackupIsSavedAndRemembered() {
        assertNull(transfer.lastBackupAt())
        assertTrue(transfer.backupOverdue(), "never backed up counts as overdue")

        chooser.toSave = File(folder, "backup.db")
        transfer.backup()

        assertTrue(File(folder, "backup.db").length() > 0)
        assertEquals(clock, transfer.lastBackupAt())
        assertFalse(transfer.backupOverdue())

        clock += 15L * 24 * 60 * 60 * 1000
        assertTrue(transfer.backupOverdue(), "overdue after two weeks")
    }

    @Test
    fun chosenBackupIsHandedToTheWindowToRestore() {
        chooser.toOpen = File(folder, "backup.db")
        transfer.restore()
        assertEquals(File(folder, "backup.db"), restoredFile)

        restoredFile = null
        chooser.toOpen = null
        transfer.restore()
        assertNull(restoredFile, "cancelling does nothing")
    }

    @Test
    fun undoIsOnlyOfferedOnceARestoreHasKeptTheOldData() {
        assertFalse(transfer.canUndoRestore())
        transfer.beforeRestoreFile.writeText("kept")
        assertTrue(transfer.canUndoRestore())

        transfer.undoRestore()
        assertTrue(undoRequested)
    }

    @Test
    fun theRestoreNoteUsesTheSameWordingAsThePhone() {
        assertEquals("Restored 1 subject, 2 students and 1 score", restoreNotice(RestoreResult.Restored(1, 2, 1)))
        assertEquals("That isn't an OpticBubbles backup.", restoreNotice(RestoreResult.Rejected("That isn't an OpticBubbles backup.")))
    }
}
