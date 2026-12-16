package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

// The tools hub of the superadmin: the faculty and admin tools, and the controls only the superadmin has (School year and terms, What each role may do, Activity log).

/** Everything the superadmin has. */
fun superadminToolAreas(): List<SchoolArea> = listOf(
    SchoolArea.People, SchoolArea.Departments, SchoolArea.Teaching, SchoolArea.Corrections, SchoolArea.FacultyFeatures, SchoolArea.PassingRates, SchoolArea.BoardRules, SchoolArea.Overrides, SchoolArea.Keys, SchoolArea.OnlineAssessment, SchoolArea.Releases, SchoolArea.StudentLinks,
    SchoolArea.Rechecks, SchoolArea.Calendar, SchoolArea.Permissions, SchoolArea.Audit,
)

val SuperadminToolsHubSpec = ToolsHubSpec(
    role = "superadmin", roleTitle = "Superadmin", idleLine = "Nothing is waiting. Everything is yours to set up below.",
    groups = listOf(
        ToolsHubSection("Results", listOf(SchoolArea.Releases, SchoolArea.StudentLinks, SchoolArea.Rechecks)),
        ToolsHubSection("Your school", listOf(SchoolArea.Teaching, SchoolArea.People, SchoolArea.Departments, SchoolArea.Corrections, SchoolArea.FacultyFeatures, SchoolArea.PassingRates, SchoolArea.BoardRules, SchoolArea.Overrides)),
        ToolsHubSection("Control", listOf(SchoolArea.Calendar, SchoolArea.Permissions, SchoolArea.Audit)),
    ),
)

@Composable
fun SuperadminToolsHubHost(api: SchoolApi, areas: List<SchoolArea>, schoolName: String, onOpen: (SchoolArea) -> Unit, onBack: () -> Unit) {
    val store = rememberScreenStore("superadminToolsHub-${areas.joinToString(",") { it.name }}") { scope -> ToolsHubStore(LoadToolsHubCounts(ToolsHubServerRepository(api)), areas, scope) }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(ToolsHubIntent.Start) }
    SuperadminToolsHubScreen(state, areas, schoolName, onOpen, onBack)
}

@Composable
fun SuperadminToolsHubScreen(state: ToolsHubState, areas: List<SchoolArea>, schoolName: String, onOpen: (SchoolArea) -> Unit, onBack: () -> Unit) =
    ToolsHubScreen(state, SuperadminToolsHubSpec, areas, schoolName, onOpen, onBack)
