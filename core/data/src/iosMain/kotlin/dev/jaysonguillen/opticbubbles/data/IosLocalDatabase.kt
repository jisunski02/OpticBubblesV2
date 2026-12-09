@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import dev.jaysonguillen.opticbubbles.db.OpticBubblesDb
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.timeIntervalSince1970
import platform.posix.memcpy

private fun readFile(url: NSURL): ByteArray? {
    val data = NSData.dataWithContentsOfURL(url) ?: return null
    val bytes = ByteArray(data.length.toInt())
    if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
    return bytes
}

/**
 * The app's database on this phone. It can write a copy of everything out ([backupTo]) and replace everything with a
 * backup ([restoreFrom]); after a restore, use the new [repository] and drop the old one.
 */
class IosLocalDatabase(private val baseName: String = "opticbubbles.db") {
    private var name: String = baseName

    /** Whose data is open: null before anyone signs in, otherwise the account's database key. */
    var account: String? = null
        private set

    private var driver: NativeSqliteDriver = open()
    var repository: Repository = makeRepository()
        private set

    private fun open() = NativeSqliteDriver(OpticBubblesDb.Schema, name)

    private fun makeRepository() = Repository(openDatabase(driver), now = { (NSDate().timeIntervalSince1970 * 1000).toLong() })

    private val files = NSFileManager.defaultManager

    /** Where the database file lives (the database driver keeps it under the app's Application Support folder). */
    val path: String get() = pathFor(name)

    companion object {
        fun pathFor(name: String): String {
            val support = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String
            return "$support/databases/$name"
        }
    }

    /** Writes a consistent copy of the whole database to [target]; SQLite's VACUUM INTO gives one single file. */
    fun backupTo(target: String) {
        files.removeItemAtPath(target, null)
        driver.execute(null, "VACUUM INTO '${target.replace("'", "''")}'", 0)
    }

    /**
     * Replaces everything with the database in [source], if it is a real backup from this app (or an older version of it,
     * which is upgraded on opening). A copy of what was here is kept at [safetyCopy] first, and put back if the new one
     * can't be opened.
     */
    fun restoreFrom(source: String, safetyCopy: String): RestoreResult {
        check(source)?.let { return RestoreResult.Rejected(it) }

        backupTo(safetyCopy)
        driver.close()
        deleteDatabaseFiles()
        files.copyItemAtPath(source, path, null)
        return try {
            reopen()
            val counts = counts()
            RestoreResult.Restored(counts.first, counts.second, counts.third)
        } catch (e: Throwable) {
            runCatching { driver.close() }
            deleteDatabaseFiles()
            files.copyItemAtPath(safetyCopy, path, null)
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
        repository = makeRepository()
    }

    private fun deleteDatabaseFiles() {
        for (suffix in listOf("", "-journal", "-wal", "-shm")) files.removeItemAtPath(path + suffix, null)
    }

    /** Subjects, students and scores in the database now open, which also proves it can be read. */
    private fun counts(): Triple<Int, Int, Int> {
        val db = OpticBubblesDb(driver)
        val rows = db.schemaQueries.selectSubjectSummaries().executeAsList()
        val ok = driver.executeQuery(null, "PRAGMA integrity_check", { c -> QueryResult.Value(c.next().value && c.getString(0) == "ok") }, 0).value
        check(ok) { "integrity check failed" }
        return Triple(rows.size, rows.sumOf { it.students }.toInt(), rows.sumOf { it.scans }.toInt())
    }

    /** Null if [candidate] looks like an OpticBubbles backup no newer than this app, otherwise what is wrong with it. */
    private fun check(candidate: String): String? {
        val bytes = readFile(platform.Foundation.NSURL.fileURLWithPath(candidate)) ?: return "That file couldn't be read."
        val magic = "SQLite format 3"
        if (bytes.size < 100 || magic.indices.any { bytes[it].toInt().toChar() != magic[it] }) return "That isn't an OpticBubbles backup."
        val version = ((bytes[60].toInt() and 0xFF) shl 24) or ((bytes[61].toInt() and 0xFF) shl 16) or ((bytes[62].toInt() and 0xFF) shl 8) or (bytes[63].toInt() and 0xFF)
        return when {
            version < 1 -> "That isn't an OpticBubbles backup."
            version > OpticBubblesDb.Schema.version -> "That backup was made by a newer version of the app. Update the app first."
            else -> null
        }
    }
}
