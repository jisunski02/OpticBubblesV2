package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import kotlinx.coroutines.launch

private const val MAX_ZOOM = 6f
private const val BACKDROP = 0xFFE9E7F4

/**
 * An A4 page on a grey desk that can be pinched, dragged and double-tapped to zoom. [draw] paints the page in millimetres
 * scaled by the given pixels-per-mm (the canvas is already moved to the page's corner); [onTap] gets the tapped point in mm.
 */
@Composable
fun SheetCanvas(
    modifier: Modifier = Modifier,
    hint: String? = "Pinch to zoom",
    zoomedHint: String? = "Double-tap to zoom out",
    onTap: ((xMm: Float, yMm: Float) -> Unit)? = null,
    draw: DrawScope.(pxPerMm: Float) -> Unit,
) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    // 1 = the whole page width fits the screen; the offset is where the page's top-left sits, in pixels.
    var zoom by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val animZoom = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val latestTap by rememberUpdatedState(onTap)

    fun ppm(z: Float) = if (viewport.width == 0) 1f else viewport.width / SheetLayout.PAGE_WIDTH * z
    fun clamp(o: Offset, z: Float): Offset {
        val w = SheetLayout.PAGE_WIDTH * ppm(z)
        val h = SheetLayout.PAGE_HEIGHT * ppm(z)
        fun axis(v: Float, content: Float, view: Float) = if (content <= view) (view - content) / 2 else v.coerceIn(view - content, 0f)
        return Offset(axis(o.x, w, viewport.width.toFloat()), axis(o.y, h, viewport.height.toFloat()))
    }
    /** Where the page really sits: the stored offset kept inside the screen (and centred while the page is smaller than it). */
    fun placed() = clamp(offset, zoom)
    fun zoomAt(focus: Offset, newZoom: Float) {
        val z = newZoom.coerceIn(1f, MAX_ZOOM)
        val mm = (focus - placed()) / ppm(zoom)
        zoom = z
        offset = clamp(focus - mm * ppm(z), z)
    }

    Box(modifier.background(Color(BACKDROP))) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, gestureZoom, _ ->
                        val z = (zoom * gestureZoom).coerceIn(1f, MAX_ZOOM)
                        val mm = (centroid - placed()) / ppm(zoom)
                        zoom = z
                        offset = clamp(centroid + pan - mm * ppm(z), z)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { at ->
                            val p = ppm(zoom)
                            val o = placed()
                            latestTap?.invoke((at.x - o.x) / p, (at.y - o.y) / p)
                        },
                        onDoubleTap = { focus ->
                            val target = if (zoom < 2f) 3f else 1f
                            scope.launch {
                                val from = zoom
                                animZoom.snapTo(0f)
                                animZoom.animateTo(1f, tween(260)) { zoomAt(focus, from + (target - from) * value) }
                            }
                        },
                    )
                },
        ) {
            if (viewport != IntSize(size.width.toInt(), size.height.toInt())) viewport = IntSize(size.width.toInt(), size.height.toInt())
            val p = ppm(zoom)
            val o = placed()
            drawRect(Color.White, o, Size(SheetLayout.PAGE_WIDTH * p, SheetLayout.PAGE_HEIGHT * p))
            translate(o.x, o.y) { draw(p) }
        }
        val words = if (zoom < 1.4f) hint else zoomedHint
        if (words != null) Text(
            words,
            Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)
                .clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 14.dp, vertical = 6.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
