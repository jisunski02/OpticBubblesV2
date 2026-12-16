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
import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import dev.jaysonguillen.opticbubbles.data.IosLocalDatabase
import dev.jaysonguillen.opticbubbles.di.AppKoin
import dev.jaysonguillen.opticbubbles.di.platformModule
import dev.jaysonguillen.opticbubbles.scan.IosScannerScreen
import kotlinx.cinterop.ExperimentalForeignApi

fun MainViewController() = ComposeUIViewController {
    val database = remember { IosLocalDatabase() }
    val transfer = remember { IosDataTransfer() }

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
    key(activeAccount) {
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
            App(active = appVisible)
        }
    }
}
