package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.alpha
import dev.jaysonguillen.opticbubbles.ui.theme.BrandGradient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jaysonguillen.opticbubbles.data.DEFAULT_PASSING_MARK
import dev.jaysonguillen.opticbubbles.data.Dates
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.data.Grading
import dev.jaysonguillen.opticbubbles.ui.theme.status

/** Header used by every screen: a gradient band with rounded bottom corners, a back arrow, a title and an optional subtitle. */
@Composable
fun OpticTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    below: (@Composable () -> Unit)? = null,
    /** The header's background; the Board exams area passes its own. */
    brush: androidx.compose.ui.graphics.Brush = BrandGradient,
) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            .background(brush)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(bottom = if (below != null) 18.dp else 8.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Row(Modifier.fillMaxWidth().padding(start = if (onBack != null) 4.dp else 20.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                }
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle != null) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                actions()
            }
            if (below != null) Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { below() }
        }
    }
}

/** Rounded segmented switcher that sits in a header: the chosen segment is a white pill. */
@Composable
fun PillTabs(labels: List<String>, icons: List<ImageVector>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            val bg by animateColorAsState(if (on) Color.White else Color.Transparent, tween(220), label = "tabBg")
            val fg by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else Color.White, tween(220), label = "tabFg")
            Row(
                Modifier.weight(1f).clip(CircleShape).background(bg)
                    .clickable(role = Role.Tab) { onSelect(i) }.padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icons[i], null, Modifier.size(18.dp), tint = fg)
                Spacer(Modifier.width(6.dp))
                Text(label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

/** A white rounded card with a soft shadow; clickable when [onClick] is given. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    border: BorderStroke? = null,
    content: @Composable () -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = container)
    val shape = RoundedCornerShape(22.dp)
    val lift = if (border == null && container == MaterialTheme.colorScheme.surfaceContainerLowest) 3.dp else 0.dp
    val shadowed = modifier.shadow(lift, shape, ambientColor = Color(0xFF3A2A8A), spotColor = Color(0xFF3A2A8A))
    if (onClick != null) {
        val source = remember { MutableInteractionSource() }
        Card(onClick, shadowed.pressScale(source), shape = shape, colors = colors, border = border, elevation = CardDefaults.cardElevation(0.dp), interactionSource = source) { content() }
    } else {
        Card(shadowed, shape = shape, colors = colors, border = border, elevation = CardDefaults.cardElevation(0.dp)) { content() }
    }
}

private val avatarTones = listOf(
    0xFFDDE3FF to 0xFF4F46E5, 0xFFCDF2EA to 0xFF0E9F8A, 0xFFFFE5C2 to 0xFFF08A00,
    0xFFFFD9E6 to 0xFFE0457B, 0xFFE8DDFF to 0xFF8B3CF0, 0xFFD6EEFF to 0xFF1E8FD8,
)

/** Initials on a soft colour that stays the same for the same name. */
@Composable
fun Avatar(name: String, size: Dp = 44.dp, square: Boolean = false) {
    val (bg, fg) = avatarTones[(name.lowercase().hashCode() and 0x7fffffff) % avatarTones.size]
    val tone = Color(fg)
    val initials = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    Box(
        Modifier.size(size).clip(if (square) RoundedCornerShape(size / 3) else CircleShape).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(tone.copy(alpha = 0.95f), tone.copy(alpha = 0.65f)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.38f).sp)
    }
}

/** Small rounded label, e.g. "20 items · A–D" or "Ready". */
@Composable
fun Pill(text: String, container: Color, content: Color, icon: ImageVector? = null) {
    Row(
        Modifier.clip(CircleShape).background(container).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(14.dp), tint = content)
        Text(text, color = content, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
    }
}

@Composable
fun InfoPill(text: String, icon: ImageVector? = null) =
    Pill(text, MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurfaceVariant, icon)

@Composable
fun GoodPill(text: String, icon: ImageVector? = null) = Pill(text, MaterialTheme.status.goodContainer, MaterialTheme.status.onGoodContainer, icon)

@Composable
fun WarnPill(text: String, icon: ImageVector? = null) = Pill(text, MaterialTheme.status.warnContainer, MaterialTheme.status.onWarnContainer, icon)

