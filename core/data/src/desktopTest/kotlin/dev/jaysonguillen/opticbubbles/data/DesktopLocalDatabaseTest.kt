package dev.jaysonguillen.opticbubbles.data

import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DesktopLocalDatabaseTest {
    private val folder: File = Files.createTempDirectory("opticbubbles-test").toFile()

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun open(name: String) = DesktopLocalDatabase(File(folder, name))

    @Test
    fun dataSurvivesClosingAndReopening() = runBlocking {
        val first = open("a.db")
        first.repository.addSubject("Math")
        val second = open("a.db")
        assertEquals(listOf("Math"), second.repository.subjects().first().map { it.name })
    }

    @Test
    fun everyAccountHasItsOwnDatabaseAndNoOneSeesAnothersData() = runBlocking {
        val database = open("opticbubbles.db")
        database.repository.addSubject("Made before anyone signed in")

        database.useAccount("S1-U1")
        assertEquals(emptyList(), database.repository.subjects().first().map { it.name }, "a signed-in account starts with nothing of the unsigned data")
        database.repository.addSubject("Ana's subject")

        database.useAccount("S1-U2")
        assertEquals(emptyList(), database.repository.subjects().first().map { it.name }, "a second account sees nothing of the first")
        database.repository.addSubject("Ben's subject")

        database.useAccount("S1-U1")
        assertEquals(listOf("Ana's subject"), database.repository.subjects().first().map { it.name }, "coming back finds the account's own data")
        database.useAccount(null)
        assertEquals(listOf("Made before anyone signed in"), database.repository.subjects().first().map { it.name }, "and the unsigned data is untouched")
        assertEquals(setOf("opticbubbles.db"), folder.listFiles()!!.map { it.name }.filter { it.endsWith(".db") }.toSet())
        assertEquals(setOf("S1-U1.db", "S1-U2.db"), File(folder, "accounts").listFiles()!!.map { it.name }.filter { it.endsWith(".db") }.toSet(), "the accounts' files are kept apart")
    }

    @Test
    fun startingTheAppAgainNeverDeletesAnAccountsDatabase() = runBlocking {
        val first = open("opticbubbles.db")
        first.useAccount("S1-U1")
        first.repository.addSubject("Ana's subject")

        // The next start opens the unsigned database first, which tidies its own old copies, then the account's.
        val second = open("opticbubbles.db")
        second.useAccount("S1-U1")
        assertEquals(listOf("Ana's subject"), second.repository.subjects().first().map { it.name })
    }

    @Test
    fun anAccountCanBeRestoredFromABackupWithoutTouchingTheOthers() = runBlocking {
        val database = open("opticbubbles.db")
        database.useAccount("S1-U1")
        database.repository.addSubject("Original")
        val backup = File(folder, "backup.db")
        database.backupTo(backup)
        database.repository.addSubject("Added later")
        database.useAccount("S1-U2")
        database.repository.addSubject("Someone else's")

        database.useAccount("S1-U1")
        assertTrue(database.restoreFrom(backup, File(folder, "safety.db")) is RestoreResult.Restored)
        assertEquals(listOf("Original"), database.repository.subjects().first().map { it.name })
        database.useAccount("S1-U2")
        assertEquals(listOf("Someone else's"), database.repository.subjects().first().map { it.name })
    }

    @Test
    fun choosingTheAccountThatIsAlreadyOpenChangesNothing() = runBlocking {
        val database = open("opticbubbles.db")
        database.useAccount("S1-U1")
        val repository = database.repository
        database.useAccount("S1-U1")
        assertTrue(repository === database.repository)
    }

    @Test
    fun deletingASubjectCascadesEvenWhenDeletedFromAnotherThread() = runBlocking {
        val database = open("b.db")
        val subject = database.repository.addSubject("Science")
        database.repository.addKey(subject, "Quiz", SheetSpec(20, 4))
        assertEquals(1, database.repository.keys(subject).first().size)

        // The driver opens one connection per thread, so foreign keys have to be on for every one of them.
        var failure: Throwable? = null
        thread { try { runBlocking { database.repository.deleteSubject(subject) } } catch (e: Throwable) { failure = e } }.join()
        failure?.let { throw it }

        assertEquals(0, database.repository.keys(subject).first().size, "the key goes with its subject")
    }

    @Test
    fun backupThenRestoreBringsBackWhatWasThere() = runBlocking {
        val database = open("c.db")
        database.repository.addSubject("Kept")
        val backup = File(folder, "backup.db")
        database.backupTo(backup)

        database.repository.addSubject("Added later")
        val result = database.restoreFrom(backup, File(folder, "before-restore.db"))

        assertIs<RestoreResult.Restored>(result)
        assertEquals(1, result.subjects)
        assertEquals(listOf("Kept"), database.repository.subjects().first().map { it.name })
        assertTrue(File(folder, "before-restore.db").length() > 0, "a safety copy of what was there is kept")
    }

    @Test
    fun aFileThatIsNotABackupIsRejectedAndNothingChanges() = runBlocking {
        val database = open("d.db")
        database.repository.addSubject("Keep me")
        val notADatabase = File(folder, "nope.db").apply { writeText("this is not a database at all") }

        val result = database.restoreFrom(notADatabase, File(folder, "safety.db"))

        assertIs<RestoreResult.Rejected>(result)
        assertEquals(listOf("Keep me"), database.repository.subjects().first().map { it.name })
    }

    @Test
    fun aThreadThatReadTheOldDatabaseSeesTheRestoredOneAfterwards() = runBlocking {
        val database = open("e.db")
        database.repository.addSubject("Kept")
        val backup = File(folder, "backup-e.db")
        database.backupTo(backup)
        database.repository.addSubject("Added later")

        // A background thread reads first, so it holds a connection to the database that is about to be replaced.
        val before = withContext(Dispatchers.Default) { database.repository.subjects().first().map { it.name } }
        assertEquals(listOf("Added later", "Kept").sorted(), before.sorted())

        database.restoreFrom(backup, File(folder, "safety-e.db"))

        val after = withContext(Dispatchers.Default) { database.repository.subjects().first().map { it.name } }
        assertEquals(listOf("Kept"), after)
    }

    @Test
    fun aRestoreNeverTouchesTheDatabaseInUseAndTheNextStartOpensTheRestoredOne() = runBlocking {
        val original = File(folder, "f.db")
        val database = DesktopLocalDatabase(original)
        database.repository.addSubject("Kept")
        val backup = File(folder, "backup-f.db")
        database.backupTo(backup)
        database.repository.addSubject("Added later")
        val oldFile = database.currentFile
        val oldBytes = oldFile.readBytes()

        database.restoreFrom(backup, File(folder, "safety-f.db"))

        assertTrue(database.currentFile != oldFile, "the restored data is in a new file")
        assertTrue(oldFile.exists() && oldFile.readBytes().contentEquals(oldBytes), "the old file is left exactly as it was")

        // The app starts again: it opens the restored database and clears away the one it replaced.
        val restarted = DesktopLocalDatabase(original)
        assertEquals(database.currentFile, restarted.currentFile)
        assertEquals(listOf("Kept"), restarted.repository.subjects().first().map { it.name })
        assertTrue(!oldFile.exists(), "the replaced database is cleaned up on the next start")
    }

    @Test
    fun restoringTwiceInARowWorksAndEachStartKeepsOnlyTheLatest() = runBlocking {
        val original = File(folder, "g.db")
        val database = DesktopLocalDatabase(original)
        database.repository.addSubject("One")
        val first = File(folder, "backup-g1.db").also { database.backupTo(it) }
        database.repository.addSubject("Two")
        val second = File(folder, "backup-g2.db").also { database.backupTo(it) }

        database.restoreFrom(first, File(folder, "safety-g.db"))
        assertEquals(listOf("One"), database.repository.subjects().first().map { it.name })
        database.restoreFrom(second, File(folder, "safety-g.db"))
        assertEquals(listOf("One", "Two"), database.repository.subjects().first().map { it.name }.sorted())

        val restarted = DesktopLocalDatabase(original)
        assertEquals(listOf("One", "Two"), restarted.repository.subjects().first().map { it.name }.sorted())
        // Only the latest database is left; the backups and the safety copy are other files and stay.
        val remaining = folder.listFiles { file -> file.name.matches(Regex("g(-\\d+)?\\.db")) }!!.map { it.name }
        assertEquals(listOf(restarted.currentFile.name), remaining)
    }
}
