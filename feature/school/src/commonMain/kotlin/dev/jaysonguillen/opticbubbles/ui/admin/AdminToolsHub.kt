package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

// The tools hub of an admin: the faculty tools (Release results, Student links, Recheck requests) and the tools that run the school (People, Subjects and classes, Corrections).

/** Everything an admin has: all the faculty tools and the admin tools. */
fun adminToolAreas(): List<SchoolArea> = listOf(
    SchoolArea.People, SchoolArea.Departments, SchoolArea.Teaching, SchoolArea.Corrections, SchoolArea.FacultyFeatures, SchoolArea.PassingRates, SchoolArea.BoardRules, SchoolArea.Keys, SchoolArea.OnlineAssessment, SchoolArea.Releases, SchoolArea.StudentLinks, SchoolArea.Rechecks,
)

val AdminToolsHubSpec = ToolsHubSpec(
    role = "admin", roleTitle = "Admin", idleLine = "Nothing is waiting. Pick a tool below.",
    groups = listOf(
        ToolsHubSection("Results", listOf(SchoolArea.Releases, SchoolArea.StudentLinks, SchoolArea.Rechecks)),
        ToolsHubSection("Your school", listOf(SchoolArea.Teaching, SchoolArea.People, SchoolArea.Departments, SchoolArea.Corrections, SchoolArea.FacultyFeatures, SchoolArea.PassingRates, SchoolArea.BoardRules)),
    ),
)

@Composable
fun AdminToolsHubHost(api: SchoolApi, areas: List<SchoolArea>, schoolName: String, onOpen: (SchoolArea) -> Unit, onBack: () -> Unit) {
    val store = rememberScreenStore("adminToolsHub-${areas.joinToString(",") { it.name }}") { scope -> ToolsHubStore(LoadToolsHubCounts(ToolsHubServerRepository(api)), areas, scope) }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(ToolsHubIntent.Start) }
    AdminToolsHubScreen(state, areas, schoolName, onOpen, onBack)
}

@Composable
fun AdminToolsHubScreen(state: ToolsHubState, areas: List<SchoolArea>, schoolName: String, onOpen: (SchoolArea) -> Unit, onBack: () -> Unit) =
    ToolsHubScreen(state, AdminToolsHubSpec, areas, schoolName, onOpen, onBack)
