package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.ui.theme.status

/** Makes the Exceptions store and collects it; the screen itself is stateless. */
@Composable
fun SuperadminOverridesHost(api: SchoolApi, onBack: () -> Unit) {
    val store = rememberScreenStore("superadminOverrides") { scope ->
        val repository = SuperadminOverridesServerRepository(api)
        SuperadminOverridesStore(SuperadminOverridesLoad(repository), SuperadminOverridesLoadChoices(repository), SuperadminOverridesSave(repository), SuperadminOverridesRemove(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(SuperadminOverridesIntent.Start) }
    SuperadminOverridesScreen(state, store::onIntent, onBack)
}

/** The superadmin's switches for one subject, class or teacher: a header that explains them, filter chips, a card per exception, and a dialog to add one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuperadminOverridesScreen(state: SuperadminOverridesState, onIntent: (SuperadminOverridesIntent) -> Unit, onBack: () -> Unit) {
    ScreenColumn("Exceptions", "Switches for one subject, class or teacher", onBack) {
        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("override:problem")) }
        state.notice?.let { Text(it, color = MaterialTheme.status.good, modifier = Modifier.testTag("override:notice")) }
        HeaderCard(state, onIntent)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (filter in SuperadminOverridesFilter.entries) {
                FilterChip(state.filter == filter, { onIntent(SuperadminOverridesIntent.PickFilter(filter)) }, label = { Text(filter.label) }, colors = brandChipColors(), modifier = Modifier.testTag("override:filter:${filter.name}"))
            }
        }
        if (state.entries == null && state.problem == null) Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.entries != null) {
            val visible = state.visible
            if (visible.isEmpty()) Text(superadminOverridesEmptyLine(state.filter), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("override:empty"))
            for (entry in visible) OverrideCard(entry, !state.working, onIntent)
        }
    }
    state.draft?.let { draft -> AddDialog(draft, state, onIntent) }
}

@Composable
private fun HeaderCard(state: SuperadminOverridesState, onIntent: (SuperadminOverridesIntent) -> Unit) {
    AppCard(Modifier.fillMaxWidth(), container = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.weight(1f))
                val count = state.entries?.size
                if (count != null) Text(if (count == 1) "1 exception" else "$count exceptions", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.testTag("override:count"))
            }
            Text(SUPERADMIN_OVERRIDES_EXPLANATION, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Button(onClick = { onIntent(SuperadminOverridesIntent.OpenAdd) }, enabled = !state.working, modifier = Modifier.testTag("override:add")) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Text("  Add exception")
            }
        }
    }
}

private fun scopeIcon(type: SuperadminOverridesScopeType?): ImageVector = when (type) {
    SuperadminOverridesScopeType.Subject -> Icons.Rounded.School
    SuperadminOverridesScopeType.Class -> Icons.Rounded.Groups
    else -> Icons.Rounded.Person
}

@Composable
private fun OverrideCard(entry: SuperadminOverridesEntry, enabled: Boolean, onIntent: (SuperadminOverridesIntent) -> Unit) {
    AppCard(Modifier.fillMaxWidth().testTag("override:${entry.id}")) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(capabilityLabel(entry.capability), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                StateChip(entry.allowed)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(scopeIcon(entry.scopeType), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(superadminOverridesScopeText(entry.scopeType, entry.scope.name), style = MaterialTheme.typography.bodyMedium)
            }
            Text(superadminOverridesSentence(entry), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            entry.reason?.takeIf { it.isNotBlank() }?.let { Text("“$it”", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic) }
            TextButton(onClick = { onIntent(SuperadminOverridesIntent.Remove(entry.id)) }, enabled = enabled, modifier = Modifier.testTag("override:${entry.id}:remove")) {
                Text("Remove", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** Off in red, On in green. */
@Composable
private fun StateChip(allowed: Boolean) {
    val container = if (allowed) MaterialTheme.status.goodContainer else MaterialTheme.colorScheme.errorContainer
    val content = if (allowed) MaterialTheme.status.onGoodContainer else MaterialTheme.colorScheme.onErrorContainer
    Box(Modifier.clip(RoundedCornerShape(50)).background(container).padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text(if (allowed) "On" else "Off", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = content)
    }
}

/** The dialog to add an exception. Save waits until a switch and a target are chosen; the first problem is shown. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddDialog(draft: SuperadminOverridesDraft, state: SuperadminOverridesState, onIntent: (SuperadminOverridesIntent) -> Unit) {
    val problem = superadminOverridesProblem(draft)
    val targets = state.choices?.of(draft.scopeType).orEmpty()
    AlertDialog(
        onDismissRequest = { onIntent(SuperadminOverridesIntent.CancelDraft) },
        title = { Text("Add exception") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("What to switch", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (capability in SUPERADMIN_OVERRIDES_CAPABILITIES) {
                        FilterChip(draft.capability == capability, { onIntent(SuperadminOverridesIntent.ChangeDraft(draft.copy(capability = capability))) }, label = { Text(capabilityLabel(capability)) }, colors = brandChipColors(), modifier = Modifier.testTag("override:capability:$capability"))
                    }
                }
                Text("For", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (type in SuperadminOverridesScopeType.entries) {
                        // A different kind of target empties the pick, so a class is never saved as a subject.
                        FilterChip(draft.scopeType == type, { onIntent(SuperadminOverridesIntent.ChangeDraft(draft.copy(scopeType = type, target = if (draft.scopeType == type) draft.target else null))) }, label = { Text(type.label) }, colors = brandChipColors(), modifier = Modifier.testTag("override:scope:${type.name}"))
                    }
                }
                when {
                    state.choicesLoading -> Text("Loading the list…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    targets.isEmpty() && state.choices != null -> Text("There is no ${draft.scopeType.noun} to choose from.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (target in targets) {
                            val picked = draft.target?.id == target.id
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (picked) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .clickable { onIntent(SuperadminOverridesIntent.ChangeDraft(draft.copy(target = target))) }.padding(horizontal = 10.dp, vertical = 8.dp).testTag("override:target:${target.id}"),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                                Text(target.name, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                Text("Setting", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(!draft.allowed, { onIntent(SuperadminOverridesIntent.ChangeDraft(draft.copy(allowed = false))) }, label = { Text("Off") }, colors = brandChipColors(), modifier = Modifier.testTag("override:setting:off"))
                    FilterChip(draft.allowed, { onIntent(SuperadminOverridesIntent.ChangeDraft(draft.copy(allowed = true))) }, label = { Text("On") }, colors = brandChipColors(), modifier = Modifier.testTag("override:setting:on"))
                }
                OutlinedTextField(
                    draft.reason, { onIntent(SuperadminOverridesIntent.ChangeDraft(draft.copy(reason = it))) }, label = { Text("Reason (optional)") }, enabled = !draft.allowed,
                    supportingText = { Text(superadminOverridesReasonHint(draft)) }, minLines = 2, maxLines = 3, modifier = Modifier.fillMaxWidth().testTag("override:reason"),
                )
                (state.draftProblem ?: problem)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("override:draftProblem")) }
            }
        },
        confirmButton = { Button(onClick = { onIntent(SuperadminOverridesIntent.SaveDraft) }, enabled = problem == null && !state.working, modifier = Modifier.testTag("override:save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = { onIntent(SuperadminOverridesIntent.CancelDraft) }) { Text("Cancel") } },
    )
}
