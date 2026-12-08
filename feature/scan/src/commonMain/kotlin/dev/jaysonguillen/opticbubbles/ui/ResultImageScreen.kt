package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import kotlinx.coroutines.flow.first

/**
 * One saved score as the marked answer sheet: drawn from the saved answers and key, so it looks the same for every score,
 * old or new. The photo that was marked up at scan time is one tap away, and is what gets shared.
 */
@Composable
fun ResultImageScreen(
    repo: Repository,
    resultId: Long,
    title: String,
    shareName: String,
    keyId: Long,
    answers: String,
    studentName: String?,
    transfer: DataTransfer,
    onBack: () -> Unit,
) {
    val bytes by produceState<ByteArray?>(null, resultId) { value = repo.resultImage(resultId) }
    val key by produceState<AnswerKey?>(null, keyId) { value = repo.key(keyId).first() }
    val image = remember(bytes) { bytes?.let(::decodeImage) }
    var photo by remember { mutableStateOf(false) }
    val k = key
    val showPhoto = photo && image != null || k == null && image != null

    if (!showPhoto && k != null) {
        // A sheet drawn from the answers: tap the photo icon to see what the camera captured instead.
        MarkedSheetFullScreen(title, k, answers, studentName, onBack, actions = {
            if (image != null) IconButton(onClick = { photo = true }) { Icon(Icons.Rounded.Image, contentDescription = "Show the photo of the sheet", tint = Color.White) }
            val data = bytes
            if (transfer.available && data != null) IconButton(onClick = { transfer.shareBytes("$shareName.jpg", "image/jpeg", data) }) {
                Icon(Icons.Rounded.Share, contentDescription = "Share the marked sheet", tint = Color.White)
            }
        })
        return
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        topBar = {
            OpticTopBar(
                title, subtitle = "Photo of the sheet. Green is correct, red is wrong. Pinch to zoom.", onBack = onBack,
                actions = {
                    val data = bytes
                    if (k != null) IconButton(onClick = { photo = false }) { Icon(Icons.Rounded.ViewAgenda, contentDescription = "Show the marked sheet") }
                    if (transfer.available && data != null) {
                        IconButton(onClick = { transfer.shareBytes("$shareName.jpg", "image/jpeg", data) }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share the marked sheet")
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (image == null) {
            EmptyState(Icons.Rounded.Description, "No marked sheet", "This score was saved without an image.", Modifier.padding(padding))
        } else {
            ZoomableImages(listOf(image), title, Modifier.fillMaxSize().padding(padding))
        }
    }
}
