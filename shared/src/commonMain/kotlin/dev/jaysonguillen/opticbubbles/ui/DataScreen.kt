package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.Dates

/** Back up everything the app holds, or bring it back from a backup file. */
@Composable
fun DataScreen(transfer: DataTransfer, onBack: () -> Unit) {
    var last by remember { mutableStateOf(transfer.lastBackupAt()) }
    var confirmingRestore by remember { mutableStateOf(false) }
    var confirmingUndo by remember { mutableStateOf(false) }
    val canUndo = remember { transfer.canUndoRestore() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("Backup & restore", subtitle = "Keep your records safe", onBack = onBack) },
    ) { padding ->
        if (!transfer.available) {
            EmptyState(Icons.Rounded.Info, "Not available yet", "Backups aren't available on this device yet.", Modifier.padding(padding))
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AppCard {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.CloudUpload, null, tint = MaterialTheme.colorScheme.primary)
                        Text("Back up everything", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Saves all your subjects, students, answer keys, scores and marked sheets in one file. Send it to your email or Google Drive, or copy it to a computer. If this phone is lost or reset, the file brings it all back.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        last?.let { "Last backup: ${Dates.short(it)}" } ?: "You haven't backed up yet.",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (last == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                    Button(onClick = { transfer.backup(); last = transfer.lastBackupAt() }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Back up now") }
                }
            }
            AppCard {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.primary)
                        Text("Restore from a backup", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Replaces everything in the app with a backup file. Use it on a new phone, or after a reset. A copy of what is on this phone now is kept first, so you can undo it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = { confirmingRestore = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Choose a backup file") }
                    if (canUndo) TextButton(onClick = { confirmingUndo = true }, modifier = Modifier.fillMaxWidth()) { Text("Undo the last restore") }
                }
            }
            AppCard(container = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f), border = null) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.Info, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(
                        "Need the scores in a spreadsheet? Open a subject, go to Scores, and tap the share icon at the top. Pick an exam, such as Long quiz or Final exam, and it sends that exam's scores as a CSV file that opens in Excel or Google Sheets.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Spacer(Modifier.width(1.dp))
        }
    }

    if (confirmingUndo) {
        ConfirmDialog(
            "Everything goes back to how it was just before the last restore.",
            title = "Undo the last restore?",
            confirmLabel = "Undo restore",
            destructive = true,
            onConfirm = { confirmingUndo = false; transfer.undoRestore() },
            onDismiss = { confirmingUndo = false },
        )
    }
    if (confirmingRestore) {
        ConfirmDialog(
            "Everything now in the app will be replaced by the backup you choose. A copy of the current data is kept on the phone first.",
            title = "Replace everything?",
            confirmLabel = "Choose file",
            destructive = true,
            onConfirm = { confirmingRestore = false; transfer.restore() },
            onDismiss = { confirmingRestore = false },
        )
    }
}
