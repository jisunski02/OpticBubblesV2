package dev.jaysonguillen.opticbubbles.di

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.openDatabase
import dev.jaysonguillen.opticbubbles.db.OpticBubblesDb
import dev.jaysonguillen.opticbubbles.ui.DataTransfer
import dev.jaysonguillen.opticbubbles.ui.NoDataTransfer
import dev.jaysonguillen.opticbubbles.ui.ResultAnnotator
import dev.jaysonguillen.opticbubbles.ui.ScannerScreen
import dev.jaysonguillen.opticbubbles.ui.SheetExporter
import dev.jaysonguillen.opticbubbles.ui.SheetPreviewer
import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class PlatformModuleTest {
    private fun newRepository(): Repository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        OpticBubblesDb.Schema.create(driver)
        return Repository(openDatabase(driver), now = { 1000L })
    }

    private val exporter = SheetExporter { _, _, _ -> }
    private val previewer = SheetPreviewer { _, _, _ -> emptyList() }
    private val scanner: ScannerScreen = { }
    private val annotator = ResultAnnotator { _, _, _, _ -> ByteArray(0) }
    private val transfer: DataTransfer = NoDataTransfer
    private val session = SessionManager(MockEngine { respond("", HttpStatusCode.NotFound) }, InMemorySessionStore(), DeviceInfo("android", "Test", "1"))

    private fun koinWith(repository: () -> Repository) = koinApplication {
        modules(platformModule(repository, exporter, previewer, scanner, annotator, transfer, session))
    }.koin

    @Test
    fun everyPlatformPieceIsResolvedAsProvided() {
        val koin = koinWith(::newRepository)
        assertSame(exporter, koin.get<SheetExporter>())
        assertSame(previewer, koin.get<SheetPreviewer>())
        assertSame(scanner, koin.get<ScannerScreen>(ScannerQualifier))
        assertSame(annotator, koin.get<ResultAnnotator>())
        assertSame(transfer, koin.get<DataTransfer>())
        assertSame(session, koin.get<SessionManager>())
    }

    @Test
    fun repositoryIsReadAgainOnEveryInjectionSoARestoreIsPickedUp() {
        var reads = 0
        val koin = koinWith { reads++; newRepository() }
        assertEquals(0, reads, "nothing is read until something asks for the repository")
        val first = koin.get<Repository>()
        val second = koin.get<Repository>()
        assertEquals(2, reads)
        assertNotSame(first, second)
    }
}
