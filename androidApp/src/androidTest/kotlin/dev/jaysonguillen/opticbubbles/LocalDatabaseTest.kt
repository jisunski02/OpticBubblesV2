package dev.jaysonguillen.opticbubbles

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jaysonguillen.opticbubbles.data.LocalDatabase
import dev.jaysonguillen.opticbubbles.data.RestoreResult
import dev.jaysonguillen.opticbubbles.db.OpticBubblesDb
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Backups must hold everything, restore must bring it back, and a bad file must change nothing. Uses its own database names. */
@RunWith(AndroidJUnit4::class)
class LocalDatabaseTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val names = listOf("lt-a.db", "lt-b.db")
    private val files = listOf("lt-backup.db", "lt-garbage.db", "lt-newer.db", "lt-foreign.db").map { File(ctx.cacheDir, it) } + File(ctx.filesDir, "lt-safety.db")

    @After fun clean() { names.forEach { ctx.deleteDatabase(it) }; files.forEach { it.delete() } }

    private fun fresh(name: String): LocalDatabase { ctx.deleteDatabase(name); return LocalDatabase(ctx, name) }

    private fun filled(db: LocalDatabase) = runBlocking {
        val repo = db.repository
        val subject = repo.addSubject("Math")
        val klass = repo.addClass(subject, "7-A")
        val ana = repo.addStudent(klass, "Ana Cruz")
        val key = repo.key(repo.addKey(subject, "Quiz 1", SheetSpec(20, 4), "ABCD".repeat(5))).first()!!
        repo.saveResult(klass, ana, key, "ABCD".repeat(5), image = ByteArray(3000) { 1 }, nameImage = ByteArray(500) { 2 }, scanNo = 1)
        repo.saveResult(klass, null, key, "A".repeat(20), nameImage = ByteArray(500) { 3 }, scanNo = 2)   // an unassigned sheet
    }

    @Test fun aBackupHoldsEverythingAndKeepsItsVersion() {
        val a = fresh("lt-a.db"); filled(a)
        val backup = File(ctx.cacheDir, "lt-backup.db")
        a.backupTo(backup)
        assertTrue(backup.length() > 0)
        SQLiteDatabase.openDatabase(backup.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            assertEquals("the copy must carry the schema version", OpticBubblesDb.Schema.version.toInt(), db.version)
            fun count(t: String) = db.rawQuery("SELECT COUNT(*) FROM $t", null).use { it.moveToFirst(); it.getInt(0) }
            assertEquals(1, count("subject")); assertEquals(1, count("student")); assertEquals(1, count("answerKey")); assertEquals(2, count("scanResult"))
            assertEquals(1, db.rawQuery("SELECT COUNT(*) FROM scanResult WHERE image IS NOT NULL AND nameImage IS NOT NULL", null).use { it.moveToFirst(); it.getInt(0) })
        }
    }

    @Test fun restoringReplacesEverythingAndKeepsACopyOfWhatWasThere() = runBlocking {
        val a = fresh("lt-a.db"); filled(a)
        val backup = File(ctx.cacheDir, "lt-backup.db"); a.backupTo(backup)

        val b = fresh("lt-b.db")
        b.repository.addSubject("Something else")
        val safety = File(ctx.filesDir, "lt-safety.db")
        val result = b.restoreFrom(backup, safety)

        assertEquals(RestoreResult.Restored(subjects = 1, students = 1, scores = 2), result)
        val repo = b.repository
        assertEquals(listOf("Math"), repo.subjects().first().map { it.name })
        val subject = repo.subjects().first().single().id
        val klass = repo.classes(subject).first().single().id
        val results = repo.results(klass).first()
        assertEquals(2, results.size)
        assertTrue(results.any { it.studentName == "Ana Cruz" && it.hasImage && it.hasNameImage })
        assertTrue(results.any { !it.isAssigned && it.hasNameImage })
        assertTrue(repo.nameImage(results.first { !it.isAssigned }.id)!!.contentEquals(ByteArray(500) { 3 }))

        // what b held before is kept, so a wrong restore can be undone
        assertTrue(safety.exists())
        SQLiteDatabase.openDatabase(safety.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            assertEquals("Something else", db.rawQuery("SELECT name FROM subject", null).use { it.moveToFirst(); it.getString(0) })
        }
        // and the restored database is live: it can be written to
        repo.addStudent(klass, "Ben")
        assertEquals(2, repo.students(klass).first().size)
    }

    @Test fun badFilesAreRejectedAndNothingChanges() = runBlocking {
        val b = fresh("lt-b.db"); b.repository.addSubject("Keep me")
        val safety = File(ctx.filesDir, "lt-safety.db")

        val garbage = File(ctx.cacheDir, "lt-garbage.db").apply { writeText("this is not a database at all") }
        assertTrue(b.restoreFrom(garbage, safety) is RestoreResult.Rejected)

        val foreign = File(ctx.cacheDir, "lt-foreign.db").also { f ->
            SQLiteDatabase.openOrCreateDatabase(f, null).use { it.execSQL("CREATE TABLE recipes (id INTEGER)"); it.version = 3 }
        }
        val foreignResult = b.restoreFrom(foreign, safety)
        assertTrue("a database from some other app is not a backup", foreignResult is RestoreResult.Rejected)

        val newer = File(ctx.cacheDir, "lt-newer.db").also { f ->
            SQLiteDatabase.openOrCreateDatabase(f, null).use { db ->
                for (t in listOf("subject", "student", "answerKey", "scanResult")) db.execSQL("CREATE TABLE $t (id INTEGER)")
                db.version = 99
            }
        }
        val newerResult = b.restoreFrom(newer, safety) as RestoreResult.Rejected
        assertTrue(newerResult.reason, newerResult.reason.contains("newer"))

        assertEquals("a rejected file must leave everything as it was", listOf("Keep me"), b.repository.subjects().first().map { it.name })
        assertTrue("no safety copy is made for a rejected file", !safety.exists())
        assertNotNull(b.repository)
    }
}
