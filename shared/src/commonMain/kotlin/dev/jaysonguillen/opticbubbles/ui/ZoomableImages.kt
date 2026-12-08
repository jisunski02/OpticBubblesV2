package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale

/**
 * Page images stacked top to bottom at full width. Drag with one finger to scroll;
 * pinch with two to zoom in, after which the page scrolls sideways too.
 */
@Composable
fun ZoomableImages(images: List<ImageBitmap>, description: String, modifier: Modifier = Modifier) {
    var zoom by remember { mutableStateOf(1f) }
    BoxWithConstraints(
        modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    // Looked at before the scroll containers see it, so a pinch doesn't also scroll.
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.size > 1) {
                        val change = event.calculateZoom()
                        if (change != 1f) {
                            zoom = (zoom * change).coerceIn(1f, MAX_ZOOM)
                            event.changes.forEach { it.consume() }
                        }
                    }
                } while (event.changes.any { it.pressed })
            }
        },
    ) {
        val pageWidth = maxWidth * zoom
        Column(Modifier.horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState())) {
            images.forEach { Image(it, description, contentScale = ContentScale.FillWidth, modifier = Modifier.width(pageWidth)) }
        }
    }
}

private const val MAX_ZOOM = 4f
