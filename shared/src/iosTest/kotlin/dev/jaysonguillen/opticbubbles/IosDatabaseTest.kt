@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.IosLocalDatabase
import dev.jaysonguillen.opticbubbles.data.RestoreResult
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Backups must hold everything, restore must bring it back, and a bad file must change nothing. */
class IosDatabaseTest {
    private val files = NSFileManager.defaultManager
    private val tmp = NSTemporaryDirectory()
    private val opened = ArrayList<IosLocalDatabase>()
    private val scratch = listOf("ios-backup.db", "ios-garbage.db", "ios-safety.db", "ios-newer.db").map { tmp + it }

    /** Old files are cleared before the database is opened, never under an open connection. */
    private fun open(name: String): IosLocalDatabase { wipe(name); return IosLocalDatabase(name).also { opened += it } }
    private fun wipe(name: String) { for (s in listOf("", "-journal", "-wal", "-shm")) files.removeItemAtPath(IosLocalDatabase.pathFor(name) + s, null) }

    @AfterTest fun clean() { listOf("ios-test-a.db", "ios-test-b.db", "ios-test-c.db").forEach(::wipe); scratch.forEach { files.removeItemAtPath(it, null) } }

    private suspend fun filled(db: IosLocalDatabase) {
        val repo = db.repository
        val subject = repo.addSubject("Math")
        val klass = repo.addClass(subject, "7-A")
        val ana = repo.addStudent(klass, "Ana Cruz")
        val key = repo.key(repo.addKey(subject, "Quiz 1", SheetSpec(20, 4), "ABCD".repeat(5))).first()!!
        repo.saveResult(klass, ana, key, "ABCD".repeat(5), image = ByteArray(3000) { 1 }, nameImage = ByteArray(500) { 2 }, scanNo = 1)
        repo.saveResult(klass, null, key, "A".repeat(20), nameImage = ByteArray(500) { 3 }, scanNo = 2)
    }

    @Test
    fun aBackupIsOneSqliteFileAndRestoringItBringsEverythingBack() = runTest {
        val a = open("ios-test-a.db")
        filled(a)
        val backup = scratch[0]
        a.backupTo(backup)
        val bytes = assertNotNullBytes(backup)
        assertEquals("SQLite format 3", bytes.take(15).map { it.toInt().toChar() }.joinToString(""))

        val b = open("ios-test-b.db")
        b.repository.addSubject("Something else")
        val result = b.restoreFrom(backup, scratch[2])

        assertEquals(RestoreResult.Restored(subjects = 1, students = 1, scores = 2), result)
        val repo = b.repository
        val subject = repo.subjects().first().single()
        val klass = repo.classes(subject.id).first().single()
        assertEquals("Math" to "7-A", subject.name to klass.name)
        val results = repo.results(klass.id).first()
        assertEquals(2, results.size)
        assertTrue(results.any { it.studentName == "Ana Cruz" && it.hasImage && it.hasNameImage })
        assertTrue(results.any { !it.isAssigned && it.hasNameImage })
        assertTrue(repo.nameImage(results.first { !it.isAssigned }.id)!!.contentEquals(ByteArray(500) { 3 }))

        // what b held before is kept, so a wrong restore can be undone, and the restored database is live
        assertTrue(files.fileExistsAtPath(scratch[2]))
        repo.addStudent(klass.id, "Ben")
        assertEquals(2, repo.students(klass.id).first().size)
    }

    @Test
    fun badFilesAreRejectedAndNothingChanges() = runTest {
        val b = open("ios-test-c.db")
        b.repository.addSubject("Keep me")

        writeFile("this is not a database at all".encodeToByteArray(), NSURL.fileURLWithPath(scratch[1]))
        assertTrue(b.restoreFrom(scratch[1], scratch[2]) is RestoreResult.Rejected)

        // a real SQLite header claiming a far newer schema version
        val header = ByteArray(4096)
        "SQLite format 3".encodeToByteArray().copyInto(header)
        header[63] = 99
        writeFile(header, NSURL.fileURLWithPath(scratch[3]))
        val newer = b.restoreFrom(scratch[3], scratch[2]) as RestoreResult.Rejected
        assertTrue(newer.reason.contains("newer"), newer.reason)

        assertEquals(listOf("Keep me"), b.repository.subjects().first().map { it.name })
        assertTrue(!files.fileExistsAtPath(scratch[2]), "no safety copy is made for a rejected file")
    }

    private fun assertNotNullBytes(path: String): ByteArray = readFile(NSURL.fileURLWithPath(path)) ?: error("no file at $path")
}
