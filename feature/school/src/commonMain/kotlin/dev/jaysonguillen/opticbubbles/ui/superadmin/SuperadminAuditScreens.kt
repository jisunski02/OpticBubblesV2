package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Who did what and when, newest first, with a check that the record hasn't been changed afterwards. */
@Composable
fun SuperadminAuditHost(api: SchoolApi, onBack: () -> Unit) {
    val store = rememberScreenStore("audit") { scope ->
        val repository = SuperadminAuditServerRepository(api)
        SuperadminAuditStore(LoadAuditPage(repository), VerifyAuditRecord(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(SuperadminAuditIntent.Start) }
    SuperadminAuditScreen(state, store::onIntent, onBack)
}

@Composable
fun SuperadminAuditScreen(state: SuperadminAuditState, onIntent: (SuperadminAuditIntent) -> Unit, onBack: () -> Unit) {
    ScreenColumn("Activity log", "Newest first", onBack) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((prefix, label) in AUDIT_FILTERS) FilterChip(selected = state.filter == prefix, onClick = { onIntent(SuperadminAuditIntent.PickFilter(prefix)) }, label = { Text(label) })
        }
        OutlinedButton(onClick = { onIntent(SuperadminAuditIntent.Verify) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Check that nothing was changed") }
        state.check?.let { Text(auditCheckLine(it), color = if (it.intact) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state.loading && state.lines.isEmpty()) Text("Loading…")
        for (line in state.lines) AppCard {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(line.summary, style = MaterialTheme.typography.bodyMedium)
                Text("${line.actor} · ${line.at.replace('T', ' ').removeSuffix("Z")} · ${line.action}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (state.nextBefore != null) OutlinedButton(onClick = { onIntent(SuperadminAuditIntent.LoadMore) }, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text(if (state.loading) "Loading…" else "Older entries") }
    }
}
