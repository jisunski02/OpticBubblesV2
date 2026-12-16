package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CancellationException

// The domain of the School tools hub: how its areas are grouped and worded, what a count beside an area means, and where the counts come from.

/** One group of tools on the hub, with its heading. */
data class ToolsHubSection(val title: String, val areas: List<SchoolArea>)

/**
 * What one role's tools hub is made of: the role (its name is in the app bar, and it words a few lines), the groups its tools sit in, and the line shown when nothing waits.
 * Each role has its own: FacultyToolsHub, AdminToolsHub and SuperadminToolsHub. A role's groups can list tools the person does not have this time (a teacher's school may
 * not allow releasing), so what is shown is [sectionsFor] the tools actually given.
 */
data class ToolsHubSpec(val role: String, val roleTitle: String, val idleLine: String, val groups: List<ToolsHubSection>) {
    /** The groups with only the tools [areas] has; a group left with none is dropped, so a teacher sees only what is theirs. */
    fun sectionsFor(areas: List<SchoolArea>): List<ToolsHubSection> =
        groups.map { group -> group.copy(areas = group.areas.filter { it in areas }) }.filter { it.areas.isNotEmpty() }
}

/** The name and the one line shown for an area. */
data class ToolsHubCopy(val title: String, val text: String)

fun toolsHubCopy(area: SchoolArea, role: String): ToolsHubCopy = when (area) {
    SchoolArea.People -> ToolsHubCopy("People", if (canManageAccounts(role)) "Invite admins and faculty, switch accounts off or on, and sign people out." else "Invite faculty and see who is in your school.")
    SchoolArea.Departments -> ToolsHubCopy("Departments", if (canManageAccounts(role)) "The colleges: make them, name each one's head, and put faculty in them." else "The colleges, who heads each, and the faculty in them.")
    SchoolArea.Teaching -> ToolsHubCopy("Subjects and classes", "Set up subjects and classes, choose who teaches each class, and add students.")
    SchoolArea.Corrections -> ToolsHubCopy("Corrections to approve", "Score corrections faculty asked for, with exactly which items would change.")
    SchoolArea.Releases -> ToolsHubCopy("Release results", "Choose which classes can see the results of an exam on their web page.")
    SchoolArea.Calendar -> ToolsHubCopy("School year and terms", "Set up the school year and its terms, and which one is current.")
    SchoolArea.Audit -> ToolsHubCopy("Activity log", "Who did what and when, and a check that nothing was changed afterwards.")
    SchoolArea.StudentLinks -> ToolsHubCopy("Student links", "Give a student their personal link, PIN and QR code to see their released results on a web page.")
    SchoolArea.FacultyFeatures -> ToolsHubCopy("Faculty features", "Turn board exams and scanning on or off for faculty, for everyone or for one teacher.")
    SchoolArea.PassingRates -> ToolsHubCopy("Passing rate", "The one passing rate for every exam, set for each school year. A year's rate never changes an earlier year's records.")
    SchoolArea.BoardRules -> ToolsHubCopy("Board exam rules", "The general average and part minimum to pass, and the presets a board exam starts from.")
    SchoolArea.Questionnaires -> ToolsHubCopy("Questionnaires", "Write the questions of an answer key once, with pictures, and use them for any class.")
    SchoolArea.OnlineAssessment -> ToolsHubCopy("Online assessment", "Put an answer key online as a questionnaire, give students one link, and watch the room live while they answer.")
    SchoolArea.Keys -> ToolsHubCopy("Answer keys", "One answer key for each exam, grouped by subject. A key belongs to one subject, and no two keys of a subject share a name.")
    SchoolArea.AnswerSheets -> ToolsHubCopy("Blank answer sheets", "Pick the number of items and choices, then print the sheet students shade.")
    SchoolArea.BoardExams -> ToolsHubCopy("Board exams", "Mock boards and aptitude tests with several parts, scored on your device.")
    SchoolArea.ClassResults -> ToolsHubCopy("Class results", "Each class's scores, charts and item analysis, a student's progress, and the scores as a spreadsheet.")
    SchoolArea.Overrides -> ToolsHubCopy("Exceptions", "Switch things off or on for one subject, class or teacher, on top of what each role may do.")
    SchoolArea.Rechecks -> ToolsHubCopy("Recheck requests", "Students who asked for a released score to be looked at again.")
    SchoolArea.Permissions -> ToolsHubCopy("What each role may do", "Switch what faculty, admins and students are allowed to do, and what needs an admin's approval.")
}

/** What the count beside an area counts, in a few words, or null for an area that has no count. */
fun SchoolArea.countLabel(count: Int): String? = when (this) {
    SchoolArea.Releases -> if (count == 1) "exam waiting to be released" else "exams waiting to be released"
    SchoolArea.Rechecks -> if (count == 1) "recheck request waiting" else "recheck requests waiting"
    SchoolArea.Corrections -> if (count == 1) "correction to approve" else "corrections to approve"
    else -> null
}

/** The sentence at the top of the hub: how many things wait for the person. */
fun toolsHubAttentionLine(total: Int): String = when (total) {
    0 -> "You are all caught up."
    1 -> "1 thing needs your attention."
    else -> "$total things need your attention."
}

/** Where the counts come from. */
interface ToolsHubCountsRepository {
    suspend fun examsWaitingToRelease(): Int
    suspend fun rechecksWaiting(): Int
    suspend fun correctionsWaiting(): Int
}

/**
 * The counts for the areas this person has, each asked for only when the area is there. A count that cannot be read is left out (the hub then simply shows no number
 * for that area) so one slow or refused call never hides the tools.
 */
class LoadToolsHubCounts(private val repository: ToolsHubCountsRepository) {
    suspend operator fun invoke(areas: List<SchoolArea>): Map<SchoolArea, Int> = buildMap {
        suspend fun count(area: SchoolArea, read: suspend () -> Int) {
            if (area !in areas) return
            try {
                put(area, read())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // No number for this area.
            }
        }
        count(SchoolArea.Releases) { repository.examsWaitingToRelease() }
        count(SchoolArea.Rechecks) { repository.rechecksWaiting() }
        count(SchoolArea.Corrections) { repository.correctionsWaiting() }
    }
}

/** The data layer: the school's server through [SchoolApi]. */
class ToolsHubServerRepository(private val api: SchoolApi) : ToolsHubCountsRepository {
    override suspend fun examsWaitingToRelease(): Int = api.releaseOverview().summary.notReleased
    override suspend fun rechecksWaiting(): Int = FacultyRecheckServerRepository(api).queue(RecheckStatus.Open).counts.open
    override suspend fun correctionsWaiting(): Int = api.waitingCorrections().size
}
