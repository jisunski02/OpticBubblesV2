package dev.jaysonguillen.opticbubbles.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The superadmin tools hub: which tools it has, how they are grouped, and how it is worded. */
class SuperadminToolsHubTest {
    @Test
    fun theSuperadminHasEveryToolThereIs() {
        // Every tool but the ones a teacher uses on their own classes and keys.
        assertEquals(SchoolArea.entries.toSet() - setOf(SchoolArea.Questionnaires, SchoolArea.ClassResults, SchoolArea.AnswerSheets, SchoolArea.BoardExams), superadminToolAreas().toSet())
        assertTrue(superadminToolAreas().containsAll(adminToolAreas()), "everything an admin has, and the controls")
        assertEquals(superadminToolAreas(), areasFor("superadmin") { false })
    }

    @Test
    fun theSuperadminsHubHasResultsYourSchoolAndControl() {
        val sections = SuperadminToolsHubSpec.sectionsFor(superadminToolAreas())

        assertEquals(listOf("Results", "Your school", "Control"), sections.map { it.title })
        assertEquals(listOf(SchoolArea.Calendar, SchoolArea.Permissions, SchoolArea.Audit), sections.last().areas)
        assertEquals("superadmin", SuperadminToolsHubSpec.role)
    }

    @Test
    fun anUnknownRoleHasNoTools() {
        assertEquals(emptyList(), areasFor("student") { true })
    }
}
