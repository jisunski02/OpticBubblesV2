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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.launch

/**
 * Who may change a school key, as the school's server knows it: [load] asks who may (and who could be added), [change] names a faculty member or takes them off
 * and says who may now (null if the school refused or can't be reached).
 */
class KeyFacultyAccess(
    val load: suspend () -> KeyFacultyChoices?,
    val change: suspend (personId: String, named: Boolean) -> KeyFacultyChoices?,
)

/**
 * A school key as an admin or the superadmin sees it: only looking. They can read the answers, preview the sheet, read the edit history and choose which faculty may
 * change the key; the faculty who own it are the only ones who change it.
 */
@Composable
internal fun SchoolKeyView(
    name: String, spec: SheetSpec, answered: Int, passingMarkText: String, note: String,
    onLookAtAnswers: () -> Unit, onPreview: () -> Unit, onHistory: (() -> Unit)?, faculty: KeyFacultyAccess?, onBack: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar(name.ifBlank { "Answer key" }, subtitle = spec.summary, onBack = onBack) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item {
                AppCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Answers", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (answered == spec.questions) "All ${spec.questions} items have an answer. $passingMarkText" else "$answered of ${spec.questions} items have an answer. $passingMarkText",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = onLookAtAnswers, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Icon(Icons.Rounded.GridOn, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Look at the answers")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onPreview, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Visibility, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Preview answers", maxLines = 1)
                            }
                            if (onHistory != null) OutlinedButton(onClick = onHistory, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.History, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Edit history", maxLines = 1)
                            }
                        }
                    }
                }
            }
            if (faculty != null) item { KeyFacultyCard(faculty) }
        }
    }
}

/** Who may change the key: the faculty member who made it, those the admin named (each can be taken off), and the other faculty of the subject who can be added. */
@Composable
private fun KeyFacultyCard(access: KeyFacultyAccess) {
    var people by remember { mutableStateOf<KeyFacultyChoices?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(access) {
        val loaded = access.load()
        people = loaded
        failed = loaded == null
    }
    fun change(personId: String, named: Boolean) {
        busy = true
        scope.launch {
            val now = try { access.change(personId, named) } finally { busy = false }
            if (now != null) { people = now; failed = false } else failed = true
        }
    }
    AppCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Who can change this key", style = MaterialTheme.typography.titleMedium)
            Text(
                "The faculty member who made it, and anyone you add here. Everyone else only looks. Each change they make is recorded.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val current = people
            if (current == null && !failed) Text("Loading…", style = MaterialTheme.typography.bodySmall)
            if (failed) Text("Couldn't reach your school. Try again in a moment.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            if (current != null) {
                Text("${current.owner ?: "The person who made it"} (made it)", style = MaterialTheme.typography.bodyMedium)
                for (person in current.named) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(person.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { change(person.id, false) }, enabled = !busy) { Text("Remove") }
                }
                if (current.available.isNotEmpty()) {
                    Text("Add another faculty member of this subject", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
                    for (person in current.available) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(person.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { change(person.id, true) }, enabled = !busy) { Text("Add") }
                    }
                } else Text("Nobody else teaches this subject yet. Assign faculty to the subject under Subjects and classes first.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
