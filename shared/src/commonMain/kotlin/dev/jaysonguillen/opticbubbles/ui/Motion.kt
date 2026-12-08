package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Rows slide up and fade in one after another when a screen opens; later rows (index past 8) all arrive together. */
@Composable
fun Modifier.appear(index: Int = 0): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(min(index, 8) * 45L)
        progress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 36.dp.toPx()
    }
}

/** A value that eases up from 0 to [target] the first time it is shown, and re-eases when [target] changes. */
@Composable
fun animatedFraction(target: Float, millis: Int = 900, delayMillis: Int = 0): State<Float> {
    val value = remember { Animatable(0f) }
    LaunchedEffect(target) {
        if (delayMillis > 0 && value.value == 0f) delay(delayMillis.toLong())
        value.animateTo(target, tween(millis, easing = FastOutSlowInEasing))
    }
    return remember { derivedStateOf { value.value } }
}

/** Shrinks slightly while pressed, so every tappable card gives a small physical "press" under the finger. */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource, pressed: Float = 0.97f): Modifier {
    val isPressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) pressed else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

/** A gentle up-and-down float, for the icons on empty screens. */
@Composable
fun Modifier.bob(distanceDp: Float = 6f): Modifier {
    val transition = rememberInfiniteTransition(label = "bob")
    val offset by transition.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob",
    )
    return graphicsLayer { translationY = (offset - 0.5f) * 2 * distanceDp.dp.toPx() }
}

/** True while the list is being scrolled towards its start (or is at the top): the moment to show a full-size floating button. */
@Composable
fun LazyListState.rememberFabExpanded(): Boolean {
    var previousIndex by remember(this) { mutableStateOf(firstVisibleItemIndex) }
    var previousOffset by remember(this) { mutableStateOf(firstVisibleItemScrollOffset) }
    val expanded by remember(this) {
        derivedStateOf {
            val scrollingUp = if (previousIndex != firstVisibleItemIndex) previousIndex > firstVisibleItemIndex else previousOffset >= firstVisibleItemScrollOffset
            previousIndex = firstVisibleItemIndex
            previousOffset = firstVisibleItemScrollOffset
            scrollingUp || (firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset < 40)
        }
    }
    return expanded
}

/** A grey page with a light sweeping across it, shown while the real page is still being drawn. */
@Composable
fun ShimmerPage(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val sweep by transition.animateFloat(-1f, 2f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "sweep")
    val base = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHighest
    val shine = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLowest
    Box(
        modifier.fillMaxWidth().aspectRatio(210f / 297f).clip(RoundedCornerShape(12.dp)).background(
            Brush.linearGradient(
                0f to base, (sweep - 0.2f).coerceIn(0f, 1f) to base, sweep.coerceIn(0f, 1f) to shine, (sweep + 0.2f).coerceIn(0f, 1f) to base, 1f to base,
                start = Offset.Zero, end = Offset(1200f, 1700f),
            ),
        ),
    )
}

/** Camera guide corners: they gently breathe while looking for a sheet and turn [color] once they have one. */
@Composable
fun ScanBrackets(color: Color, searching: Boolean, modifier: Modifier = Modifier) {
    val tone by animateColorAsState(color, tween(350), label = "tone")
    val transition = rememberInfiniteTransition(label = "brackets")
    val breath by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
    val arm by animateFloatAsState(if (searching) 40f + 14f * breath else 54f, tween(300), label = "arm")
    Canvas(modifier) {
        val len = arm.dp.toPx()
        val stroke = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawPath(Path().apply { moveTo(x, y + dy * len); lineTo(x, y); lineTo(x + dx * len, y) }, tone, style = stroke)
        }
        corner(0f, 0f, 1f, 1f); corner(size.width, 0f, -1f, 1f); corner(0f, size.height, 1f, -1f); corner(size.width, size.height, -1f, -1f)
    }
}

/** A short burst of confetti over the screen, for a good score. It never takes touches and finishes by itself. */
@Composable
fun Confetti(modifier: Modifier = Modifier, seed: Int = 7) {
    val palette = listOf(Color(0xFF3050E0), Color(0xFF14B89D), Color(0xFFFFB020), Color(0xFFE0457B), Color(0xFF8E6BF0))
    val pieces = remember(seed) {
        val rnd = Random(seed)
        List(70) {
            Piece(
                x = 0.5f + (rnd.nextFloat() - 0.5f) * 0.3f, vx = (rnd.nextFloat() - 0.5f) * 1.5f,
                vy = -(0.9f + rnd.nextFloat() * 1.3f), spin = (rnd.nextFloat() - 0.5f) * 720f,
                size = 6f + rnd.nextFloat() * 7f, color = palette[rnd.nextInt(palette.size)],
            )
        }
    }
    val seconds by produceState(0f, seed) {
        val start = withFrame { it }
        var now = start
        while ((now - start) / 1_000_000_000f < DURATION) { now = withFrame { it }; value = (now - start) / 1_000_000_000f }
    }
    if (seconds >= DURATION) return
    Canvas(modifier.fillMaxSize()) {
        val gravity = 2.4f
        for (p in pieces) {
            val t = seconds
            val x = (p.x + p.vx * t * 0.35f) * size.width
            val y = (0.32f + p.vy * t * 0.5f + 0.5f * gravity * t * t * 0.28f) * size.height
            val fade = (1f - max(0f, (t - 1.6f) / (DURATION - 1.6f))).coerceIn(0f, 1f)
            rotate(p.spin * t, Offset(x, y)) {
                drawRect(p.color.copy(alpha = fade), Offset(x - p.size / 2, y - p.size / 4), Size(p.size * 1.6f, p.size * 0.8f))
            }
        }
    }
}

private class Piece(val x: Float, val vx: Float, val vy: Float, val spin: Float, val size: Float, val color: Color)

private const val DURATION = 2.6f

private suspend fun withFrame(onFrame: (Long) -> Long): Long = androidx.compose.runtime.withFrameNanos { onFrame(it) }
