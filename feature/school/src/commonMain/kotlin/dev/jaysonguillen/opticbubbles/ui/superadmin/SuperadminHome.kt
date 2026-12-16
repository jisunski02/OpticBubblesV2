package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.Composable

// The superadmin's home: the school at a glance and every control, grouped by what it controls. The dashboard itself is shared with the admin's (common/SchoolHomeScreens.kt).

val SuperadminHomeSpec = SchoolHomeSpec(
    role = "superadmin", roleTitle = "Superadmin", storeKey = "superadminHome",
    groups = listOf(
        ToolsHubSection("Run the school", listOf(SchoolArea.People, SchoolArea.Departments, SchoolArea.Teaching, SchoolArea.Calendar)),
        ToolsHubSection("Set the rules", listOf(SchoolArea.Permissions, SchoolArea.FacultyFeatures, SchoolArea.PassingRates, SchoolArea.BoardRules, SchoolArea.Overrides)),
        ToolsHubSection("Results and students", listOf(SchoolArea.Keys, SchoolArea.OnlineAssessment, SchoolArea.Releases, SchoolArea.Corrections, SchoolArea.Rechecks, SchoolArea.StudentLinks)),
        ToolsHubSection("Records", listOf(SchoolArea.Audit)),
    ),
)

@Composable
fun SuperadminHomeHost(api: SchoolApi, areas: List<SchoolArea>, schoolName: String, onOpen: (SchoolArea) -> Unit, onAccount: () -> Unit) =
    SchoolHomeHost(api, SuperadminHomeSpec, areas, schoolName, onOpen, onAccount)
