package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.network.BlockReason
import dev.jaysonguillen.opticbubbles.network.SessionManager

fun blockedTitle(reason: BlockReason) = when (reason) {
    BlockReason.Disabled -> "This account is switched off"
    BlockReason.Expired -> "Connect to keep using the app"
}

fun blockedExplanation(reason: BlockReason) = when (reason) {
    BlockReason.Disabled -> "Your school has disabled this account. Contact your school administrator. Your records on this device are safe."
    BlockReason.Expired -> "This device hasn't checked in with your school for a while. Connect to the internet and try again. Your records on this device are safe."
}

/** Shown instead of the app while a signed-in account is disabled or hasn't been checked with the server for too long. */
@Composable
fun BlockedHost(reason: BlockReason, session: SessionManager) {
    val store = rememberScreenStore("blocked") { scope ->
        val actions = SessionAccountSessionActions(session)
        AccountBlockedStore(RefreshAccount(actions), SignOutOfAccount(actions), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(AccountBlockedIntent.Start) }
    BlockedScreen(reason, state, store::onIntent)
}

@Composable
fun BlockedScreen(reason: BlockReason, state: AccountBlockedState, onIntent: (AccountBlockedIntent) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(blockedTitle(reason), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(blockedExplanation(reason), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
        Button(
            onClick = { onIntent(AccountBlockedIntent.TryAgain) },
            enabled = !state.checking,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text(if (state.checking) "Checking…" else "Try again") }
        OutlinedButton(onClick = { onIntent(AccountBlockedIntent.SignOut) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Sign out") }
    }
}
