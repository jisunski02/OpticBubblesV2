package dev.jaysonguillen.opticbubbles.di

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.data.DesktopLocalDatabase
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.ui.NoDataTransfer
import dev.jaysonguillen.opticbubbles.ui.SheetExporter
import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertSame

/** The app is rebuilt after a backup restore, and each build has to see the database it was given, never an earlier one's. */
@OptIn(ExperimentalTestApi::class)
class AppKoinTest {
    private fun newDatabase() = DesktopLocalDatabase(File(Files.createTempDirectory("opticbubbles-koin").toFile().also { folder ->
        Runtime.getRuntime().addShutdownHook(Thread { folder.deleteRecursively() })
    }, "k.db"))

    @Test
    fun everyBuildOfTheAppGetsItsOwnRepositoryAndPlatformPieces() {
        repeat(3) { round ->
            val database = newDatabase()
            val exporter = SheetExporter { _, _, _ -> }
            val session = SessionManager(MockEngine { respond("", HttpStatusCode.NotFound) }, InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"))
            runComposeUiTest {
                setContent {
                    AppKoin(platformModule({ database.repository }, exporter, { _, _, _ -> emptyList() }, { }, { _, _, _, _ -> null }, NoDataTransfer, session)) {
                        assertSame(database.repository, appInject<Repository>(), "round $round: the repository")
                        assertSame(exporter, appInject<SheetExporter>(), "round $round: the exporter")
                        assertSame(session, appInject<SessionManager>(), "round $round: the sign-in")
                    }
                }
                waitForIdle()
            }
        }
    }
}
