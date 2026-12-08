package dev.jaysonguillen.opticbubbles.data

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import dev.jaysonguillen.opticbubbles.db.OpticBubblesDb
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

fun createRepository(): Repository {
    val driver = NativeSqliteDriver(OpticBubblesDb.Schema, "opticbubbles.db")
    return Repository(openDatabase(driver), now = { (NSDate().timeIntervalSince1970 * 1000).toLong() })
}
