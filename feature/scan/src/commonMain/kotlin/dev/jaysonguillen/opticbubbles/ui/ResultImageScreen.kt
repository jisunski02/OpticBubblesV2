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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.jaysonguillen.opticbubbles.data.Repository

/** Makes the store for one saved score's marked sheet and collects it; the screen itself is stateless. */
@Composable
fun ResultImageHost(
    repo: Repository,
    resultId: Long,
    title: String,
    shareName: String,
    keyId: Long,
    answers: String,
    studentName: String?,
    transfer: DataTransfer,
    onBack: () -> Unit,
    /** An online score has no paper: its answers are listed instead of a marked sheet. */
    online: Boolean = false,
) {
    val store = rememberScreenStore("resultImage-$resultId") { scope ->
        val repository = ResultImageDataRepository(repo)
        ResultImageStore(resultId, keyId, shareName, LoadResultPhoto(repository), LoadResultImageKey(repository), scope)
    }
    val state by store.state.collectAsState()
    val currentTransfer by rememberUpdatedState(transfer)
    LaunchedEffect(store) { store.onIntent(ResultImageIntent.Start) }
    LaunchedEffect(store) {
        store.effects.collect { effect ->
            when (effect) {
                is ResultImageEffect.Share -> currentTransfer.shareBytes(effect.fileName, "image/jpeg", effect.bytes)
            }
        }
    }
    ResultImageScreen(state, store::onIntent, title, answers, studentName, transfer.available, onBack, online)
}

/**
 * One saved score as the marked answer sheet: drawn from the saved answers and key, so it looks the same for every score,
 * old or new. The photo that was marked up at scan time is one tap away, and is what gets shared.
 */
@Composable
fun ResultImageScreen(
    state: ResultImageState,
    onIntent: (ResultImageIntent) -> Unit,
    title: String,
    answers: String,
    studentName: String?,
    canShare: Boolean,
    onBack: () -> Unit,
    online: Boolean = false,
) {
    if (online) {
        OnlineAnswersScreen(title, answers, state.key, onBack)
        return
    }
    val bytes = state.photoBytes
    val image = remember(bytes) { bytes?.let(::decodeImage) }
    val answerKey = state.key
    val showPhoto = resultImageShowsPhoto(state.photoRequested, image != null, answerKey != null)

    if (!showPhoto && answerKey != null) {
        // A sheet drawn from the answers: tap the photo icon to see what the camera captured instead.
        MarkedSheetFullScreen(title, answerKey, answers, studentName, onBack, actions = {
            if (image != null) IconButton(onClick = { onIntent(ResultImageIntent.ShowPhoto(true)) }) { Icon(Icons.Rounded.Image, contentDescription = "Show the photo of the sheet", tint = Color.White) }
            if (canShare && bytes != null) IconButton(onClick = { onIntent(ResultImageIntent.Share) }) {
                Icon(Icons.Rounded.Share, contentDescription = "Share the marked sheet", tint = Color.White)
            }
        })
        return
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        topBar = {
            OpticTopBar(
                title, subtitle = "Pinch to zoom", onBack = onBack,
                actions = {
                    if (answerKey != null) IconButton(onClick = { onIntent(ResultImageIntent.ShowPhoto(false)) }) { Icon(Icons.Rounded.ViewAgenda, contentDescription = "Show the marked sheet") }
                    if (canShare && bytes != null) {
                        IconButton(onClick = { onIntent(ResultImageIntent.Share) }) {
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
