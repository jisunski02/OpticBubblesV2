package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jaysonguillen.opticbubbles.ui.theme.BoardPartColors
import dev.jaysonguillen.opticbubbles.ui.theme.status

fun partColor(index: Int): Color = BoardPartColors[index.mod(BoardPartColors.size)]

/**
 * A donut of how the examinees stand: passed, failed and still incomplete, with the pass rate in the middle. [progress] runs 0..1
 * and is owned by the screen, so the ring sweeps in once when the screen opens and isn't replayed as it scrolls in and out.
 */
@Composable
fun PassRateRing(passed: Int, failed: Int, incomplete: Int, centerText: String, caption: String, progress: Float, size: Dp = 168.dp, stroke: Dp = 18.dp) {
    val good = MaterialTheme.status.good
    val bad = MaterialTheme.colorScheme.error
    val rest = MaterialTheme.colorScheme.outlineVariant
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val total = (passed + failed + incomplete).coerceAtLeast(1)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = stroke.toPx()
            val arc = Size(this.size.width - w, this.size.height - w)
            val topLeft = Offset(w / 2, w / 2)
            drawArc(track, 0f, 360f, false, topLeft, arc, style = Stroke(w))
            // Segments are laid end to end from the top, with a small gap between them, each swept by the shared progress.
            var start = -90f
            val gap = if (listOf(passed, failed, incomplete).count { it > 0 } > 1) 3f else 0f
            for ((count, color) in listOf(passed to good, failed to bad, incomplete to rest)) {
                if (count == 0) continue
                val sweep = 360f * count / total * progress
                drawArc(color, start + gap / 2, (sweep - gap).coerceAtLeast(0.5f), false, topLeft, arc, style = Stroke(w, cap = StrokeCap.Round))
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(centerText, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.2f).sp, color = MaterialTheme.colorScheme.onSurface)
            Text(caption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * How the general averages are spread, in ten-point bands. Bars at or past [passAt] are green, the rest red, and the dashed line
 * is the passing average. Tap a bar to pick that band ([selected], -1 for none); tap it again to clear it.
 */
@Composable
fun AverageHistogram(counts: IntArray, passAt: Int, selected: Int, onSelect: (Int) -> Unit, progress: Float, modifier: Modifier = Modifier) {
    val good = MaterialTheme.status.good
    val warn = MaterialTheme.status.warn
    val bad = MaterialTheme.colorScheme.error
    val axis = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val haptic = LocalHapticFeedback.current
    val max = (counts.maxOrNull() ?: 0).coerceAtLeast(1)
    Column(modifier) {
        Canvas(
            Modifier.fillMaxWidth().height(120.dp).pointerInput(counts.size, selected) {
                detectTapGestures { tap ->
                    val band = (tap.x / (size.width / counts.size)).toInt().coerceIn(0, counts.size - 1)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(if (band == selected) -1 else band)
                }
            },
        ) {
            val slot = size.width / counts.size
            val barW = slot * 0.62f
            val base = size.height - 4.dp.toPx()
            val usable = size.height - 22.dp.toPx()
            drawLine(axis, Offset(0f, base), Offset(size.width, base), 1.5.dp.toPx())
            counts.forEachIndexed { i, n ->
                val left = i * slot + (slot - barW) / 2
                val h = usable * n / max * progress
                // A band wholly at or above the passing average is green, one wholly below is red, and the band the line cuts through is amber.
                val color = when {
                    i * 10 >= passAt -> good
                    (i + 1) * 10 > passAt -> warn
                    else -> bad
                }
                val faded = if (selected >= 0 && selected != i) 0.3f else 1f
                if (n > 0) drawRoundRect(color.copy(alpha = color.alpha * faded), Offset(left, base - h), Size(barW, h), CornerRadius(5.dp.toPx()))
                else drawRoundRect(axis.copy(alpha = 0.7f * faded), Offset(left, base - 3.dp.toPx()), Size(barW, 3.dp.toPx()), CornerRadius(2.dp.toPx()))
                if (selected == i) drawRoundRect(ink, Offset(left - 2.dp.toPx(), base - h - 2.dp.toPx()), Size(barW + 4.dp.toPx(), h + 4.dp.toPx()), CornerRadius(7.dp.toPx()), style = Stroke(2.dp.toPx()))
            }
            // The passing average, dashed.
            val x = passAt / 100f * size.width
            drawLine(
                muted, Offset(x, 0f), Offset(x, base), 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
            )
        }
        Row(Modifier.fillMaxWidth()) {
            for (i in counts.indices) Text(
                if (i == 0) "<10" else "${i * 10}s", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                color = if (selected == i) ink else muted, fontWeight = if (selected == i) FontWeight.Bold else FontWeight.Normal,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/** A bar split into one coloured segment per part, as wide as its weight. Tap a segment to pick that part. */
@Composable
fun WeightBar(parts: List<Pair<String, Int>>, selected: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, height: Dp = 34.dp, interactive: Boolean = true) {
    val shares = dev.jaysonguillen.opticbubbles.data.BoardGrading.shares(parts.map { it.second })
    Row(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp)) {
        parts.forEachIndexed { i, (name, weight) ->
            val share = shares[i].toFloat()
            val on = selected == null || selected == i
            Box(
                Modifier.weight(weight.coerceAtLeast(1).toFloat()).fillMaxHeight()
                    .background(partColor(i).copy(alpha = if (on) 1f else 0.35f))
                    .then(if (interactive) Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Highlight $name") { onSelect(i) } else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                if (interactive && share >= 12f) Text("${share.toInt()}%", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }
}

/**
 * A rating as a bar with a tick at the part's minimum. The fill turns red when the rating is under the minimum.
 * [progress] (0..1) grows the fill in.
 */
@Composable
fun RatingBar(percent: Float?, minimum: Int, color: Color, progress: Float = 1f, modifier: Modifier = Modifier, height: Dp = 10.dp) {
    val bad = MaterialTheme.colorScheme.error
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val tick = MaterialTheme.colorScheme.onSurface
    val below = percent != null && percent + 1e-6f < minimum
    Canvas(modifier.fillMaxWidth().height(height + 8.dp)) {
        val h = height.toPx()
        val top = (size.height - h) / 2
        drawRoundRect(track, Offset(0f, top), Size(size.width, h), CornerRadius(h / 2))
        if (percent != null) {
            val w = size.width * (percent / 100f).coerceIn(0f, 1f) * progress
            if (w > 0f) drawRoundRect(if (below) bad else color, Offset(0f, top), Size(w.coerceAtLeast(h), h), CornerRadius(h / 2))
        }
        // The minimum: a tick standing a little above and below the bar.
        val x = size.width * (minimum / 100f).coerceIn(0f, 1f)
        drawLine(tick.copy(alpha = 0.75f), Offset(x, top - 3.dp.toPx()), Offset(x, top + h + 3.dp.toPx()), 2.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** A row of tiny vertical bars, one per part, at a glance: how high each rating is and which are under the minimum. */
@Composable
fun MiniPartBars(ratings: List<Triple<Double?, Int, Boolean>>, modifier: Modifier = Modifier) {
    val bad = MaterialTheme.colorScheme.error
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    Row(modifier, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        ratings.forEachIndexed { i, (percent, minimum, below) ->
            Box(Modifier.width(7.dp).height(26.dp).clip(RoundedCornerShape(3.dp)).background(track), contentAlignment = Alignment.BottomCenter) {
                if (percent != null) Box(Modifier.fillMaxWidth().fillMaxHeight((percent / 100.0).toFloat().coerceIn(0.06f, 1f)).background(if (below) bad else partColor(i)))
            }
        }
    }
}

/** A round chip showing a rank; the top three get a medal colour. */
@Composable
fun RankBadge(rank: Int?, size: Dp = 36.dp, medals: Boolean = true) {
    val medal = if (!medals) null else when (rank) {
        1 -> Color(0xFFF5B301)
        2 -> Color(0xFF9AA4B2)
        3 -> Color(0xFFC77C48)
        else -> null
    }
    Box(
        Modifier.size(size).clip(CircleShape).background(medal?.copy(alpha = 0.18f) ?: MaterialTheme.colorScheme.surfaceContainer)
            .then(if (medal != null) Modifier.border(2.dp, medal, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(rank?.toString() ?: "–", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = medal ?: MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A ring gauge for one score out of 100, with a tick at the [required] mark so it is clear how far over or under it is.
 * [progress] (0..1) sweeps it in.
 */
@Composable
fun ScoreGauge(value: Double?, required: Int, color: Color, centerText: String, caption: String, progress: Float, size: Dp = 132.dp, stroke: Dp = 14.dp) {
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val tick = MaterialTheme.colorScheme.onSurface
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = stroke.toPx()
            val arc = Size(this.size.width - w, this.size.height - w)
            val topLeft = Offset(w / 2, w / 2)
            drawArc(track, -90f, 360f, false, topLeft, arc, style = Stroke(w))
            if (value != null) drawArc(color, -90f, 360f * (value / 100.0).toFloat().coerceIn(0f, 1f) * progress, false, topLeft, arc, style = Stroke(w, cap = StrokeCap.Round))
            // The required mark, a short radial tick across the ring.
            val angle = (-90.0 + 360.0 * required / 100.0) * kotlin.math.PI / 180.0
            val radius = arc.width / 2
            val center = Offset(this.size.width / 2, this.size.height / 2)
            val inner = radius - w * 0.75f
            val outer = radius + w * 0.75f
            drawLine(
                tick, Offset(center.x + (inner * kotlin.math.cos(angle)).toFloat(), center.y + (inner * kotlin.math.sin(angle)).toFloat()),
                Offset(center.x + (outer * kotlin.math.cos(angle)).toFloat(), center.y + (outer * kotlin.math.sin(angle)).toFloat()), 2.5.dp.toPx(), cap = StrokeCap.Round,
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(centerText, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.19f).sp, color = MaterialTheme.colorScheme.onSurface)
            Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
