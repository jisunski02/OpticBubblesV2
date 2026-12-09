package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.Repository

/**
 * Pick the answer key once, then either scan a whole class (sheets are named afterwards) or one student's sheet.
 * [onStart] gets a null student for the whole-class batch.
 */
@Composable
fun ScanSetupScreen(
    repo: Repository, subjectId: Long, classId: Long, onStart: (studentId: Long?, keyId: Long) -> Unit, onBack: () -> Unit,
) {
    val students by remember(classId) { repo.students(classId) }.collectAsState(emptyList())
    val keys by remember(subjectId) { repo.keys(subjectId) }.collectAsState(emptyList())
    var keyId by remember { mutableStateOf<Long?>(null) }
    var wholeClass by remember { mutableStateOf(true) }
    var studentId by remember { mutableStateOf<Long?>(null) }
    val ready = keyId != null && (wholeClass || studentId != null)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("Scan sheets", subtitle = "Choose the exam, then how to scan", onBack = onBack) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
                Button(
                    enabled = ready,
                    onClick = { onStart(if (wholeClass) null else studentId, keyId!!) },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp),
                ) {
                    Icon(scanIcon(), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            keyId == null -> "Pick an answer key"
                            !wholeClass && studentId == null -> "Pick a student"
                            else -> if (LocalScanFromFiles.current) "Choose pictures to scan" else "Open camera"
                        },
                    )
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { SectionTitle("1 · Answer key") }
            if (keys.isEmpty()) item {
                EmptyState(Icons.Rounded.Checklist, "No answer keys yet", "Create an answer key for this subject first.", Modifier.fillMaxWidth())
            }
            items(keys, key = { "k${it.id}" }) { k ->
                ChoiceCard(selected = keyId == k.id, enabled = k.isComplete, onClick = { keyId = k.id }) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(k.name, style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            InfoPill(k.spec.summary)
                            if (!k.isComplete) WarnPill("Finish the answers first")
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(8.dp)); SectionTitle("2 · How many sheets?") }
            item {
                ChoiceCard(selected = wholeClass, onClick = { wholeClass = true }) {
                    Icon(Icons.Rounded.Groups, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("A whole class", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Scan sheet after sheet, in any order. As each one is read, say whose it is, and it saves.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                ChoiceCard(selected = !wholeClass, onClick = { wholeClass = false }) {
                    Icon(Icons.Rounded.Person, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("One student", style = MaterialTheme.typography.titleMedium)
                        Text("Pick the student first, scan once and review the score.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (!wholeClass) {
                item { Spacer(Modifier.height(4.dp)); SectionTitle("Student") }
                if (students.isEmpty()) item {
                    EmptyState(Icons.Rounded.Groups, "No students yet", "Add students in this subject first, or scan a whole class instead.", Modifier.fillMaxWidth())
                }
                items(students, key = { "s${it.id}" }) { s ->
                    ChoiceCard(selected = studentId == s.id, onClick = { studentId = s.id }) {
                        Avatar(s.name, size = 40.dp)
                        Text(s.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceCard(selected: Boolean, onClick: () -> Unit, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    AppCard(
        Modifier.fillMaxWidth(),
        onClick = if (enabled) onClick else null,
        container = if (selected) scheme.primaryContainer.copy(alpha = 0.5f) else scheme.surfaceContainerLowest,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            content()
            Icon(
                if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                null,
                tint = if (selected) scheme.primary else scheme.outline.copy(alpha = if (enabled) 1f else 0.4f),
            )
        }
    }
}
