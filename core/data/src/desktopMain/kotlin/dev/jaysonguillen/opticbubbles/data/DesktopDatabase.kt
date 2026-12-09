package dev.jaysonguillen.opticbubbles.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.jaysonguillen.opticbubbles.db.OpticBubblesDb
import java.io.File
import java.sql.DriverManager
import java.util.Properties

/**
 * The app's database on a desktop computer. It can write a copy of everything out ([backupTo]) and replace everything
 * with a backup ([restoreFrom]); after a restore, use the new [repository] and drop the old one.
 *
 * A restore never deletes or overwrites the database in use. The SQLite driver keeps one open connection per thread and
 * only closes the calling thread's own, and Windows won't delete a file while any connection has it open. So a restore
 * copies the backup to a new file, opens that, and records it as the current database; the old file is cleaned up the
 * next time the app starts, when nothing has it open.
 *
 * [file] is where the database starts; after restores the current database is a sibling file with a numbered name.
 */
class DesktopLocalDatabase(private val startFile: File = defaultFile()) {
    private var file: File = startFile

    /** The folder the app keeps its database and related files in. */
    val folder: File = startFile.absoluteFile.parentFile

    /**
     * Where the open database and its numbered replacements live: [folder] itself before anyone signs in, and a separate `accounts` folder for
     * signed-in accounts, so the cleanup of one database's old copies can never touch another's files.
     */
    private var directory: File = folder
    private var baseName = file.nameWithoutExtension
    private var pointer = File(directory, "$baseName.current")

    /** Whose data is open: null before anyone signs in, otherwise the account's [databaseKey]. */
    var account: String? = null
        private set

    /** The database file in use right now. */
    var currentFile: File = readPointer()
        private set

    private var driver: JdbcSqliteDriver = open(currentFile)
    var repository: Repository = Repository(openDatabase(driver), now = System::currentTimeMillis)
        private set

    init {
        removeOldDatabases()
    }

    /**
     * Switches to [accountKey]'s own database (made on first use), or back to the one used before anyone signs in when it is null. Each account
     * has a separate file, so what one person has on this computer is never shown to another. The previous database is closed.
     */
    fun useAccount(accountKey: String?) {
        if (accountKey == account) return
        runCatching { driver.close() }
        account = accountKey
        directory = if (accountKey == null) folder else File(folder, "accounts")
        file = if (accountKey == null) startFile else File(directory, "$accountKey.db")
        baseName = file.nameWithoutExtension
        pointer = File(directory, "$baseName.current")
        currentFile = readPointer()
        driver = open(currentFile)
        repository = Repository(openDatabase(driver), now = System::currentTimeMillis)
        removeOldDatabases()
    }

    private fun readPointer(): File {
        val named = runCatching { pointer.readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { File(directory, it) }
        return if (named != null && named.exists()) named else file
    }

    private fun open(target: File): JdbcSqliteDriver {
        target.absoluteFile.parentFile.mkdirs()
        // Foreign keys are a per-connection setting, and the driver opens one connection per thread.
        val properties = Properties().apply { setProperty("foreign_keys", "true") }
        return JdbcSqliteDriver("jdbc:sqlite:${target.absolutePath}", properties, OpticBubblesDb.Schema)
    }

    /** Writes a consistent copy of the whole database to [target]. */
    fun backupTo(target: File) {
        target.parentFile?.mkdirs()
        target.delete()
        val done = runCatching { driver.execute(null, "VACUUM INTO '${target.absolutePath.replace("'", "''")}'", 0) }.isSuccess && target.length() > 0
        if (!done) {
            target.delete()
            currentFile.copyTo(target, overwrite = true)
        }
    }

    /**
     * Replaces everything with the database in [source], if it is a real backup from this app (or an older version of it,
     * which is upgraded on opening). A copy of what was here is kept at [safetyCopy] first. Nothing in use is touched until
     * the new database has opened, so a file that turns out not to open leaves everything as it was.
     */
    fun restoreFrom(source: File, safetyCopy: File): RestoreResult {
        val counts = inspect(source)
        if (counts is RestoreResult.Rejected) return counts

        backupTo(safetyCopy)
        val incoming = File(directory, "$baseName-${System.currentTimeMillis()}.db")
        return try {
            source.copyTo(incoming, overwrite = true)
            val reopened = open(incoming)
            val rebuilt = Repository(openDatabase(reopened), now = System::currentTimeMillis)
            pointer.writeText(incoming.name)
            runCatching { driver.close() }
            driver = reopened
            repository = rebuilt
            currentFile = incoming
            counts
        } catch (e: Exception) {
            deleteDatabaseFiles(incoming)
            RestoreResult.Rejected("That file couldn't be opened, so nothing was changed.")
        }
    }

    private fun deleteDatabaseFiles(target: File) {
        for (suffix in listOf("", "-journal", "-wal", "-shm")) File(target.path + suffix).delete()
    }

    /** Deletes databases a restore has replaced. Skipped quietly for any that are still locked. */
    private fun removeOldDatabases() {
        val stale = directory.listFiles { candidate ->
            val name = candidate.name
            name != currentFile.name && (name == "$baseName.db" || (name.startsWith("$baseName-") && ".db" in name))
        } ?: return
        for (old in stale) runCatching { old.delete() }
    }

    /** Checks [candidate] is a sound OpticBubbles database no newer than this app, and counts what is in it. */
    internal fun inspect(candidate: File): RestoreResult = try {
        DriverManager.getConnection("jdbc:sqlite:${candidate.absolutePath}").use { connection ->
            fun <T> query(sql: String, read: (java.sql.ResultSet) -> T): T =
                connection.createStatement().use { statement -> statement.executeQuery(sql).use { read(it.also { rows -> rows.next() }) } }

            val version = query("PRAGMA user_version") { it.getInt(1) }
            val tables = connection.createStatement().use { statement ->
                statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'").use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
            }
            when {
                version < 1 || !tables.containsAll(listOf("subject", "student", "answerKey", "scanResult")) ->
                    RestoreResult.Rejected("That isn't an OpticBubbles backup.")
                version > OpticBubblesDb.Schema.version ->
                    RestoreResult.Rejected("That backup was made by a newer version of the app. Update the app first.")
                query("PRAGMA integrity_check") { it.getString(1) } != "ok" ->
                    RestoreResult.Rejected("That backup file is damaged.")
                else -> {
                    fun count(table: String) = query("SELECT COUNT(*) FROM $table") { it.getInt(1) }
                    RestoreResult.Restored(count("subject"), count("student"), count("scanResult"))
                }
            }
        }
    } catch (e: Exception) {
        RestoreResult.Rejected("That isn't an OpticBubbles backup.")
    }

    companion object {
        /**
         * The folder the desktop app keeps everything in: `OPTICBUBBLES_HOME` if set (so several copies can run side by side, each with its own
         * records and sign-in), otherwise `%APPDATA%\OpticBubbles` on Windows and `~/.opticbubbles` elsewhere.
         */
        fun appFolder(): File {
            System.getenv("OPTICBUBBLES_HOME")?.takeIf { it.isNotBlank() }?.let { return File(it) }
            val appData = System.getenv("APPDATA")
            return if (appData != null) File(appData, "OpticBubbles") else File(System.getProperty("user.home"), ".opticbubbles")
        }

        /** Where the database lives: the user's application-data folder on Windows, a hidden folder in the home directory elsewhere. */
        fun defaultFile(): File {
            return File(appFolder(), "opticbubbles.db")
        }
    }
}
