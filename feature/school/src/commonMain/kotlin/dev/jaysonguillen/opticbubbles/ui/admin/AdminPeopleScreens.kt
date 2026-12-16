package dev.jaysonguillen.opticbubbles.ui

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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.ui.theme.status
import kotlinx.coroutines.delay

/** How often who is online is asked for again while the People screen is on screen. */
const val PEOPLE_REFRESH_MILLIS = 15_000L

/** The people of the school and the invitations waiting. A superadmin can also switch accounts off and on and sign them out. */
@Composable
fun AdminPeopleHost(api: SchoolApi, myRole: String, myId: String, onBack: () -> Unit, refreshMillis: Long = PEOPLE_REFRESH_MILLIS) {
    val store = rememberScreenStore("people") { scope ->
        val repository = AdminPeopleServerRepository(api)
        AdminPeopleStore(
            LoadPeople(repository), LoadPeopleInvitations(repository), InvitePerson(repository), CancelPeopleInvitation(repository),
            SwitchOffPerson(repository), SwitchOnPerson(repository), SignOutPersonEverywhere(repository), scope, LoadPeopleDepartments(repository),
        )
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(AdminPeopleIntent.Start) }
    // Who is online changes by the minute, so the list asks again now and then, but only while the app is on screen: nothing is asked while the window is
    // minimized or the app is in the background, and it refreshes at once when the person comes back.
    val appActive = LocalAppActive.current
    var wasAway by remember { mutableStateOf(false) }
    LaunchedEffect(appActive, store) {
        if (!appActive) {
            wasAway = true
        } else {
            if (wasAway) { wasAway = false; store.onIntent(AdminPeopleIntent.Refresh) }
            while (true) { delay(refreshMillis); store.onIntent(AdminPeopleIntent.Refresh) }
        }
    }
    AdminPeopleScreen(state, myRole, myId, store::onIntent, onBack)
}

@Composable
fun AdminPeopleScreen(state: AdminPeopleState, myRole: String, myId: String, onIntent: (AdminPeopleIntent) -> Unit, onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("People", subtitle = "Your school's accounts", onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = { onIntent(AdminPeopleIntent.OpenInvite) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Invite someone") }
            val everyone = state.users
            val invited = state.invitations.orEmpty()
            if (everyone == null && state.problem == null) Text("Loading…")
            if (everyone != null) {
                if (invited.isNotEmpty()) {
                    Text("Invitations waiting", style = MaterialTheme.typography.titleSmall)
                    for (invitation in invited) AppCard {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(invitation.email, style = MaterialTheme.typography.bodyLarge)
                                Text("${roleLabel(invitation.role)} · ${invitation.status}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                invitation.department?.let { department -> Box(Modifier.padding(top = 4.dp)) { InfoPill(department.name, Icons.Rounded.Apartment) } }
                            }
                            TextButton(onClick = { onIntent(AdminPeopleIntent.CancelInvitation(invitation.id)) }) { Text("Cancel") }
                        }
                    }
                }
                // You are obviously part of your school, so you are not listed.
                val others = everyone.filter { it.id != myId }
                if (others.isEmpty()) Text("Nobody else is in your school yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                for (person in others) AppCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(person.name, style = MaterialTheme.typography.bodyLarge)
                        Text("${person.email} · ${roleLabel(person.role)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        person.department?.let { department -> Box(Modifier.testTag("person:department:${person.id}")) { InfoPill(department.name, Icons.Rounded.Apartment) } }
                        Text(
                            statusLine(person), style = MaterialTheme.typography.labelMedium,
                            color = when {
                                person.status != "active" -> MaterialTheme.colorScheme.error
                                person.online -> MaterialTheme.status.good
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        if (canManageAccounts(myRole) && person.role != "superadmin") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (person.status == "active") {
                                OutlinedButton(onClick = { onIntent(AdminPeopleIntent.AskSwitchOff(person)) }) { Text("Switch off") }
                                OutlinedButton(onClick = { onIntent(AdminPeopleIntent.SignOutEverywhere(person.id)) }) { Text("Sign out everywhere") }
                            } else if (person.status == "disabled") {
                                OutlinedButton(onClick = { onIntent(AdminPeopleIntent.SwitchOn(person.id)) }) { Text("Switch on") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.inviting) InviteDialog(rolesThatCanBeInvitedBy(myRole), state.departments, onDismiss = { onIntent(AdminPeopleIntent.CloseInvite) }) { email, role, departmentId -> onIntent(AdminPeopleIntent.Invite(email, role, departmentId)) }
    state.switchingOff?.let { person ->
        ReasonDialog(person.name, onDismiss = { onIntent(AdminPeopleIntent.CloseSwitchOff) }) { reason -> onIntent(AdminPeopleIntent.SwitchOff(person, reason)) }
    }
}

@Composable
private fun InviteDialog(roles: List<String>, departments: List<AdminDepartment>, onDismiss: () -> Unit, onInvite: (String, String, String?) -> Unit) {
    var email by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(roles.firstOrNull() ?: "faculty") }
    // A faculty member joins a department, so one must be picked; an admin has none.
    var departmentId by remember { mutableStateOf<String?>(departments.singleOrNull()?.id) }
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
                if (role == "faculty") {
                    if (departments.isEmpty()) Text("There is no department yet. The superadmin makes them.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (department in departments) FilterChip(
                            selected = departmentId == department.id, onClick = { departmentId = department.id }, label = { Text(department.name) },
                            leadingIcon = { Icon(Icons.Rounded.Apartment, null, Modifier.size(16.dp)) }, modifier = Modifier.testTag("invite:department:${department.id}"),
                        )
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onInvite(email, role, if (role == "faculty") departmentId else null) }, enabled = email.contains('@') && (role != "faculty" || departmentId != null), modifier = Modifier.testTag("invite:send")) { Text("Send invitation") } },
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
