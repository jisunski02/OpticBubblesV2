package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.scan.ScanStatus
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.delay

/**
 * Watches the camera's status and, when the sheet in front of it isn't the one the chosen key is for, says so once it has
 * been clear for a moment and offers the keys that fit. Put it anywhere inside a camera screen.
 */
@Composable
fun WrongKeyWatcher(status: ScanStatus, request: ScannerRequest) {
    var lastWrong by remember { mutableStateOf<ScanStatus.WrongSheet?>(null) }
    var showing by remember { mutableStateOf(false) }
    var dismissed by remember { mutableStateOf(false) }
    // A good reading clears it. A frame or two with no sheet in view doesn't, so the dialog doesn't blink on and off.
    LaunchedEffect(status) {
        when (status) {
            is ScanStatus.WrongSheet -> lastWrong = status
            is ScanStatus.Reading, ScanStatus.NextSheet -> { lastWrong = null; dismissed = false; showing = false }
            ScanStatus.Searching -> Unit
        }
    }
    LaunchedEffect(lastWrong != null, dismissed) {
        if (lastWrong != null && !dismissed) { delay(900); showing = true }
    }
    val wrong = lastWrong
    if (showing && wrong != null) {
        WrongKeyDialog(
            found = wrong.found,
            current = request.key,
            others = request.keys.filter { it.id != request.key.id },
            onUse = { showing = false; lastWrong = null; request.onUseKey(it) },
            onDismiss = { showing = false; dismissed = true },
        )
    }
}

/** Tells the teacher the sheet and the answer key don't match, and offers the keys that do. */
@Composable
fun WrongKeyDialog(found: SheetSpec?, current: AnswerKey, others: List<AnswerKey>, onUse: (AnswerKey) -> Unit, onDismiss: () -> Unit) {
    val usable = others.filter { it.isComplete }
    val fits = if (found != null) usable.filter { it.spec == found } else usable
    val incompleteFits = if (found != null) others.count { it.spec == found && !it.isComplete } else 0
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        icon = { Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("This sheet doesn't match the key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (found != null) "This sheet is ${found.summary}. You chose “${current.name}”, which is ${current.spec.summary}."
                    else "This sheet doesn't fit “${current.name}” (${current.spec.summary}). It may have been printed for a different answer key.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                when {
                    fits.isNotEmpty() -> {
                        Text("Use another answer key instead:", style = MaterialTheme.typography.titleSmall)
                        LazyColumn(Modifier.heightIn(max = 240.dp)) {
                            items(fits, key = { it.id }) { k ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { onUse(k) }.padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(Icons.Rounded.Checklist, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                                    Column(Modifier.weight(1f)) {
                                        Text(k.name, style = MaterialTheme.typography.titleMedium)
                                        Text(k.spec.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    found != null -> Text(
                        if (incompleteFits > 0) "The answer key for ${found.summary} in this subject isn't finished yet. Set all its answers, then scan again."
                        else "There's no answer key for ${found.summary} in this subject yet. Make one in the Answer keys tab, then scan again.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    else -> Text("There's no other finished answer key in this subject to switch to.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep scanning") } },
    )
}
