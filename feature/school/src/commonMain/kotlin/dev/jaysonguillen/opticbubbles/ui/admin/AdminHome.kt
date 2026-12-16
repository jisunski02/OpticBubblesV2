package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.Composable

// The admin's home: the same dashboard as the superadmin's, with the controls an admin has (no calendar, role permissions or activity log).

val AdminHomeSpec = SchoolHomeSpec(
    role = "admin", roleTitle = "Admin", storeKey = "adminHome",
    groups = listOf(
        ToolsHubSection("Run the school", listOf(SchoolArea.People, SchoolArea.Departments, SchoolArea.Teaching)),
        ToolsHubSection("Set the rules", listOf(SchoolArea.FacultyFeatures, SchoolArea.PassingRates, SchoolArea.BoardRules)),
        ToolsHubSection("Results and students", listOf(SchoolArea.Keys, SchoolArea.OnlineAssessment, SchoolArea.Releases, SchoolArea.Corrections, SchoolArea.Rechecks, SchoolArea.StudentLinks)),
    ),
)

@Composable
fun AdminHomeHost(api: SchoolApi, areas: List<SchoolArea>, schoolName: String, onOpen: (SchoolArea) -> Unit, onAccount: () -> Unit) =
    SchoolHomeHost(api, AdminHomeSpec, areas, schoolName, onOpen, onAccount)
