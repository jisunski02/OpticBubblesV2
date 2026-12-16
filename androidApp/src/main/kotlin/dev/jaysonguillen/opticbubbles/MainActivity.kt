package dev.jaysonguillen.opticbubbles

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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.lifecycle.lifecycleScope
import dev.jaysonguillen.opticbubbles.data.LocalDatabase
import dev.jaysonguillen.opticbubbles.di.AppKoin
import dev.jaysonguillen.opticbubbles.di.platformModule
import dev.jaysonguillen.opticbubbles.scan.CameraScanScreen
import dev.jaysonguillen.opticbubbles.sheet.ResultImage
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.ui.LocalSignInPrefill
import dev.jaysonguillen.opticbubbles.ui.ResultAnnotator
import dev.jaysonguillen.opticbubbles.ui.SignInPrefill
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var database: LocalDatabase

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
            this,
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
            key(activeAccount) {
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
                        App(active = appVisible)
                    }
                }
            }
        }
    }
}
