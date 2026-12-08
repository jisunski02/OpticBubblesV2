package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import dev.jaysonguillen.opticbubbles.data.DEFAULT_PASSING_MARK
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

@Composable
fun NameDialog(title: String, initial: String = "", label: String = "Name", onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                text, { text = it },
                singleLine = true,
                label = { Text(label) },
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
        },
        confirmButton = { Button(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** [destructive] paints the confirm button red, for deletes. */
@Composable
fun ConfirmDialog(
    message: String,
    title: String? = null,
    confirmLabel: String = "Delete",
    destructive: Boolean = confirmLabel == "Delete",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = title?.let { { Text(it) } },
        text = { Text(message) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (destructive) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(),
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private val MARK_PRESETS = listOf(50, 60, 70, 75, 80, 85, 90)

/**
 * Chooses a passing mark. With [inherited] given there is a "use the default" choice (value null) as well as a custom
 * percent; [inheritedNote] says whose default that is, e.g. "the subject's default". Without it a percent is required.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PassingMarkPicker(value: Int?, onValue: (Int?) -> Unit, inherited: Int? = null, inheritedNote: String = "") {
    var custom by remember { mutableStateOf(value != null || inherited == null) }
    var text by remember { mutableStateOf((value ?: inherited ?: DEFAULT_PASSING_MARK).toString()) }
    val percent = text.toIntOrNull()?.takeIf { it in 1..100 }
    androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
        if (inherited != null) {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                androidx.compose.material3.FilterChip(!custom, { custom = false; onValue(null) }, label = { Text("Use $inheritedNote · $inherited%") }, colors = brandChipColors())
                androidx.compose.material3.FilterChip(custom, { custom = true; onValue(percent) }, label = { Text("Custom") }, colors = brandChipColors())
            }
        }
        if (custom) {
            OutlinedTextField(
                text, { text = it.filter(Char::isDigit).take(3); text.toIntOrNull()?.takeIf { v -> v in 1..100 }?.let(onValue) },
                singleLine = true,
                label = { Text("Percent needed to pass") },
                isError = percent == null,
                supportingText = { Text("From 1 to 100.") },
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
            )
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                for (p in MARK_PRESETS) androidx.compose.material3.FilterChip(percent == p, { text = p.toString(); onValue(p) }, label = { Text("$p%") }, colors = brandChipColors())
            }
        }
    }
}

/**
 * Set a passing mark for [title] (an answer key, a subject). [current] is what is set here, null when it inherits;
 * [inherited] and [inheritedNote] describe what applies when nothing is set here.
 */
@Composable
fun PassingMarkDialog(title: String, current: Int?, inherited: Int, inheritedNote: String, onSave: (Int?) -> Unit, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(current) }
    var customChosen by remember { mutableStateOf(current != null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Passing mark") },
        text = {
            androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PassingMarkPicker(value, { value = it; customChosen = it != null }, inherited, inheritedNote)
                Text(
                    "Changing a passing mark also changes which saved scores count as passed.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        // A custom mark needs a valid percent; using the default needs nothing.
        confirmButton = { Button(onClick = { onSave(value) }, enabled = value != null || !customChosen) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A subject's name. Its classes (7-A, 7-B...) are added inside it. */
@Composable
fun SubjectDialog(title: String, name: String = "", onConfirm: (name: String) -> Unit, onDismiss: () -> Unit) {
    var nameText by remember { mutableStateOf(name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                nameText, { nameText = it },
                singleLine = true,
                label = { Text("Subject name") },
                placeholder = { Text("Math, Science, Aptitude Test…") },
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
        },
        confirmButton = { Button(onClick = { onConfirm(nameText) }, enabled = nameText.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
