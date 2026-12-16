package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.Repository

/** Makes the Class results store and collects it; [onOpenClass] gets the class to open. */
@Composable
fun ClassesLibraryHost(repo: Repository, onOpenClass: (ClassesLibraryClass) -> Unit, onBack: () -> Unit) {
    val store = rememberScreenStore("classesLibrary") { scope -> ClassesLibraryStore(ObserveClassesLibrary(ClassesLibraryLocalRepository(repo)), scope) }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(ClassesLibraryIntent.Start) }
    ClassesLibraryScreen(state, store::onIntent, onOpenClass, onBack)
}

/** Every class of the teacher, by subject. Open one for its scores, charts, item analysis, students and the spreadsheet of scores. */
@Composable
fun ClassesLibraryScreen(state: ClassesLibraryState, onIntent: (ClassesLibraryIntent) -> Unit, onOpenClass: (ClassesLibraryClass) -> Unit, onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Scaffold(
        containerColor = scheme.background,
        topBar = { OpticTopBar("Class results", subtitle = "Scores, charts and students of each class", onBack = onBack) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.classes.size > 5) item {
                OutlinedTextField(
                    state.search, { onIntent(ClassesLibraryIntent.Search(it)) }, Modifier.fillMaxWidth().testTag("classes-search"),
                    singleLine = true, placeholder = { Text("Find a class or subject") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                )
            }
            if (state.loaded && state.classes.isEmpty()) item {
                EmptyState(Icons.Rounded.Groups, "No classes yet", "When your school gives you a class, it shows up here within a minute.", Modifier.fillMaxWidth())
            }
            for ((subjectName, classes) in state.shown.groupBy { it.subjectName }) {
                item(key = "h$subjectName") { SectionTitle(subjectName) }
                for (schoolClass in classes) item(key = "c${schoolClass.classId}") {
                    AppCard(Modifier.fillMaxWidth().testTag("class:${schoolClass.classId}"), onClick = { onOpenClass(schoolClass) }) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Avatar(schoolClass.className, size = 44.dp, square = true)
                            Column(Modifier.weight(1f)) {
                                Text(schoolClass.className, style = MaterialTheme.typography.titleMedium)
                                Text("${schoolClass.students} student${if (schoolClass.students == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
