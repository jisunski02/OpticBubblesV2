package dev.jaysonguillen.opticbubbles.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.jaysonguillen.opticbubbles.db.OpticBubblesDb
import java.io.File
import java.sql.DriverManager
import java.util.Properties

/**
 * The app's database on a desktop computer. It can write a copy of everything out ([backupTo]) and replace everything
 * with a backup ([restoreFrom]); after a restore, use the new [repository] and drop the old one.
 */
class DesktopLocalDatabase(val file: File = defaultFile()) {
    private var driver: JdbcSqliteDriver = open()
    var repository: Repository = Repository(openDatabase(driver), now = System::currentTimeMillis)
        private set

    private fun open(): JdbcSqliteDriver {
        file.parentFile?.mkdirs()
        // Foreign keys are a per-connection setting, and the driver opens one connection per thread.
        val properties = Properties().apply { setProperty("foreign_keys", "true") }
        return JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}", properties, OpticBubblesDb.Schema)
    }

    /** Writes a consistent copy of the whole database to [target]. */
    fun backupTo(target: File) {
        target.parentFile?.mkdirs()
        target.delete()
        val done = runCatching { driver.execute(null, "VACUUM INTO '${target.absolutePath.replace("'", "''")}'", 0) }.isSuccess && target.length() > 0
        if (!done) {
            target.delete()
            file.copyTo(target, overwrite = true)
        }
    }

    /**
     * Replaces everything with the database in [source], if it is a real backup from this app (or an older version of it,
     * which is upgraded on opening). A copy of what was here is kept at [safetyCopy] first, and put back if the new one
     * can't be opened.
     */
    fun restoreFrom(source: File, safetyCopy: File): RestoreResult {
        val counts = inspect(source)
        if (counts is RestoreResult.Rejected) return counts

        backupTo(safetyCopy)
        driver.close()
        deleteDatabaseFiles()
        source.copyTo(file, overwrite = true)
        return try {
            reopen()
            counts
        } catch (e: Exception) {
            deleteDatabaseFiles()
            safetyCopy.copyTo(file, overwrite = true)
            reopen()
            RestoreResult.Rejected("That file couldn't be opened, so nothing was changed.")
        }
    }

    private fun reopen() {
        driver = open()
        repository = Repository(openDatabase(driver), now = System::currentTimeMillis)
    }

    private fun deleteDatabaseFiles() {
        for (suffix in listOf("", "-journal", "-wal", "-shm")) File(file.path + suffix).delete()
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
        /** Where the database lives: the user's application-data folder on Windows, a hidden folder in the home directory elsewhere. */
        fun defaultFile(): File {
            val appData = System.getenv("APPDATA")
            val folder = if (appData != null) File(appData, "OpticBubbles") else File(System.getProperty("user.home"), ".opticbubbles")
            return File(folder, "opticbubbles.db")
        }
    }
}
