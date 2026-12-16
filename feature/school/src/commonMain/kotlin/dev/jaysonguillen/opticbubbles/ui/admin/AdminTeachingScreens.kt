package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Makes the teaching store and collects it; the screen itself is stateless. */
@Composable
fun AdminTeachingHost(api: SchoolApi, onBack: () -> Unit) {
    val store = rememberScreenStore("teaching") { scope ->
        val repository = AdminTeachingServerRepository(api)
        AdminTeachingStore(LoadTeaching(repository), CreateTeachingSubject(repository), CreateTeachingClass(repository), AddTeachingStudent(repository), ChangeClassTeacher(repository), scope)
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(AdminTeachingIntent.Start) }
    AdminTeachingScreen(state, store::onIntent, onBack)
}

/** Subjects, this year's classes, who teaches each class, and adding students. */
@Composable
fun AdminTeachingScreen(state: AdminTeachingState, onIntent: (AdminTeachingIntent) -> Unit, onBack: () -> Unit) {
    val loaded = state.snapshot
    ScreenColumn("Subjects and classes", loaded?.year?.let { "School year ${it.label}" } ?: "Teaching setup", onBack) {
        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (loaded == null && state.problem == null) Text("Loading…")
        if (loaded != null) {
            if (loaded.year == null) Text("There is no current school year yet. Ask the superadmin to set one up first; classes belong to a school year.", color = MaterialTheme.colorScheme.error)
            Button(onClick = { onIntent(AdminTeachingIntent.AskNewSubject) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("New subject") }
            for (subject in loaded.subjects) AppCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(subject.name, style = MaterialTheme.typography.titleMedium)
                    for (schoolClass in loaded.classesOf(subject)) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(schoolClass.name, style = MaterialTheme.typography.bodyLarge)
                        Text(teachersLine(schoolClass), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onIntent(AdminTeachingIntent.AskTeachers(schoolClass)) }) { Text("Teachers") }
                            OutlinedButton(onClick = { onIntent(AdminTeachingIntent.AskAddStudent(schoolClass)) }) { Text("Add a student") }
                        }
                    }
                    if (loaded.year != null) TextButton(onClick = { onIntent(AdminTeachingIntent.AskNewClass(subject)) }) { Text("New class in ${subject.name}") }
                }
            }
        }
    }
    when (val dialog = state.dialog) {
        null -> Unit
        AdminTeachingDialog.NewSubject -> TextDialog("New subject", listOf("Name"), "Create", { onIntent(AdminTeachingIntent.Dismiss) }, { values -> onIntent(AdminTeachingIntent.CreateSubject(values[0])) })
        is AdminTeachingDialog.NewClass -> if (loaded?.year != null) {
            TextDialog("New class in ${dialog.subject.name}", listOf("Class name, for example 7-Rose"), "Create", { onIntent(AdminTeachingIntent.Dismiss) }, { values -> onIntent(AdminTeachingIntent.CreateClass(dialog.subject, values[0])) })
        }
        is AdminTeachingDialog.AddStudent -> TextDialog(
            "Add a student to ${dialog.schoolClass.name}", listOf("Name", "Student number (optional)"), "Add", { onIntent(AdminTeachingIntent.Dismiss) },
            { values -> onIntent(AdminTeachingIntent.AddStudent(dialog.schoolClass, values[0], values[1])) },
            hint = "A student number identifies a student across the whole school.",
        )
        is AdminTeachingDialog.Teachers -> {
            val everyone = loaded?.faculty.orEmpty()
            AlertDialog(
                onDismissRequest = { onIntent(AdminTeachingIntent.FinishTeachers) },
                title = { Text("Who teaches ${dialog.schoolClass.name}?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (everyone.isEmpty()) Text("There are no faculty accounts yet. Invite some under People.")
                        for (teacher in everyone) Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(teacher.id in dialog.teacherIds, { checked -> onIntent(AdminTeachingIntent.ToggleTeacher(teacher.id, checked)) })
                            Text(teacher.name)
                        }
                    }
                },
                confirmButton = { Button(onClick = { onIntent(AdminTeachingIntent.FinishTeachers) }) { Text("Done") } },
            )
        }
    }
}
