package dev.jaysonguillen.opticbubbles.desktop

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.jaysonguillen.opticbubbles.App
import dev.jaysonguillen.opticbubbles.data.DesktopLocalDatabase
import dev.jaysonguillen.opticbubbles.di.platformModule
import dev.jaysonguillen.opticbubbles.scan.DesktopScannerScreen
import dev.jaysonguillen.opticbubbles.ui.NoDataTransfer
import org.koin.compose.KoinApplication

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "OpticBubbles",
        state = rememberWindowState(size = DpSize(1100.dp, 780.dp)),
    ) {
        val database = remember { DesktopLocalDatabase() }
        KoinApplication(application = {
            modules(
                platformModule(
                    repository = { database.repository },
                    // Not wired up on desktop yet; each of these is replaced by a real implementation in turn.
                    exporter = { _, _, _ -> },
                    previewer = { _, _ -> emptyList() },
                    scanner = { request -> DesktopScannerScreen(request) },
                    annotator = { _, _, _, _ -> null },
                    transfer = NoDataTransfer,
                ),
            )
        }) {
            App()
        }
    }
}
