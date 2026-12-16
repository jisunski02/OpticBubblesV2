package dev.jaysonguillen.opticbubbles.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The admin tools hub: which tools it has, how they are grouped, and how it is worded. */
class AdminToolsHubTest {
    private val teacherOnly = setOf(SchoolArea.Questionnaires, SchoolArea.ClassResults, SchoolArea.AnswerSheets, SchoolArea.BoardExams)

    @Test
    fun anAdminHasTheFacultyToolsAndTheToolsThatRunTheSchoolButNoControls() {
        val tools = adminToolAreas()

        // Questionnaires are written by the faculty who own the answer keys: an admin only looks at keys, so that one tile is not theirs.
        assertTrue(tools.containsAll(facultyToolAreas { true } - teacherOnly), "an admin has every faculty tool but the ones a teacher uses on their own classes and keys")
        assertTrue(tools.containsAll(listOf(SchoolArea.People, SchoolArea.Departments, SchoolArea.Teaching, SchoolArea.Corrections, SchoolArea.FacultyFeatures, SchoolArea.PassingRates, SchoolArea.BoardRules)))
        assertTrue(listOf(SchoolArea.Calendar, SchoolArea.Permissions, SchoolArea.Audit).none { it in tools }, "those are the superadmin's")
        assertEquals(tools, areasFor("admin") { false }, "an admin's tools do not depend on the school's switches")
    }

    @Test
    fun theAdminsHubHasResultsAndYourSchoolInThatOrder() {
        val sections = AdminToolsHubSpec.sectionsFor(adminToolAreas())

        assertEquals(listOf("Results", "Your school"), sections.map { it.title })
        assertEquals(listOf(SchoolArea.Teaching, SchoolArea.People, SchoolArea.Departments, SchoolArea.Corrections, SchoolArea.FacultyFeatures, SchoolArea.PassingRates, SchoolArea.BoardRules), sections.last().areas)
        assertEquals("admin", AdminToolsHubSpec.role)
    }
}
