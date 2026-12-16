package dev.jaysonguillen.opticbubbles.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The faculty tools hub: which tools it has, how they are grouped, and how it is worded. */
class FacultyToolsHubTest {
    private val always = listOf(SchoolArea.ClassResults, SchoolArea.Keys, SchoolArea.AnswerSheets)

    @Test
    fun aTeacherAlwaysHasClassResultsAnswerKeysBlankSheetsAndStudentLinksAndTheRestOnlyWhereTheirSchoolSwitchedThemOn() {
        assertEquals(always + SchoolArea.StudentLinks, facultyToolAreas { false })
        assertEquals(always + SchoolArea.BoardExams + SchoolArea.StudentLinks, facultyToolAreas { it == Capabilities.BOARD_EXAMS }, "board exams only when the school switched them on")
        assertEquals(always + listOf(SchoolArea.StudentLinks, SchoolArea.Releases), facultyToolAreas { it == Capabilities.RELEASE_RESULTS })
        assertEquals(always + listOf(SchoolArea.StudentLinks, SchoolArea.Rechecks), facultyToolAreas { it == Capabilities.REVIEW_RECHECKS })
        assertEquals(always + listOf(SchoolArea.StudentLinks, SchoolArea.OnlineAssessment, SchoolArea.Questionnaires), facultyToolAreas { it == Capabilities.ONLINE_ASSESSMENT }, "online assessment only when the school switched it on")
        assertEquals(
            always + listOf(SchoolArea.BoardExams, SchoolArea.StudentLinks, SchoolArea.Releases, SchoolArea.Rechecks, SchoolArea.OnlineAssessment, SchoolArea.Questionnaires),
            facultyToolAreas { true },
        )
        assertEquals(facultyToolAreas { true }, areasFor("faculty") { true }, "the app asks the same list")
    }

    @Test
    fun theTeachersHubHasOnlyAResultsGroupAndNothingOfTheSchoolOrTheControls() {
        val sections = FacultyToolsHubSpec.sectionsFor(facultyToolAreas { true })

        assertEquals(listOf("Exams", "Online", "Results"), sections.map { it.title })
        assertEquals(listOf(SchoolArea.ClassResults, SchoolArea.Releases, SchoolArea.StudentLinks, SchoolArea.Rechecks), sections.last().areas, "in this order, whatever the order of the tools given")
        assertEquals(listOf(SchoolArea.ClassResults, SchoolArea.StudentLinks), FacultyToolsHubSpec.sectionsFor(facultyToolAreas { false }).last().areas, "without the online tool there is only Results after Exams")
        assertEquals("faculty", FacultyToolsHubSpec.role)
        assertTrue(FacultyToolsHubSpec.groups.flatMap { it.areas }.none { it in adminToolAreas() - facultyToolAreas { true }.toSet() }, "no admin tool is in a teacher's hub")
    }
}
