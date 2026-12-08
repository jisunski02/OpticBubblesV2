package dev.jaysonguillen.opticbubbles.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.jaysonguillen.opticbubbles.App
import dev.jaysonguillen.opticbubbles.data.DesktopLocalDatabase
import dev.jaysonguillen.opticbubbles.di.platformModule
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
                    scanner = { request ->
                        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Scanning from a photo file is coming to the desktop app.")
                            Button(onClick = request.onClose) { Text("Back") }
                        }
                    },
                    annotator = { _, _, _, _ -> null },
                    transfer = NoDataTransfer,
                ),
            )
        }) {
            App()
        }
    }
}
