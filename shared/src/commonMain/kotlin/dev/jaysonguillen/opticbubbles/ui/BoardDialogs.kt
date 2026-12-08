package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.ExamineeEntry
import dev.jaysonguillen.opticbubbles.data.ExamineeList
import dev.jaysonguillen.opticbubbles.data.PersonName

/** One examinee: a name and an optional seat or ID number. */
@Composable
fun AddExamineeDialog(onConfirm: (number: String, name: String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("New examinee") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    name, { name = it }, singleLine = true, label = { Text("Name") }, shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                OutlinedTextField(number, { number = it }, singleLine = true, label = { Text("Examinee number (optional)") }, shape = MaterialTheme.shapes.medium)
            }
        },
        confirmButton = { Button(onClick = { onConfirm(number.trim(), name.trim()) }, enabled = name.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A pasted list with one examinee per line: "2024-0001, Ana Cruz", or just a name. */
@Composable
fun PasteExamineesDialog(
    existing: List<ExamineeEntry>,
    onImport: (List<ExamineeEntry>) -> Unit,
    onDismiss: () -> Unit,
    pickFile: (((String) -> Unit) -> Unit)? = null,
) {
    var text by remember { mutableStateOf("") }
    val entries = ExamineeList.parse(text)
    val haveNumbers = remember(existing) { existing.map { it.number.lowercase() }.filter { it.isNotEmpty() }.toSet() }
    val haveNames = remember(existing) { existing.map { PersonName.identity(it.name) }.toSet() }
    val fresh = entries.filter { if (it.number.isNotBlank()) it.number.lowercase() !in haveNumbers else PersonName.identity(it.name) !in haveNames }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Paste examinees") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 240.dp),
                    placeholder = { Text("2024-0001, Ana Cruz\n2024-0002, Ben Reyes") },
                    supportingText = { Text("One per line: number, then name. A line with only a name is fine.") },
                    shape = MaterialTheme.shapes.medium,
                )
                if (pickFile != null) TextButton(onClick = { pickFile { text = it } }) { Text("Or choose a file (text or CSV)") }
                if (entries.isNotEmpty()) Text(
                    "${fresh.size} new" + if (entries.size > fresh.size) " · ${entries.size - fresh.size} already in the exam" else "",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { Button(onClick = { onImport(fresh) }, enabled = fresh.isNotEmpty()) { Text(if (fresh.isEmpty()) "Add" else "Add ${fresh.size}") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
