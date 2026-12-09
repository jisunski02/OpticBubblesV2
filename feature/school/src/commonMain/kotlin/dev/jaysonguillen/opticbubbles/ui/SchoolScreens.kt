package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.signInProblem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.network.Capability
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Turns a failure into a line to show. */
fun schoolProblem(failure: Throwable): String = signInProblem(failure)

/** The school area. What is on it depends on the role: the people for an admin, the people and what each role may do for a superadmin. */
@Composable
fun SchoolHubScreen(role: String, schoolName: String, onOpen: (SchoolArea) -> Unit, onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar(schoolName, subtitle = "${roleLabel(role)} tools", onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (area in schoolAreasFor(role)) {
                val (title, text) = when (area) {
                    SchoolArea.People -> "People" to if (canManageAccounts(role)) "Invite admins and faculty, switch accounts off or on, and sign people out." else "Invite faculty and see who is in your school."
                    SchoolArea.Permissions -> "What each role may do" to "Switch what faculty, admins and students are allowed to do, and what needs an admin's approval."
                }
                AppCard(Modifier.clickable { onOpen(area) }) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private class Loaded(val users: List<SchoolUser>, val invitations: List<PendingInvitation>)

/** The people of the school and the invitations waiting. A superadmin can also switch accounts off and on and sign them out. */
@Composable
fun PeopleScreen(api: SchoolApi, myRole: String, onBack: () -> Unit) {
    var reload by remember { mutableStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    var inviting by remember { mutableStateOf(false) }
    var disabling by remember { mutableStateOf<SchoolUser?>(null) }
    val scope = rememberCoroutineScope()
    val loaded by produceState<Loaded?>(null, reload) {
        value = try {
            Loaded(api.users(), api.invitations())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            problem = schoolProblem(failure)
            null
        }
    }
    fun act(action: suspend () -> Unit) {
        scope.launch {
            try { action(); problem = null; reload++ } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) { problem = schoolProblem(failure) }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("People", subtitle = "Your school's accounts", onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = { inviting = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Invite someone") }
            val data = loaded
            if (data == null && problem == null) Text("Loading…")
            if (data != null) {
                if (data.invitations.isNotEmpty()) {
                    Text("Invitations waiting", style = MaterialTheme.typography.titleSmall)
                    for (invitation in data.invitations) AppCard {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(invitation.email, style = MaterialTheme.typography.bodyLarge)
                                Text("${roleLabel(invitation.role)} · ${invitation.status}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { act { api.cancelInvitation(invitation.id) } }) { Text("Cancel") }
                        }
                    }
                }
                Text("People", style = MaterialTheme.typography.titleSmall)
                for (person in data.users) AppCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(person.name, style = MaterialTheme.typography.bodyLarge)
                        Text("${person.email} · ${roleLabel(person.role)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(statusLine(person), style = MaterialTheme.typography.labelMedium, color = if (person.status == "active") MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                        if (canManageAccounts(myRole) && person.role != "superadmin") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (person.status == "active") {
                                OutlinedButton(onClick = { disabling = person }) { Text("Switch off") }
                                OutlinedButton(onClick = { act { api.signOutEverywhere(person.id) } }) { Text("Sign out everywhere") }
                            } else if (person.status == "disabled") {
                                OutlinedButton(onClick = { act { api.enable(person.id) } }) { Text("Switch on") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (inviting) InviteDialog(rolesThatCanBeInvitedBy(myRole), onDismiss = { inviting = false }) { email, role ->
        inviting = false
        act { api.invite(email, role) }
    }
    disabling?.let { person ->
        ReasonDialog(person.name, onDismiss = { disabling = null }) { reason ->
            disabling = null
            act { api.disable(person.id, reason) }
        }
    }
}

fun statusLine(person: SchoolUser): String = when (person.status) {
    "active" -> if (person.lastLoginAt == null) "Active · hasn't signed in yet" else "Active · last signed in ${person.lastLoginAt.take(10)}"
    "disabled" -> "Switched off"
    else -> person.status.replaceFirstChar { it.uppercase() }
}

@Composable
private fun InviteDialog(roles: List<String>, onDismiss: () -> Unit, onInvite: (String, String) -> Unit) {
    var email by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(roles.firstOrNull() ?: "faculty") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Invite someone") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("They get an emailed code to set a password and join.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (option in roles) FilterChip(selected = role == option, onClick = { role = option }, label = { Text(roleLabel(option)) })
                }
            }
        },
        confirmButton = { Button(onClick = { onInvite(email, role) }, enabled = email.contains('@')) { Text("Send invitation") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ReasonDialog(name: String, onDismiss: () -> Unit, onConfirm: (String?) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Switch off $name?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("They are signed out everywhere at once and can't sign in again until you switch them back on.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(reason, { reason = it }, label = { Text("Reason (optional)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(onClick = { onConfirm(reason) }) { Text("Switch off") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private val EDITABLE_ROLES = listOf("faculty", "admin", "student")
private val CAPABILITY_IDS = listOf(
    Capabilities.MANAGE_KEYS, Capabilities.MANAGE_STUDENTS, Capabilities.CORRECT_SCORES,
    Capabilities.SET_PASSING_MARKS, Capabilities.RELEASE_RESULTS, Capabilities.SHOW_MARKED_SHEETS,
)

/** What each role may do. Changing one reaches everyone with that role at their next check with the server. A superadmin always can do everything. */
@Composable
fun PermissionsScreen(api: SchoolApi, onBack: () -> Unit) {
    var reload by remember { mutableStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val matrix by produceState<Map<String, Map<String, Capability>>?>(null, reload) {
        value = try { api.capabilities() } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) { problem = schoolProblem(failure); null }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("What each role may do", subtitle = "Faculty, admins and students", onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val data = matrix
            if (data == null && problem == null) Text("Loading…")
            if (data != null) for (role in EDITABLE_ROLES) AppCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(roleLabel(role), style = MaterialTheme.typography.titleMedium)
                    for (id in CAPABILITY_IDS) {
                        val current = data[role]?.get(id) ?: Capability(false)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(capabilityLabel(id), style = MaterialTheme.typography.bodyMedium)
                                if (current.allowed && id == Capabilities.MANAGE_KEYS) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Switch(current.requiresApproval, { value -> change(scope, api, role, id, true, value, { problem = it }) { reload++ } })
                                        Text("  needs an admin's approval", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            Switch(current.allowed, { value -> change(scope, api, role, id, value, current.requiresApproval, { problem = it }) { reload++ } })
                        }
                    }
                }
            }
        }
    }
}

private fun change(scope: kotlinx.coroutines.CoroutineScope, api: SchoolApi, role: String, id: String, allowed: Boolean, approval: Boolean, onProblem: (String?) -> Unit, done: () -> Unit) {
    scope.launch {
        try {
            api.setCapability(role, id, allowed, approval)
            onProblem(null)
            done()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            onProblem(schoolProblem(failure))
        }
    }
}
