package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.StudentList
import dev.jaysonguillen.opticbubbles.data.ClassOption

/** Paste a class list (one name per line, e.g. copied from a spreadsheet) and add everyone not already here. */
@Composable
fun PasteStudentsDialog(
    existing: List<String>,
    onImport: (List<String>) -> Unit,
    onDismiss: () -> Unit,
    /** Lets the teacher choose a text or CSV file; what it holds is handed back to be shown in the box. Null where not possible. */
    pickFile: (((String) -> Unit) -> Unit)? = null,
) {
    var text by remember { mutableStateOf("") }
    val have = remember(existing) { existing.map { it.lowercase() }.toSet() }
    val names = StudentList.parse(text)
    val fresh = names.filter { it.lowercase() !in have }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Paste a class list") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    text, { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 6,
                    maxLines = 10,
                    shape = MaterialTheme.shapes.medium,
                    placeholder = { Text("Ana Cruz\nBen Reyes\nCarla Santos") },
                    supportingText = { Text("One name per line. Numbers and bullets are removed.") },
                )
                if (pickFile != null) TextButton(onClick = { pickFile { text = it } }) { Text("Or choose a file (text or CSV)") }
                if (names.isNotEmpty()) {
                    Text(
                        "${fresh.size} new" + if (names.size > fresh.size) " · ${names.size - fresh.size} already in the list" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { Button(onClick = { onImport(fresh) }, enabled = fresh.isNotEmpty()) { Text(if (fresh.isEmpty()) "Add" else "Add ${fresh.size}") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Pick another class to copy its list from. */
@Composable
/** [newCounts] is how many students each class would add; a class with none is shown as already copied and can't be picked. */
fun CopyStudentsDialog(classes: List<ClassOption>, newCounts: Map<Long, Int>, onPick: (ClassOption) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Copy students from…") },
        text = {
            if (classes.isEmpty()) Text("Can't copy from anything. No other class has students yet.", style = MaterialTheme.typography.bodyMedium)
            else LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(classes, key = { it.id }) { c ->
                    val fresh = newCounts[c.id] ?: 0
                    Row(
                        Modifier.fillMaxWidth().alpha(if (fresh > 0) 1f else 0.5f).clickable(enabled = fresh > 0) { onPick(c) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Avatar(c.label, size = 40.dp, square = true)
                        Column(Modifier.weight(1f)) {
                            Text(c.label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (fresh > 0) "$fresh new student${if (fresh == 1) "" else "s"}" else "All already copied",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (classes.isEmpty()) "OK" else "Cancel") } },
    )
}
