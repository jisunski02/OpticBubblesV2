package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

// The tools hub of a teacher: Release results (when the school allows it), Student links and Recheck requests. Admins and the superadmin have these tools too, in their own hubs.

/** The tools a teacher has: student links always, releasing and answering rechecks when the school has switched them on for faculty. */
fun facultyToolAreas(allows: (String) -> Boolean): List<SchoolArea> = buildList {
    // The faculty make the answer keys: one for each exam, each in one subject.
    add(SchoolArea.ClassResults)
    add(SchoolArea.Keys)
    add(SchoolArea.AnswerSheets)
    // Board exams are one switch for all faculty, off until the school turns them on.
    if (allows(Capabilities.BOARD_EXAMS)) add(SchoolArea.BoardExams)
    add(SchoolArea.StudentLinks)
    if (allows(Capabilities.RELEASE_RESULTS)) add(SchoolArea.Releases)
    if (allows(Capabilities.REVIEW_RECHECKS)) add(SchoolArea.Rechecks)
    // Questionnaires belong to the faculty who make the answer keys, so only faculty get this tile (an admin only looks at keys).
    if (allows(Capabilities.ONLINE_ASSESSMENT)) { add(SchoolArea.OnlineAssessment); add(SchoolArea.Questionnaires) }
}

val FacultyToolsHubSpec = ToolsHubSpec(
    role = "faculty", roleTitle = "Faculty", idleLine = "Nothing is waiting. Your class tools are below.",
    groups = listOf(
        ToolsHubSection("Exams", listOf(SchoolArea.Keys, SchoolArea.AnswerSheets, SchoolArea.BoardExams)),
        ToolsHubSection("Online", listOf(SchoolArea.OnlineAssessment, SchoolArea.Questionnaires)),
        ToolsHubSection("Results", listOf(SchoolArea.ClassResults, SchoolArea.Releases, SchoolArea.StudentLinks, SchoolArea.Rechecks)),
    ),
)

@Composable
fun FacultyToolsHubHost(api: SchoolApi, areas: List<SchoolArea>, schoolName: String, onOpen: (SchoolArea) -> Unit, onBack: () -> Unit) {
    val store = rememberScreenStore("facultyToolsHub-${areas.joinToString(",") { it.name }}") { scope -> ToolsHubStore(LoadToolsHubCounts(ToolsHubServerRepository(api)), areas, scope) }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(ToolsHubIntent.Start) }
    FacultyToolsHubScreen(state, areas, schoolName, onOpen, onBack)
}

@Composable
fun FacultyToolsHubScreen(state: ToolsHubState, areas: List<SchoolArea>, schoolName: String, onOpen: (SchoolArea) -> Unit, onBack: () -> Unit) =
    ToolsHubScreen(state, FacultyToolsHubSpec, areas, schoolName, onOpen, onBack)
