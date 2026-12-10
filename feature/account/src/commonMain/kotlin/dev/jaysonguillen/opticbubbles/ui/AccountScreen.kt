package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.network.SessionManager

/** Who is signed in to the school's server and what they may do, with a way to sign out. (Signed out, the app shows [SignInHost] instead.) */
@Composable
fun AccountHost(session: SessionManager, repository: Repository, onBack: () -> Unit) {
    val signInStore = rememberScreenStore("account-sign-in") { scope -> accountSignInStore(session, scope) }
    val signedInStore = rememberScreenStore("account-signed-in") { scope ->
        val accountRepository = SessionAccountSignedInRepository(session, repository)
        AccountSignedInStore(
            accountRepository.currentSession(), accountRepository.sessionChanges(), accountRepository.uploadCounts(),
            RefreshAccount(accountRepository), SignOutOfAccount(accountRepository), DownloadMyClasses(accountRepository), SendWaitingScans(accountRepository), RetryRefusedScans(accountRepository), scope,
        )
    }
    val signInState by signInStore.state.collectAsState()
    val signedInState by signedInStore.state.collectAsState()
    LaunchedEffect(signInStore, signedInStore) {
        signInStore.onIntent(AccountSignInIntent.Start)
        signedInStore.onIntent(AccountSignedInIntent.Start)
    }
    AccountScreen(signInState, signedInState, signInStore::onIntent, signedInStore::onIntent, onBack)
}

private fun accountSignInStore(session: SessionManager, scope: kotlinx.coroutines.CoroutineScope): AccountSignInStore {
    val accountRepository = SessionAccountSignInRepository(session)
    return AccountSignInStore(accountRepository.currentSession(), accountRepository.sessionChanges(), SignInToSchool(accountRepository), AcceptSchoolInvitation(accountRepository), scope)
}

@Composable
fun AccountScreen(
    signInState: AccountSignInState,
    signedInState: AccountSignedInState,
    onSignInIntent: (AccountSignInIntent) -> Unit,
    onSignedInIntent: (AccountSignedInIntent) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("School account", subtitle = "Your sign-in", onBack = onBack) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (val current = signInState.session) {
                is AccountSessionView.SignedOut -> {
                    AccountSignInForm(signInState, onSignInIntent, current.notice)
                    AccountInvitationForm(signInState, onSignInIntent)
                }
                is AccountSessionView.SignedIn -> AccountSignedInContent(current, signedInState, onSignedInIntent)
            }
        }
    }
}

@Composable
private fun AccountSignInForm(state: AccountSignInState, onIntent: (AccountSignInIntent) -> Unit, notice: String?) {
    val prefill = LocalSignInPrefill.current
    var server by remember { mutableStateOf(prefill.server) }
    var school by remember { mutableStateOf(prefill.school) }
    var email by remember { mutableStateOf(prefill.email) }
    var password by remember { mutableStateOf(prefill.password) }
    val working = state.working
    val ready = server.isNotBlank() && school.isNotBlank() && email.isNotBlank() && password.isNotEmpty() && !working

    AppCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Sign in to your school", style = MaterialTheme.typography.titleMedium)
            Text(
                "Your school gives you the server address, a school name and an account.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            (notice ?: state.problem)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), label = { Text("Server address") }, placeholder = { Text("https://school.example") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            OutlinedTextField(school, { school = it }, Modifier.fillMaxWidth(), label = { Text("School") }, singleLine = true)
            OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            PasswordField(password, { password = it }, "Password")
            Button(
                onClick = { onIntent(AccountSignInIntent.SignIn(server, school, email, password)) },
                enabled = ready,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(if (working) "Signing in…" else "Sign in") }
        }
    }
}

