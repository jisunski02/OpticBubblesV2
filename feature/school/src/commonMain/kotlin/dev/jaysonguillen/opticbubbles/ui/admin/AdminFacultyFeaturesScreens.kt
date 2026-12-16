package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Which parts of the app faculty can use. Board exams: one switch for all faculty (off hides the feature from every teacher). Scanning: a switch for all faculty and, below
 * it, one for each teacher (off greys out their scan buttons and the school refuses what they upload). An admin or the superadmin sets them; teachers never see this.
 */
@Composable
fun AdminFacultyFeaturesHost(api: SchoolApi, onBack: () -> Unit) {
    val store = rememberScreenStore("adminFacultyFeatures") { scope ->
        val repository = AdminFacultyFeaturesServerRepository(api)
        AdminFacultyFeaturesStore(LoadFacultyFeatures(repository), ChangeFacultyFeature(repository), ChangeTeacherScanning(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(AdminFacultyFeaturesIntent.Start) }
    AdminFacultyFeaturesScreen(state, store::onIntent, onBack)
}

@Composable
fun AdminFacultyFeaturesScreen(state: AdminFacultyFeaturesState, onIntent: (AdminFacultyFeaturesIntent) -> Unit, onBack: () -> Unit) {
    ScreenColumn("Faculty features", "Turn parts of the app on or off for faculty", onBack) {
        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val data = state.data
        if (data == null && state.problem == null) Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (data != null) {
            val busy = state.working != null
            FeatureCard(
                "Board exams", "For all faculty. When it is off, board exams are not shown to any teacher.",
                checked = data.feature(Capabilities.BOARD_EXAMS)?.allowed ?: true, enabled = !busy, tag = "feature:${Capabilities.BOARD_EXAMS}",
            ) { allowed -> onIntent(AdminFacultyFeaturesIntent.ToggleFeature(Capabilities.BOARD_EXAMS, allowed)) }

            FeatureCard(
                "Scanning", "For all faculty. When it is off, no teacher can scan or upload sheets to be checked.",
                checked = data.scanningForAll, enabled = !busy, tag = "feature:${Capabilities.SCAN_SHEETS}",
            ) { allowed -> onIntent(AdminFacultyFeaturesIntent.ToggleFeature(Capabilities.SCAN_SHEETS, allowed)) }

            Text("Scanning, teacher by teacher", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (data.scanningTeachers.isEmpty()) Text("There are no faculty accounts yet. Invite some under People.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (teacher in data.scanningTeachers) FeatureCard(
                teacher.name, adminScanningTeacherLine(teacher, data.scanningForAll),
                checked = teacher.allowed && data.scanningForAll, enabled = !busy && data.scanningForAll, tag = "teacher:${teacher.id}",
            ) { allowed -> onIntent(AdminFacultyFeaturesIntent.ToggleTeacher(teacher.id, allowed)) }
        }
    }
}

/** A name, a line about it, and its switch. */
@Composable
private fun FeatureCard(title: String, line: String, checked: Boolean, enabled: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked, onChange, enabled = enabled, modifier = Modifier.testTag(tag))
        }
    }
}
