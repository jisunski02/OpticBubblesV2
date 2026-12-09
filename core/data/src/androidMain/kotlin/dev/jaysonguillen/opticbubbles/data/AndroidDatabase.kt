package dev.jaysonguillen.opticbubbles.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import dev.jaysonguillen.opticbubbles.db.OpticBubblesDb
import java.io.File

/**
 * The app's database on this phone. It can write a copy of everything out ([backupTo]) and replace everything with a
 * backup ([restoreFrom]); after a restore, use the new [repository] and drop the old one.
 */
class LocalDatabase(private val context: Context, private val baseName: String = "opticbubbles.db") {
    private var name: String = baseName

    /** Whose data is open: null before anyone signs in, otherwise the account's database key. */
    var account: String? = null
        private set

    private var driver: AndroidSqliteDriver = open()
    var repository: Repository = Repository(openDatabase(driver), now = System::currentTimeMillis)
        private set

    private fun open() = AndroidSqliteDriver(OpticBubblesDb.Schema, context.applicationContext, name)

    private val file: File get() = context.getDatabasePath(name)

    /**
     * Writes a consistent copy of the whole database to [target]. SQLite's VACUUM INTO gives one single file even if the
     * database is mid-write; older Android versions fall back to copying the file.
     */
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

    /**
     * Switches to [accountKey]'s own database (made on first use), or back to the one used before anyone signs in when it is null, so what one
     * person has on this phone is never shown to another. The previous database is closed.
     */
    fun useAccount(accountKey: String?) {
        if (accountKey == account) return
        driver.close()
        account = accountKey
        name = if (accountKey == null) baseName else baseName.removeSuffix(".db") + "-$accountKey.db"
        reopen()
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
        SQLiteDatabase.openDatabase(candidate.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
            when {
                db.version < 1 || !tables.containsAll(listOf("subject", "student", "answerKey", "scanResult")) ->
                    RestoreResult.Rejected("That isn't an OpticBubbles backup.")
                db.version > OpticBubblesDb.Schema.version ->
                    RestoreResult.Rejected("That backup was made by a newer version of the app. Update the app first.")
                db.rawQuery("PRAGMA integrity_check", null).use { it.moveToFirst() && it.getString(0) != "ok" } ->
                    RestoreResult.Rejected("That backup file is damaged.")
                else -> {
                    fun count(table: String) = db.rawQuery("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst(); it.getInt(0) }
                    RestoreResult.Restored(count("subject"), count("student"), count("scanResult"))
                }
            }
        }
    } catch (e: Exception) {
        RestoreResult.Rejected("That isn't an OpticBubbles backup.")
    }
}
