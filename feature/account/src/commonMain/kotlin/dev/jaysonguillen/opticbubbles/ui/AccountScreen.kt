package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.signInProblem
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.network.Account
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.network.SessionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Who is signed in to the school's server and what they may do, with a way to sign out. (Signed out, the app shows [SignInScreen] instead.) */
@Composable
fun AccountScreen(session: SessionManager, repository: Repository, onBack: () -> Unit) {
    val state by session.state.collectAsState()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("School account", subtitle = "Your sign-in", onBack = onBack) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (val current = state) {
                is SessionState.SignedOut -> {
                    SignInForm(session, signedOutNotice(current.reason))
                    InvitationForm(session)
                }
                is SessionState.SignedIn -> SignedInCard(session, repository, current)
            }
        }
    }
}

@Composable
private fun SignInForm(session: SessionManager, notice: String?) {
    val prefill = LocalSignInPrefill.current
    var server by remember { mutableStateOf(prefill.server) }
    var school by remember { mutableStateOf(prefill.school) }
    var email by remember { mutableStateOf(prefill.email) }
    var password by remember { mutableStateOf(prefill.password) }
    var working by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ready = server.isNotBlank() && school.isNotBlank() && email.isNotBlank() && password.isNotEmpty() && !working

    AppCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Sign in to your school", style = MaterialTheme.typography.titleMedium)
            Text(
                "Your school gives you the server address, a school name and an account.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            (notice ?: problem)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), label = { Text("Server address") }, placeholder = { Text("https://school.example") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            OutlinedTextField(school, { school = it }, Modifier.fillMaxWidth(), label = { Text("School") }, singleLine = true)
            OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            PasswordField(password, { password = it }, "Password")
            Button(
                onClick = {
                    working = true
                    problem = null
                    scope.launch {
                        try {
                            session.signIn(server, school, email, password)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            problem = signInProblem(failure)
                        } finally {
                            working = false
                        }
                    }
                },
                enabled = ready,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(if (working) "Signing in…" else "Sign in") }
        }
    }
}

@Composable
private fun SignedInCard(session: SessionManager, repository: Repository, state: SessionState.SignedIn) {
    val account: Account = state.account
    var working by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AppCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(account.school.name, style = MaterialTheme.typography.titleLarge)
            Text("${account.user.name} · ${roleLabel(account.user.role)}", style = MaterialTheme.typography.bodyLarge)
            Text(account.user.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(state.serverUrl, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.offline) {
                Text("Offline: showing what was saved the last time you were connected.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            if (account.policy.status != "active") {
                Text("This account is ${account.policy.status}.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    AppCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("What you can do", style = MaterialTheme.typography.titleMedium)
            if (account.policy.capabilities.isEmpty()) Text("Nothing has been switched on for you.", style = MaterialTheme.typography.bodyMedium)
            for ((id, capability) in account.policy.capabilities.entries.sortedBy { it.key }.map { it.key to it.value }) {
                val note = when {
                    !capability.allowed -> "Off"
                    capability.requiresApproval -> "On, needs approval"
                    else -> "On"
                }
                Text("${capabilityLabel(id)}: $note", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    DownloadCard(session, repository, enabled = !state.offline)
    UploadCard(session, repository)
    problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    OutlinedButton(
        onClick = {
            working = true
            problem = null
            scope.launch {
                try {
                    session.refreshAccount()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    problem = signInProblem(failure)
                } finally {
                    working = false
                }
            }
        },
        enabled = !working,
        modifier = Modifier.fillMaxWidth().height(48.dp),
    ) { Text("Refresh") }
    Button(onClick = { scope.launch { session.signOut() } }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Sign out") }
}

/** Brings the teacher's classes, students and answer keys from the school onto this device. */
@Composable
private fun DownloadCard(session: SessionManager, repository: Repository, enabled: Boolean) {
    var working by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AppCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Your school's classes", style = MaterialTheme.typography.titleMedium)
            Text(
                "Brings your subjects, this school year's classes with their students, and the approved answer keys onto this device. It only adds and updates; nothing you made here is changed or removed.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            report?.let { Text(it, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium) }
            Button(
                onClick = {
                    working = true
                    report = null
                    scope.launch {
                        try {
                            report = SchoolDownload(session, repository).run().describe()
                            failed = false
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            report = signInProblem(failure)
                            failed = true
                        } finally {
                            working = false
                        }
                    }
                },
                enabled = enabled && !working,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(if (working) "Downloading…" else "Download my classes") }
        }
    }
}

/** The scans waiting to go to the school, with a way to send them now or to try again the ones the server refused. */
@Composable
private fun UploadCard(session: SessionManager, repository: Repository) {
    val counts by remember { repository.uploadCounts() }.collectAsState(null)
    var working by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val current = counts ?: return
    if (current.waiting == 0 && current.failed == 0 && report == null) return
    AppCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Scans for your school", style = MaterialTheme.typography.titleMedium)
            Text(uploadStatus(current.waiting, current.failed), style = MaterialTheme.typography.bodyMedium)
            current.firstError?.let { Text("The school said: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            report?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Button(
                onClick = {
                    working = true
                    scope.launch {
                        try {
                            val sent = ScanUploader(session, repository).run()
                            report = if (sent.stoppedEarly) "Couldn't reach the school. The rest will be sent when it can." else "Sent."
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } finally {
                            working = false
                        }
                    }
                },
                enabled = !working && current.waiting > 0,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(if (working) "Sending…" else "Send now") }
            if (current.failed > 0) OutlinedButton(onClick = { repository.retryFailedUploads() }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Try the refused ones again") }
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
private fun InvitationForm(session: SessionManager) {
    var open by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AppCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Were you invited?", style = MaterialTheme.typography.titleMedium)
            if (!open) {
                Text("Your school emails you a code. Use it to choose a password and join.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("I have an invitation code") }
            } else {
                report?.let { Text(it, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
                OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), label = { Text("Server address") }, placeholder = { Text("https://school.example") }, singleLine = true)
                OutlinedTextField(code, { code = it }, Modifier.fillMaxWidth(), label = { Text("Invitation code") }, singleLine = true)
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Your name") }, singleLine = true)
                PasswordField(password, { password = it }, "Choose a password")
                Button(
                    onClick = {
                        working = true
                        report = null
                        scope.launch {
                            try {
                                session.acceptInvitation(server, code, name, password)
                                failed = false
                                report = "You're in. Sign in above with your email and this password."
                                open = false
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                failed = true
                                report = signInProblem(failure)
                            } finally {
                                working = false
                            }
                        }
                    },
                    enabled = !working && server.isNotBlank() && code.isNotBlank() && name.isNotBlank() && password.length >= 8,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Text(if (working) "Joining…" else "Join my school") }
            }
            if (!open) report?.let { Text(it, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
        }
    }
}

/**
 * The first screen of the app, and the only one until someone signs in: the app does nothing without a school account, because the school's server is
 * where its classes, students, answer keys and results live.
 */
@Composable
fun SignInScreen(session: SessionManager) {
    val state by session.state.collectAsState()
    val notice = (state as? SessionState.SignedOut)?.let { signedOutNotice(it.reason) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("OpticBubbles", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Text("Sign in to your school to start.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SignInForm(session, notice)
        InvitationForm(session)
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
