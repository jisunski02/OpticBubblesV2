package dev.jaysonguillen.opticbubbles.scan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.Scoring
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.ui.DesktopFiles
import dev.jaysonguillen.opticbubbles.ui.EmptyState
import dev.jaysonguillen.opticbubbles.ui.GoodPill
import dev.jaysonguillen.opticbubbles.ui.ScanCapture
import dev.jaysonguillen.opticbubbles.ui.ScannerRequest
import dev.jaysonguillen.opticbubbles.ui.WrongKeyDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What a wrong-sheet reading found, kept apart from `null` so "found nothing readable" can be told from "no dialog". */
private class WrongSheetFound(val spec: SheetSpec?)

/**
 * The desktop scanner: there is no camera. The teacher chooses picture files of the sheets (JPEG or PNG); each is read
 * with the same reader as the phone, one at a time, and goes through the same naming and review steps.
 */
@Composable
fun DesktopScannerScreen(request: ScannerRequest) {
    val key = request.key
    val batch = request.batch
    val current = rememberUpdatedState(request)
    val layout = remember(key.spec) { SheetLayout.build(key.spec) }
    val scope = rememberCoroutineScope()

    var message by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(0) }
    var savedNote by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<ScanCapture?>(null) }
    var wrong by remember { mutableStateOf<WrongSheetFound?>(null) }
    val queue = remember { mutableStateListOf<File>() }
    LaunchedEffect(savedNote) { if (savedNote != null) { delay(2500); savedNote = null } }

    lateinit var advance: () -> Unit

    /** A sheet was read. One-sheet mode ends here; in a batch it waits for the teacher to say whose it is. */
    fun taken(capture: ScanCapture) {
        if (!current.value.batch) current.value.onCapture(capture) else pending = capture
    }

    advance = advance@{
        if (reading || pending != null || wrong != null || queue.isEmpty()) return@advance
        val file = queue.removeAt(0)
        reading = true
        message = null
        scope.launch {
            val outcome = withContext(Dispatchers.Default) {
                runCatching { DesktopPhotoScan.read(file.readBytes(), layout) }.getOrDefault(DesktopPhotoScan.Outcome.Unreadable)
            }
            reading = false
            when (outcome) {
                is DesktopPhotoScan.Outcome.Read -> taken(outcome.capture)
                is DesktopPhotoScan.Outcome.WrongSheet -> { queue.clear(); wrong = WrongSheetFound(outcome.found) }
                DesktopPhotoScan.Outcome.NoSheet -> message = "${file.name}: couldn't find the four corner squares. Choose a picture that shows the whole sheet."
                DesktopPhotoScan.Outcome.Unreadable -> message = "${file.name} couldn't be opened as a picture."
            }
            advance()
        }
    }

    fun choosePhotos() {
        val files = DesktopFiles.open(
            title = if (batch) "Choose pictures of the sheets" else "Choose a picture of the sheet",
            extensions = listOf("jpg", "jpeg", "png"),
            multiple = batch,
        )
        if (files.isEmpty()) return
        queue.clear()
        queue.addAll(files.sortedBy { it.name })
        advance()
    }

    Box(Modifier.fillMaxSize()) {
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Sheets already saved in a batch are kept, so leaving goes to naming them rather than losing them.
            IconButton(onClick = { if (batch && scanned > 0) request.onFinish() else request.onClose() }) {
                Icon(Icons.Rounded.Close, contentDescription = "Close scanner")
            }
            Text(key.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            savedNote?.let { GoodPill(it, Icons.Rounded.Check) }
            if (batch && scanned > 0) Button(onClick = { request.onFinish() }) { Text("Finish · $scanned") }
        }

        Column(Modifier.align(Alignment.Center).widthIn(max = 520.dp).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            EmptyState(
                Icons.Rounded.PhotoLibrary,
                if (batch) "Scan from pictures of the sheets" else "Scan from a picture of the sheet",
                if (batch) "Choose the pictures (JPEG or PNG) of the filled-in ${key.spec.summary} sheets. They are read one at a time, and you say whose each one is."
                else "Choose a picture (JPEG or PNG) of the filled-in ${key.spec.summary} sheet. Keep all four corner squares in the picture.",
                action = {
                    Button(onClick = ::choosePhotos, enabled = !reading && pending == null) { Text(if (batch) "Choose pictures" else "Choose a picture") }
                },
            )
            if (reading) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
                    Text(if (queue.isNotEmpty()) "Reading… ${queue.size} more after this" else "Reading…", style = MaterialTheme.typography.bodyMedium)
                }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        }

        pending?.let { taken ->
            val number = scanned + 1
            current.value.naming(
                taken, number,
                { studentId, who ->
                    current.value.onSaveSheet(taken, number, studentId)
                    scanned = number
                    savedNote = "$who · ${Scoring.score(key, taken.answers).correct}/${key.spec.questions} saved"
                    pending = null
                    advance()
                },
                { pending = null; advance() },
            )
        }

        wrong?.let { found ->
            WrongKeyDialog(
                found = found.spec,
                current = key,
                others = request.keys.filter { it.id != key.id },
                onUse = { wrong = null; request.onUseKey(it) },
                onDismiss = { wrong = null },
            )
        }
    }
}