/** Friendly placeholder for a list with nothing in it yet. */
@Composable
fun EmptyState(icon: ImageVector, title: String, message: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.bob().size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.size(4.dp))
            action()
        }
    }
}

/** Chip colours that follow the brand blue rather than Material's default tonal teal. */
@Composable
fun brandChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
)

/** The screen's main action: a solid brand-coloured extended button. */
@Composable
fun PrimaryFab(text: String, icon: ImageVector, expanded: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        expanded = expanded,
        icon = { Icon(icon, text) },
        text = { Text(text) },
        modifier = Modifier.alpha(if (enabled) 1f else 0.4f),
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 4.dp),
    )
}

/** A round answer letter that looks like the bubble a student shades. */
@Composable
fun LetterBubble(
    letter: String,
    selected: Boolean,
    onClick: () -> Unit,
    size: Dp = 40.dp,
    enabled: Boolean = true,
    selectedColor: Color = MaterialTheme.colorScheme.primary,
    /** Ring colour while not selected, e.g. green around the key's letter. */
    ringColor: Color? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    // Choosing a letter fills it with colour and gives it a quick springy pop.
    val fill by animateColorAsState(if (selected) selectedColor else Color.Transparent, tween(180), label = "fill")
    val pop by animateFloatAsState(if (selected) 1.12f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "pop")
    Box(
        Modifier
            .size(size)
            .graphicsLayer { scaleX = pop; scaleY = pop }
            .clip(CircleShape)
            .background(fill)
            .border(if (ringColor != null && !selected) 2.dp else 1.5.dp, if (selected) selectedColor else ringColor ?: scheme.outline, CircleShape)
            .clickable(enabled = enabled, role = Role.RadioButton) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            letter,
            color = if (selected) Color.White else if (ringColor != null) ringColor else scheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.4f).sp,
        )
    }
}

/** A circular gauge with the score inside. */
@Composable
fun ScoreRing(correct: Int, total: Int, size: Dp = 120.dp, stroke: Dp = 12.dp, big: Boolean = true, passingMark: Int = LocalPassingMark.current) {
    val fraction = if (total == 0) 0f else correct.toFloat() / total
    val color = scoreColor(fraction, passingMark)
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    // The ring sweeps round to the score and the number counts up with it.
    val grown by animatedFraction(fraction, millis = if (big) 1100 else 800, delayMillis = if (big) 200 else 0)
    val shown = if (fraction == 0f) correct else (correct * (grown / fraction)).coerceIn(0f, correct.toFloat()).roundToInt()
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = stroke.toPx()
            val inset = w / 2
            val arc = Size(this.size.width - w, this.size.height - w)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(w))
            if (grown > 0f) drawArc(color, -90f, 360f * grown, false, Offset(inset, inset), arc, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "$shown",
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * if (big) 0.30f else 0.34f).sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (big) Text("of $total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun scoreColor(fraction: Float, passingMark: Int = LocalPassingMark.current): Color {
    // Green once the passing mark is reached, amber within ten points of it, red below.
    val pass = passingMark / 100f
    return when {
        fraction >= pass -> MaterialTheme.status.good
        fraction >= pass - 0.10f -> MaterialTheme.status.warn
        else -> MaterialTheme.colorScheme.error
    }
}

/** The app-wide passing mark in percent: what applies to an exam whose answer key and subject don't set their own. */
val LocalPassingMark = compositionLocalOf { DEFAULT_PASSING_MARK }

/** "Passed" or "Failed", against the passing mark. */
@Composable
fun PassPill(score: Int, total: Int, passingMark: Int = LocalPassingMark.current) {
    if (Grading.passed(score, total, passingMark)) GoodPill("Passed", Icons.Rounded.Check)
    else Pill("Failed", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Rounded.Close)
}

@Composable
fun StatTile(value: String, label: String, tint: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.shadow(3.dp, RoundedCornerShape(18.dp), ambientColor = Color(0xFF3A2A8A), spotColor = Color(0xFF3A2A8A)).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = tint)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "Oct 23, 2026" from epoch milliseconds, on the phone's own clock. */
fun formatDate(epochMillis: Long): String = Dates.short(epochMillis)

/** The sheet header the teacher set in Settings, set once for the whole app. */
val LocalSheetHeader = compositionLocalOf { SheetHeader() }
