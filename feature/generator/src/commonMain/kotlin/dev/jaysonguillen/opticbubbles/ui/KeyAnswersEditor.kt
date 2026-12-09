package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.ui.theme.status

/**
 * What tapping a [letter] does to an item's right answers: tapping a chosen letter takes it off; with one right answer per item it replaces the old one; with
 * several allowed it adds, and once [maxCorrect] are chosen the next one pushes out the first. The letters are kept in alphabetical order.
 */
fun toggleLetter(current: String, letter: Char, maxCorrect: Int): String = when {
    letter in current -> AnswerKey.letters(current.filter { it != letter })
    maxCorrect <= 1 -> letter.toString()
    current.length >= maxCorrect -> AnswerKey.letters(current.drop(1) + letter)
    else -> AnswerKey.letters(current + letter)
}

/** A clear red for the answer an item had before it was changed (the theme's own error colour is pale on the dark theme). */
private val OLD_ANSWER_RED = androidx.compose.ui.graphics.Color(0xFFEF4444)

/** How many items have different right answers from [original], and how many have none yet. */
fun answerChanges(answers: List<String>, original: List<String>): Pair<Int, Int> =
    answers.indices.count { answers[it] != original.getOrElse(it) { "" } } to answers.count { it.isEmpty() }

/**
 * A plain way to set a key's right answers: one card per item with its letters to tap, laid out in columns that fill the window. Items that differ from the
 * answers the key had when this screen opened show it by colour alone: the answer it had in red, the new answer in green. [extra] is shown after the items (any message about
 * saving the school's key) and the Save button stays at the foot, unless the list is [readOnly].
 */
@Composable
fun KeyAnswersEditor(
    title: String,
    spec: SheetSpec,
    answers: List<String>,
    original: List<String>,
    maxCorrect: Int,
    onAnswers: (List<String>) -> Unit,
    onBack: () -> Unit,
    saveEnabled: Boolean,
    saving: Boolean,
    onSave: () -> Unit,
    extra: @Composable () -> Unit = {},
    /** Only looking: the letters can't be tapped and there is no Save button (admins look at keys, the faculty who own them change them). */
    readOnly: Boolean = false,
) {
    val (changed, unset) = answerChanges(answers, original)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar(title, subtitle = if (readOnly) "The right answer for each item" else "Tap the right answer for each item", onBack = onBack) },
        bottomBar = {
            if (!readOnly) Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = onSave, enabled = saveEnabled, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Icon(Icons.Rounded.Check, null, Modifier.padding(end = 8.dp))
                        Text(if (saving) "Saving…" else "Save answer key")
                    }
                }
            }
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 300.dp),
            modifier = Modifier.padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                AppCard(container = MaterialTheme.colorScheme.surfaceContainerHigh, border = null) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            when (changed) { 0 -> "No answers changed yet"; 1 -> "1 item changed"; else -> "$changed items changed" },
                            style = MaterialTheme.typography.titleMedium, color = if (changed > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            (if (changed > 0) "Red is the answer it had, green is the new answer. " else "") +
                                (if (unset > 0) "$unset item${if (unset == 1) " has" else "s have"} no answer yet. " else "Every item has an answer. ") +
                                if (maxCorrect > 1) "An item can take up to $maxCorrect right answers." else "Each item has one right answer.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            itemsIndexed(answers, key = { index, _ -> index }) { index, chosen ->
                val before = original.getOrElse(index) { "" }
                val differs = chosen != before
                AppCard(container = MaterialTheme.colorScheme.surfaceContainerLow, border = null) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("${index + 1}", Modifier.widthIn(min = 32.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                for (letter in spec.choiceLetters) {
                                    // A changed item shows what changed by colour alone: the answer it had is red, the new answer is green.
                                    val newAnswer = letter in chosen
                                    val oldAnswer = letter in before
                                    LetterBubble(
                                        letter.toString(), selected = newAnswer, size = 42.dp, enabled = !readOnly,
                                        selectedColor = if (differs && !oldAnswer) MaterialTheme.status.good else MaterialTheme.colorScheme.primary,
                                        ringColor = if (differs && oldAnswer && !newAnswer) OLD_ANSWER_RED else null,
                                        onClick = { onAnswers(answers.toMutableList().also { it[index] = toggleLetter(chosen, letter, maxCorrect) }) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Column(Modifier.padding(top = 10.dp)) { extra() } }
        }
    }
}
