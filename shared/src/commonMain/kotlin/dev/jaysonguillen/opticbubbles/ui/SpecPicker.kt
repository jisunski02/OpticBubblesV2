package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec

private val PRESETS = listOf(20, 30, 40, 50, 100, 150)

/** Number of items (typed, or one tap on a common size) and number of choices (A–C, A–D or A–E). */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SpecPicker(
    questionsText: String,
    onQuestionsText: (String) -> Unit,
    choices: Int,
    onChoices: (Int) -> Unit,
) {
    val number = questionsText.toIntOrNull()
    val valid = number != null && number in SheetSpec.MIN_QUESTIONS..SheetSpec.MAX_QUESTIONS
    Column {
        OutlinedTextField(
            value = questionsText,
            onValueChange = { onQuestionsText(it.filter(Char::isDigit).take(3)) },
            label = { Text("Number of items") },
            supportingText = { Text("From ${SheetSpec.MIN_QUESTIONS} to ${SheetSpec.MAX_QUESTIONS}") },
            isError = !valid,
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (preset in PRESETS) {
                FilterChip(selected = number == preset, onClick = { onQuestionsText(preset.toString()) }, label = { Text("$preset") }, colors = brandChipColors())
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Choices per item", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        val options = SheetSpec.MIN_CHOICES..SheetSpec.MAX_CHOICES
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, count ->
                SegmentedButton(
                    selected = choices == count,
                    onClick = { onChoices(count) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.count()),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                ) { Text("A–${'A' + count - 1}") }
            }
        }
    }
}
