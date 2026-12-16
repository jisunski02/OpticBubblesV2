package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Makes the corrections store and collects it; the screen itself is stateless. */
@Composable
fun AdminCorrectionsHost(api: SchoolApi, onBack: () -> Unit) {
    val store = rememberScreenStore("corrections") { scope ->
        val repository = AdminCorrectionsServerRepository(api)
        AdminCorrectionsStore(LoadWaitingCorrections(repository), ApproveWaitingCorrection(repository), TurnDownWaitingCorrection(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(AdminCorrectionsIntent.Start) }
    AdminCorrectionsScreen(state, store::onIntent, onBack)
}

/** Corrections faculty asked for, to approve or turn down. */
@Composable
fun AdminCorrectionsScreen(state: AdminCorrectionsState, onIntent: (AdminCorrectionsIntent) -> Unit, onBack: () -> Unit) {
    ScreenColumn("Corrections to approve", "Asked for by faculty", onBack) {
        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state.waiting == null && state.problem == null) Text("Loading…")
        if (state.waiting?.isEmpty() == true) Text("Nothing is waiting for you.")
        for (correction in state.waiting.orEmpty()) AppCard {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${correction.student ?: "An unnamed sheet"} · ${correction.key}", style = MaterialTheme.typography.titleMedium)
                Text("${correction.className} · asked by ${correction.requestedBy}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Score ${correction.scoreBefore} to ${correction.scoreAfter} of ${correction.total}", style = MaterialTheme.typography.bodyLarge)
                Text(describeChanges(correction.items), style = MaterialTheme.typography.bodyMedium)
                Text("Reason: ${reasonLabel(correction.reasonCode)}" + (correction.reasonNote?.let { ". $it" } ?: ""), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onIntent(AdminCorrectionsIntent.Approve(correction)) }) { Text("Approve") }
                    TextButton(onClick = { onIntent(AdminCorrectionsIntent.AskTurnDown(correction)) }) { Text("Turn down") }
                }
            }
        }
    }
    state.turningDown?.let { turnDown ->
        AlertDialog(
            onDismissRequest = { onIntent(AdminCorrectionsIntent.Cancel) },
            title = { Text("Turn down this correction?") },
            text = { OutlinedTextField(turnDown.reason, { onIntent(AdminCorrectionsIntent.ChangeReason(it)) }, label = { Text("Why") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { Button(onClick = { onIntent(AdminCorrectionsIntent.ConfirmTurnDown) }, enabled = turnDown.canConfirm) { Text("Turn down") } },
            dismissButton = { TextButton(onClick = { onIntent(AdminCorrectionsIntent.Cancel) }) { Text("Cancel") } },
        )
    }
}
