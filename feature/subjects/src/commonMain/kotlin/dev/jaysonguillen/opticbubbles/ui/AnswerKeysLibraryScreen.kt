package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository

/** Makes the Answer keys store and collects it; the screen itself is stateless. */
@Composable
fun AnswerKeysLibraryHost(repo: Repository, onOpenKey: (subjectId: Long, keyId: Long) -> Unit, onNewKey: (subjectId: Long) -> Unit, onBack: () -> Unit) {
    val store = rememberScreenStore("answerKeysLibrary") { scope -> AnswerKeysLibraryStore(ObserveAnswerKeysLibrary(AnswerKeysLibraryLocalRepository(repo)), scope) }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(AnswerKeysLibraryIntent.Start) }
    AnswerKeysLibraryScreen(state, store::onIntent, onOpenKey, onNewKey, onBack)
}

/** Every answer key, by subject. A key belongs to one subject and each exam has its own, so the names inside a subject are all different. */
@Composable
fun AnswerKeysLibraryScreen(
    state: AnswerKeysLibraryState,
    onIntent: (AnswerKeysLibraryIntent) -> Unit,
    onOpenKey: (subjectId: Long, keyId: Long) -> Unit,
    onNewKey: (subjectId: Long) -> Unit,
    onBack: () -> Unit,
) {
    val mayMake = allowed(Capabilities.MANAGE_KEYS)
    val scheme = MaterialTheme.colorScheme
    Scaffold(
        containerColor = scheme.background,
        topBar = { OpticTopBar("Answer keys", subtitle = "One key for each exam, grouped by subject", onBack = onBack) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.keyCount > 4) item {
                OutlinedTextField(
                    state.search, { onIntent(AnswerKeysLibraryIntent.Search(it)) },
                    Modifier.fillMaxWidth().testTag("keys-search"), singleLine = true, placeholder = { Text("Find a key or subject") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                )
            }
            if (state.loaded && state.subjects.isEmpty()) item {
                EmptyState(Icons.Rounded.Checklist, "No subjects yet", "Answer keys belong to a subject. When you have one, its keys are listed here.", Modifier.fillMaxWidth())
            }
            for (group in state.shown) {
                item(key = "s${group.subject.id}") {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(group.subject.name, size = 36.dp, square = true)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(group.subject.name, style = MaterialTheme.typography.titleMedium)
                            Text("${group.keys.size} answer key${if (group.keys.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                        if (mayMake) TextButton(onClick = { onNewKey(group.subject.id) }, modifier = Modifier.testTag("keys-new:${group.subject.id}")) {
                            Icon(Icons.Rounded.Add, null)
                            Text("New key")
                        }
                    }
                }
                if (group.keys.isEmpty()) item(key = "e${group.subject.id}") {
                    Text("No answer keys in this subject yet.", Modifier.padding(start = 48.dp), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                items(group.keys, key = { "k${it.id}" }) { answerKey -> KeyRow(answerKey) { onOpenKey(group.subject.id, answerKey.id) } }
            }
        }
    }
}

@Composable
private fun KeyRow(answerKey: AnswerKey, onClick: () -> Unit) {
    AppCard(Modifier.fillMaxWidth().testTag("keys-key:${answerKey.id}"), onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(answerKey.name, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoPill(answerKey.spec.summary)
                    if (answerKey.isComplete) InfoPill("Ready") else WarnPill("Answers missing")
                }
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
