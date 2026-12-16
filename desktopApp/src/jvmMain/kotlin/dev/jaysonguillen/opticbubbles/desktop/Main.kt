package dev.jaysonguillen.opticbubbles.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import dev.jaysonguillen.opticbubbles.ui.LocalSignInPrefill
import dev.jaysonguillen.opticbubbles.ui.SignInPrefill
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.jaysonguillen.opticbubbles.App
import dev.jaysonguillen.opticbubbles.DesktopDataTransfer
import dev.jaysonguillen.opticbubbles.data.DesktopLocalDatabase
import dev.jaysonguillen.opticbubbles.di.AppKoin
import dev.jaysonguillen.opticbubbles.di.platformModule
import dev.jaysonguillen.opticbubbles.scan.DesktopResultAnnotator
import dev.jaysonguillen.opticbubbles.scan.DesktopScannerScreen
import dev.jaysonguillen.opticbubbles.ui.DesktopFiles
import dev.jaysonguillen.opticbubbles.ui.LocalScanFromFiles
import dev.jaysonguillen.opticbubbles.ui.LocalFacultyQuestionnairePicturePicker
import dev.jaysonguillen.opticbubbles.ui.FacultyQuestionnairePicture
import dev.jaysonguillen.opticbubbles.ui.FacultyQuestionnairePicturePicker
import dev.jaysonguillen.opticbubbles.ui.DesktopSheetExporter
import dev.jaysonguillen.opticbubbles.ui.DesktopSheetPreviewer
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.FileSecretStorage
import dev.jaysonguillen.opticbubbles.network.SecureSessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.network.SessionState
import dev.jaysonguillen.opticbubbles.network.defaultHttpEngine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1100.dp, 780.dp))
    val session = remember {
        SessionManager(defaultHttpEngine(), SecureSessionStore(FileSecretStorage(FileSecretStorage.defaultFile())), DeviceInfo("desktop", System.getProperty("os.name") ?: "Desktop", "1.0"))
    }
    val closing = rememberCoroutineScope()
    Window(
        // Say goodbye to the server first (for at most two seconds), so an admin sees this person go offline at once.
        onCloseRequest = { closing.launch { withTimeoutOrNull(2_000) { session.goAway() }; exitApplication() } },
        title = "OpticBubbles",
        state = windowState,
    ) {
        val database = remember { DesktopLocalDatabase() }
        val transfer = remember { DesktopDataTransfer(DesktopFiles) }

        LaunchedEffect(Unit) { session.restore() }
        // Each account has its own database on this computer, opened as soon as someone signs in (before anything is shown from it).
        val sessionState by session.state.collectAsState()
        val accountKey = (sessionState as? SessionState.SignedIn)?.account?.databaseKey()
        val activeAccount = remember(accountKey) { database.useAccount(accountKey); accountKey }

        key(activeAccount) {
            CompositionLocalProvider(
                LocalScanFromFiles provides true,
                LocalFacultyQuestionnairePicturePicker provides remember { desktopPicturePicker() },
                LocalSignInPrefill provides remember { SignInPrefill.from(System::getenv) }) {
            AppKoin(
                platformModule(
                    repository = { database.repository },
                    exporter = DesktopSheetExporter,
                    previewer = DesktopSheetPreviewer,
                    scanner = { request -> DesktopScannerScreen(request) },
                    annotator = DesktopResultAnnotator,
                    transfer = transfer,
                    session = session,
                ),
            ) {
                // A minimized window isn't looked at, so screens that keep asking the server for fresh information pause.
                App(active = !windowState.isMinimized)
            }
            }
        }
    }
}

/** Lets the teacher choose a picture file for a question or a choice of the questionnaire. */
private fun desktopPicturePicker() = FacultyQuestionnairePicturePicker {
    // The file dialog blocks, so it runs off the UI thread.
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        DesktopFiles.open("Choose a picture", listOf("png", "jpg", "jpeg", "webp"), multiple = false).firstOrNull()
            ?.let { file -> FacultyQuestionnairePicture(file.name, file.readBytes()) }
    }
}
