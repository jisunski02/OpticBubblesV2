package dev.jaysonguillen.opticbubbles

import android.net.Uri
import android.os.Bundle
import dev.jaysonguillen.opticbubbles.network.AndroidSecretStorage
import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.SecureSessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.network.SessionState
import dev.jaysonguillen.opticbubbles.network.defaultHttpEngine
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import dev.jaysonguillen.opticbubbles.data.LocalDatabase
import dev.jaysonguillen.opticbubbles.di.AppKoin
import dev.jaysonguillen.opticbubbles.di.platformModule
import dev.jaysonguillen.opticbubbles.data.RestoreResult
import dev.jaysonguillen.opticbubbles.scan.CameraScanScreen
import dev.jaysonguillen.opticbubbles.sheet.ResultImage
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.ui.LocalSignInPrefill
import dev.jaysonguillen.opticbubbles.ui.ResultAnnotator
import dev.jaysonguillen.opticbubbles.ui.SignInPrefill
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var database: LocalDatabase

    // Bumped after a restore so every screen is rebuilt on the new data, and a note says what happened.
    private var generation by mutableIntStateOf(0)
    private var restoring by mutableStateOf(false)
    private var notice by mutableStateOf<String?>(null)

    // The callback waiting for the text file the teacher is choosing for a class-list import.
    private var textWanted: ((String) -> Unit)? = null
    private val textPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val want = textWanted
        textWanted = null
        if (uri != null && want != null) {
            val text = runCatching { contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8).removePrefix("\uFEFF") } }.getOrNull()
            if (text != null) want(text) else android.widget.Toast.makeText(this, "That file couldn't be read.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private val restorePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) restoreFrom(uri) }

    private lateinit var session: SessionManager

    /** Leaving the screen tells the server this phone is going away; coming back is noticed by the app's next request (or at once, below). */
    override fun onStop() {
        super.onStop()
        lifecycleScope.launch { session.goAway() }
    }

    override fun onStart() {
        super.onStart()
        if (::session.isInitialized) lifecycleScope.launch { runCatching { session.refreshAccount() } }
    }

    /**
     * Sign-in details to fill in for a developer, from the launch intent (the same names the desktop reads from its environment: OPTICBUBBLES_SERVER, _SCHOOL, _EMAIL,
     * _PASSWORD), for example `adb shell am start -n ... --es OPTICBUBBLES_EMAIL ...`. Only a debug build reads them; a release build always starts with empty fields, and
     * nothing is ever signed in by itself.
     */
    private val signInPrefill: SignInPrefill by lazy {
        val debuggable = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (debuggable) SignInPrefill.from { name -> intent?.getStringExtra(name) } else SignInPrefill()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        database = LocalDatabase(this)
        val exporter = AndroidSheetExporter(this)
        val transfer = AndroidDataTransfer(
            this, database,
            launchRestorePicker = { restorePicker.launch(arrayOf("*/*")) },
            startUndoRestore = ::undoRestore,
            launchTextPicker = { onText -> textWanted = onText; textPicker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel")) },
        )
        session = SessionManager(defaultHttpEngine(), SecureSessionStore(AndroidSecretStorage(this)), DeviceInfo("android", android.os.Build.MODEL ?: "Android", "1.0"))
        setContent {
            androidx.compose.runtime.LaunchedEffect(Unit) { session.restore() }
            // Visible means the activity is started (on screen), not only focused: a phone in split screen still shows it.
            val lifecycleState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
            val appVisible = lifecycleState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
            // Each account has its own database on this phone, opened as soon as someone signs in (before anything is shown from it).
            val sessionState by session.state.collectAsState()
            val accountKey = (sessionState as? SessionState.SignedIn)?.account?.databaseKey()
            val activeAccount = remember(accountKey) { database.useAccount(accountKey); accountKey }
            if (restoring) {
                OpticTheme {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Text("Restoring your backup…", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            } else {
                key(generation, activeAccount) {
                    AppKoin(
                        platformModule(
                            repository = { database.repository },
                            exporter = exporter,
                            previewer = AndroidSheetPreviewer(this@MainActivity),
                            scanner = { request -> CameraScanScreen(request) },
                            annotator = ResultAnnotator { key, answers, pages, doubtful ->
                                ResultImage.render(SheetLayout.build(key.spec), pages, key, answers, doubtful)
                            },
                            transfer = transfer,
                            session = session,
                        ),
                    ) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalSignInPrefill provides signInPrefill) {
                            App(startMessage = notice, active = appVisible)
                        }
                    }
                }
            }
        }
    }

    private fun restoreFrom(uri: Uri) {
        val staged = File(cacheDir, "restore-incoming.db")
        val copied = runCatching {
            contentResolver.openInputStream(uri)!!.use { input -> staged.outputStream().use { input.copyTo(it) } }
        }.isSuccess
        if (!copied) {
            notice = "That file couldn't be read."
            generation++
            return
        }
        swapIn(staged)
    }

    /** Goes back to the data from just before the last restore. It is copied aside first, because a restore overwrites that file. */
    private fun undoRestore() {
        val kept = File(filesDir, AndroidDataTransfer.BEFORE_RESTORE)
        val staged = File(cacheDir, "restore-incoming.db")
        if (!kept.exists() || !runCatching { kept.copyTo(staged, overwrite = true) }.isSuccess) {
            notice = "There is nothing to undo."
            generation++
            return
        }
        swapIn(staged)
    }

    private fun swapIn(staged: File) {
        restoring = true
        lifecycleScope.launch {
            // Let the screens leave first, so nothing is reading the database while it is swapped.
            delay(300)
            val result = withContext(Dispatchers.IO) { database.restoreFrom(staged, File(filesDir, AndroidDataTransfer.BEFORE_RESTORE)) }
            staged.delete()
            notice = when (result) {
                is RestoreResult.Restored -> "Restored ${result.subjects} subject${plural(result.subjects)}, ${result.students} student${plural(result.students)} and ${result.scores} score${plural(result.scores)}"
                is RestoreResult.Rejected -> result.reason
            }
            generation++
            restoring = false
        }
    }

    private fun plural(n: Int) = if (n == 1) "" else "s"
}