@Composable
private fun AccountSignedInContent(session: AccountSessionView.SignedIn, state: AccountSignedInState, onIntent: (AccountSignedInIntent) -> Unit) {
    AppCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(session.schoolName, style = MaterialTheme.typography.titleLarge)
            Text(session.personLine, style = MaterialTheme.typography.bodyLarge)
            Text(session.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(session.serverUrl, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (session.offline) {
                Text("Offline: showing what was saved the last time you were connected.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            session.statusProblem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        }
    }
    AppCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("What you can do", style = MaterialTheme.typography.titleMedium)
            if (session.capabilityLines.isEmpty()) Text("Nothing has been switched on for you.", style = MaterialTheme.typography.bodyMedium)
            for (line in session.capabilityLines) Text(line, style = MaterialTheme.typography.bodyMedium)
        }
    }
    AccountDownloadCard(state, onIntent, enabled = !session.offline)
    AccountUploadCard(state, onIntent)
    state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    OutlinedButton(
        onClick = { onIntent(AccountSignedInIntent.Refresh) },
        enabled = !state.refreshing,
        modifier = Modifier.fillMaxWidth().height(48.dp),
    ) { Text("Refresh") }
    Button(onClick = { onIntent(AccountSignedInIntent.SignOut) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Sign out") }
}

/** Brings the teacher's classes, students and answer keys from the school onto this device. */
@Composable
private fun AccountDownloadCard(state: AccountSignedInState, onIntent: (AccountSignedInIntent) -> Unit, enabled: Boolean) {
    AppCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Your school's classes", style = MaterialTheme.typography.titleMedium)
            Text(
                "Brings your subjects, this school year's classes with their students, and the approved answer keys onto this device. It only adds and updates; nothing you made here is changed or removed.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.downloadReport?.let { Text(it, color = if (state.downloadFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium) }
            Button(
                onClick = { onIntent(AccountSignedInIntent.DownloadClasses) },
                enabled = enabled && !state.downloading,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(if (state.downloading) "Downloading…" else "Download my classes") }
        }
    }
}

/** The scans waiting to go to the school, with a way to send them now or to try again the ones the server refused. */
@Composable
private fun AccountUploadCard(state: AccountSignedInState, onIntent: (AccountSignedInIntent) -> Unit) {
    val current = state.uploads ?: return
    if (current.waiting == 0 && current.failed == 0 && state.sendReport == null) return
    AppCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Scans for your school", style = MaterialTheme.typography.titleMedium)
            Text(uploadStatus(current.waiting, current.failed), style = MaterialTheme.typography.bodyMedium)
            current.firstError?.let { Text("The school said: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            state.sendReport?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Button(
                onClick = { onIntent(AccountSignedInIntent.SendNow) },
                enabled = !state.sending && current.waiting > 0,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(if (state.sending) "Sending…" else "Send now") }
            if (current.failed > 0) OutlinedButton(onClick = { onIntent(AccountSignedInIntent.RetryRefused) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Try the refused ones again") }
        }
    }
}

fun uploadStatus(waiting: Int, failed: Int): String = buildList {
    if (waiting > 0) add("$waiting ${if (waiting == 1) "scan is" else "scans are"} waiting to be sent.")
    if (failed > 0) add("$failed ${if (failed == 1) "scan was" else "scans were"} refused by the school and ${if (failed == 1) "is" else "are"} kept on this device.")
    if (isEmpty()) add("Everything has been sent.")
}.joinToString(" ")

/** For someone invited to a school: the emailed code, a name and a password make the account. They sign in with it afterwards. */
@Composable
private fun AccountInvitationForm(state: AccountSignInState, onIntent: (AccountSignInIntent) -> Unit) {
    var server by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val working = state.invitationWorking
    val report = state.invitationReport
    AppCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Were you invited?", style = MaterialTheme.typography.titleMedium)
            if (!state.invitationOpen) {
                Text("Your school emails you a code. Use it to choose a password and join.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { onIntent(AccountSignInIntent.OpenInvitation) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("I have an invitation code") }
            } else {
                report?.let { Text(it, color = if (state.invitationFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
                OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), label = { Text("Server address") }, placeholder = { Text("https://school.example") }, singleLine = true)
                OutlinedTextField(code, { code = it }, Modifier.fillMaxWidth(), label = { Text("Invitation code") }, singleLine = true)
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Your name") }, singleLine = true)
                PasswordField(password, { password = it }, "Choose a password")
                Button(
                    onClick = { onIntent(AccountSignInIntent.AcceptInvitation(server, code, name, password)) },
                    enabled = !working && server.isNotBlank() && code.isNotBlank() && name.isNotBlank() && password.length >= 8,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Text(if (working) "Joining…" else "Join my school") }
            }
            if (!state.invitationOpen) report?.let { Text(it, color = if (state.invitationFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
        }
    }
}

/**
 * The first screen of the app, and the only one until someone signs in: the app does nothing without a school account, because the school's server is
 * where its classes, students, answer keys and results live.
 */
@Composable
fun SignInHost(session: SessionManager) {
    val store = rememberScreenStore("sign-in") { scope -> accountSignInStore(session, scope) }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(AccountSignInIntent.Start) }
    SignInScreen(state, store::onIntent)
}

@Composable
fun SignInScreen(state: AccountSignInState, onIntent: (AccountSignInIntent) -> Unit) {
    val notice = (state.session as? AccountSessionView.SignedOut)?.notice
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("OpticBubbles", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Text("Sign in to your school to start.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AccountSignInForm(state, onIntent, notice)
        AccountInvitationForm(state, onIntent)
    }
}

/** A password box with an eye to show what was typed, or hide it again. Starts hidden. */
@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, label: String) {
    var shown by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange,
        // Said aloud by a screen reader, and what the tests look at.
        Modifier.fillMaxWidth().semantics { stateDescription = if (shown) "Password shown" else "Password hidden" },
        label = { Text(label) }, singleLine = true,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { shown = !shown }) {
                Icon(if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = if (shown) "Hide password" else "Show password")
            }
        },
    )
}
