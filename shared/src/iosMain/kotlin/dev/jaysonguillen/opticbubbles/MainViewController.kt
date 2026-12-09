@file:OptIn(ExperimentalForeignApi::class)

package dev.jaysonguillen.opticbubbles

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.KeychainSecretStorage
import dev.jaysonguillen.opticbubbles.network.SecureSessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.network.SessionState
import dev.jaysonguillen.opticbubbles.network.defaultHttpEngine
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.ComposeUIViewController
import dev.jaysonguillen.opticbubbles.data.IosLocalDatabase
import dev.jaysonguillen.opticbubbles.data.RestoreResult
import dev.jaysonguillen.opticbubbles.di.AppKoin
import dev.jaysonguillen.opticbubbles.di.platformModule
import dev.jaysonguillen.opticbubbles.scan.IosScannerScreen
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory

fun MainViewController() = ComposeUIViewController {
    val database = remember { IosLocalDatabase() }
    // Bumped after a restore so every screen is rebuilt on the new data, and a note says what happened.
    var generation by remember { mutableStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }

    val transfer = remember {
        fun swapIn(path: String) {
            val result = database.restoreFrom(path, iosSafetyCopyPath())
            notice = when (result) {
                is RestoreResult.Restored -> "Restored ${result.subjects} subject${plural(result.subjects)}, ${result.students} student${plural(result.students)} and ${result.scores} score${plural(result.scores)}"
                is RestoreResult.Rejected -> result.reason
            }
            generation++
        }
        IosDataTransfer(
            database,
            onRestoreFile = ::swapIn,
            // The kept copy is copied aside first, because a restore overwrites that file.
            onUndoRestore = { kept ->
                val staged = NSTemporaryDirectory() + "undo-restore.db"
                val files = NSFileManager.defaultManager
                files.removeItemAtPath(staged, null)
                if (files.copyItemAtPath(kept, staged, null)) swapIn(staged) else { notice = "There is nothing to undo."; generation++ }
            },
        )
    }

    val session = remember {
        SessionManager(defaultHttpEngine(), SecureSessionStore(KeychainSecretStorage()), DeviceInfo("ios", platform.UIKit.UIDevice.currentDevice.model, "1.0"))
    }
    LaunchedEffect(Unit) { session.restore() }
    // Visible means the app is started (on screen) rather than in the background.
    val lifecycleState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val appVisible = lifecycleState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    // Each account has its own database on this phone, opened as soon as someone signs in (before anything is shown from it).
    val sessionState by session.state.collectAsState()
    val accountKey = (sessionState as? SessionState.SignedIn)?.account?.databaseKey()
    val activeAccount = remember(accountKey) { database.useAccount(accountKey); accountKey }
    key(generation, activeAccount) {
        AppKoin(
            platformModule(
                repository = { database.repository },
                exporter = IosSheetExporter,
                previewer = IosSheetPreviewer,
                scanner = { request -> IosScannerScreen(request) },
                annotator = IosResultAnnotator,
                transfer = transfer,
                session = session,
            ),
        ) {
            App(startMessage = notice, active = appVisible)
        }
    }
}

private fun plural(n: Int) = if (n == 1) "" else "s"
