package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.network.Capability

/** What each role may do. Changing one reaches everyone with that role at their next check with the server. A superadmin always can do everything. */
@Composable
fun SuperadminPermissionsHost(api: SchoolApi, onBack: () -> Unit) {
    val store = rememberScreenStore("permissions") { scope ->
        val repository = SuperadminPermissionsServerRepository(api)
        SuperadminPermissionsStore(LoadPermissions(repository), ChangePermission(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(SuperadminPermissionsIntent.Start) }
    SuperadminPermissionsScreen(state, store::onIntent, onBack)
}

@Composable
fun SuperadminPermissionsScreen(state: SuperadminPermissionsState, onIntent: (SuperadminPermissionsIntent) -> Unit, onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar("What each role may do", subtitle = "Faculty, admins and students", onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val matrix = state.matrix
            if (matrix == null && state.problem == null) Text("Loading…")
            if (matrix != null) for (role in PERMISSION_ROLES) AppCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(roleLabel(role), style = MaterialTheme.typography.titleMedium)
                    for (capabilityId in PERMISSION_CAPABILITY_IDS) {
                        if (!permissionSwitchShown(role, capabilityId)) continue
                        val current = matrix[role]?.get(capabilityId) ?: Capability(false)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(capabilityLabel(capabilityId), style = MaterialTheme.typography.bodyMedium)
                            }
                            Switch(current.allowed, { allowed -> onIntent(SuperadminPermissionsIntent.Flip(role, capabilityId, allowed, current.requiresApproval)) })
                        }
                    }
                }
            }
        }
    }
}
