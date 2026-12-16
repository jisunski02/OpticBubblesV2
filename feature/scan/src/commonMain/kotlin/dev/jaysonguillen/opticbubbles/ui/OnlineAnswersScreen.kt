package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.ui.theme.status

/** How one item of an online score reads: the letter the student chose (null when blank), whether it scored (null when the key is not known) and the right letters. */
data class OnlineAnswerItem(val number: Int, val chosen: Char?, val correct: Boolean?, val accepted: String)

/** The student's choice at each item, from the saved answers (a letter, `_` blank, `*` more than one) set against the key. */
fun onlineAnswerItems(answers: String, key: AnswerKey?): List<OnlineAnswerItem> = answers.mapIndexed { index, letter ->
    val chosen = letter.takeIf { it.isLetter() }
    OnlineAnswerItem(index + 1, chosen, key?.takeIf { index < it.spec.questions }?.let { chosen != null && it.accepts(index, chosen) }, key?.takeIf { index < it.spec.questions }?.accepted(index).orEmpty())
}

/** Which items the list shows. */
enum class OnlineAnswerFilter(val label: String, val nothing: String) {
    All("All", ""), Wrong("Wrong", "No wrong answer"), Correct("Correct", "No correct answer"), Blank("Blank", "No blank answer");

    fun matches(item: OnlineAnswerItem): Boolean = when (this) {
        All -> true
        Wrong -> item.chosen != null && item.correct == false
        Correct -> item.correct == true
        Blank -> item.chosen == null
    }
}

/** How many items are correct, wrong and blank (a blank item did not score, so it is not counted as wrong). */
data class OnlineAnswerCounts(val correct: Int, val wrong: Int, val blank: Int)

fun onlineAnswerCounts(items: List<OnlineAnswerItem>) =
    OnlineAnswerCounts(items.count { it.correct == true }, items.count { OnlineAnswerFilter.Wrong.matches(it) }, items.count { it.chosen == null })

/**
 * An online score: there is no paper, so the student's own answers are laid out item by item as bubbles, the one they chose filled (green when right, red when
 * wrong). A switch at the top, or a tap on one item, lays the key's answer under it so the two can be compared; chips filter to the wrong, correct or blank
 * items. A scanned or uploaded score shows the marked sheet instead.
 */
@Composable
fun OnlineAnswersScreen(title: String, answers: String, key: AnswerKey?, onBack: () -> Unit) {
    val items = onlineAnswerItems(answers, key)
    val counts = onlineAnswerCounts(items)
    val choices = key?.spec?.choices ?: maxOf(4, items.mapNotNull { it.chosen }.maxOfOrNull { it - 'A' + 1 } ?: 4)
    // Throw-away screen state: the filter, the switch and which items have the key showing.
    var filter by remember { mutableStateOf(OnlineAnswerFilter.All) }
    var showAll by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf(emptySet<Int>()) }
    val shown = items.filter { filter.matches(it) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = { OpticTopBar(title, subtitle = "Online", onBack = onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).testTag("online-answers"),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        ScoreRing(counts.correct, items.size, size = 84.dp, stroke = 9.dp, big = false)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OnlineCountRow(Icons.Rounded.Check, counts.correct, MaterialTheme.status.good, "Correct")
                            OnlineCountRow(Icons.Rounded.Close, counts.wrong, MaterialTheme.colorScheme.error, "Wrong")
                            OnlineCountRow(Icons.Rounded.Remove, counts.blank, MaterialTheme.colorScheme.outline, "Blank")
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (option in OnlineAnswerFilter.entries) {
                            FilterChip(filter == option, { filter = option }, label = { Text(option.label) }, colors = brandChipColors(), modifier = Modifier.testTag("online-filter:${option.name}"))
                        }
                    }
                    if (key != null) {
                        Icon(Icons.Rounded.Key, "Show the key", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Switch(showAll, { showAll = it }, Modifier.testTag("online-show-all"))
                    }
                }
            }
            if (shown.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(vertical = 40.dp).testTag("online-empty"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Remove, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(filter.nothing, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(shown, key = { it.number }) { item ->
                val open = showAll || item.number in revealed
                OnlineAnswerCard(item, choices, open, key != null) { revealed = if (item.number in revealed) revealed - item.number else revealed + item.number }
            }
        }
    }
}

@Composable
private fun OnlineCountRow(icon: androidx.compose.ui.graphics.vector.ImageVector, count: Int, tint: Color, description: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, description, Modifier.size(16.dp), tint = tint)
        }
        Text("$count", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
    }
}

/** One item: its number and verdict, the student's answer as a row of bubbles and, once opened, the key's answer as a second row to compare against. */
@Composable
private fun OnlineAnswerCard(item: OnlineAnswerItem, choices: Int, open: Boolean, hasKey: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val good = MaterialTheme.status.good
    val tint = when (item.correct) {
        true -> good
        false -> scheme.error
        null -> scheme.outline
    }
    AppCard(Modifier.fillMaxWidth().animateContentSize().testTag("online-item:${item.number}"), onClick = if (hasKey) onToggle else null) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Text("${item.number}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = tint)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OnlineBubbleRow(Icons.Rounded.Person, "Chosen answer", choices) { letter ->
                        if (letter == item.chosen) OnlineBubble.Filled(if (item.correct == false) scheme.error else if (item.correct == true) good else scheme.outline) else OnlineBubble.Empty
                    }
                    AnimatedVisibility(open && hasKey) {
                        OnlineBubbleRow(Icons.Rounded.Key, "Correct answer", choices, Modifier.testTag("online-right:${item.number}")) { letter ->
                            if (letter in item.accepted) OnlineBubble.Filled(good) else OnlineBubble.Empty
                        }
                    }
                }
                if (hasKey) {
                    if (item.correct == false) Icon(
                        if (open) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (open) "Hide the correct answer" else "Show the correct answer",
                        Modifier.size(22.dp).testTag("online-toggle:${item.number}"), tint = scheme.onSurfaceVariant,
                    ) else Icon(
                        when (item.correct) { true -> Icons.Rounded.Check; else -> Icons.Rounded.Remove }, if (item.correct == true) "Correct" else "Blank", Modifier.size(22.dp), tint = tint,
                    )
                }
            }
        }
    }
}

private sealed interface OnlineBubble {
    data object Empty : OnlineBubble
    data class Filled(val color: Color) : OnlineBubble
}

@Composable
private fun OnlineBubbleRow(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, choices: Int, modifier: Modifier = Modifier, bubbleOf: (Char) -> OnlineBubble) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, description, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        for (offset in 0 until choices) {
            val letter = 'A' + offset
            when (val bubble = bubbleOf(letter)) {
                is OnlineBubble.Filled -> Box(Modifier.size(34.dp).clip(CircleShape).background(bubble.color), contentAlignment = Alignment.Center) {
                    Text(letter.toString(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.surface)
                }
                OnlineBubble.Empty -> Box(
                    Modifier.size(34.dp).clip(CircleShape).border(BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape), contentAlignment = Alignment.Center,
                ) { Text(letter.toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.outline) }
            }
        }
    }
}
