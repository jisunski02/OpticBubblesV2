package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.signInProblem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.data.Dates
import dev.jaysonguillen.opticbubbles.ui.theme.status
import dev.jaysonguillen.opticbubbles.network.Capability
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Turns a failure into a line to show. */
fun schoolProblem(failure: Throwable): String = signInProblem(failure)

/** The school area. What is on it depends on the role: the people for an admin, the people and what each role may do for a superadmin. */
@Composable
fun SchoolHubScreen(role: String, areas: List<SchoolArea>, schoolName: String, onOpen: (SchoolArea) -> Unit, onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { OpticTopBar(schoolName, subtitle = "${roleLabel(role)} tools", onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (area in areas) {
                val (title, text) = when (area) {
                    SchoolArea.People -> "People" to if (canManageAccounts(role)) "Invite admins and faculty, switch accounts off or on, and sign people out." else "Invite faculty and see who is in your school."
                    SchoolArea.Teaching -> "Subjects and classes" to "Set up subjects and classes, choose who teaches each class, and add students."
                    SchoolArea.Corrections -> "Corrections to approve" to "Score corrections faculty asked for, with exactly which items would change."
                    SchoolArea.Releases -> "Release results" to "Choose which classes can see the results of an exam on their web page."
                    SchoolArea.Calendar -> "School year and terms" to "Set up the school year and its terms, and which one is current."
                    SchoolArea.Audit -> "Activity log" to "Who did what and when, and a check that nothing was changed afterwards."
                    SchoolArea.StudentLinks -> "Student links" to "Give a student their personal link, PIN and QR code to see their released results on a web page."
                    SchoolArea.Rechecks -> "Recheck requests" to "Students who asked for a released score to be looked at again."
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

