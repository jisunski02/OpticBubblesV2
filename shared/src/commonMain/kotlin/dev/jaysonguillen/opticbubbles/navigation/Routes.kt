package dev.jaysonguillen.opticbubbles.navigation

import kotlinx.serialization.Serializable

/**
 * Every screen the app can show, as a type-safe Navigation Compose route. Routes carry only what a screen needs to find its
 * data again (ids, a name to show while it loads); anything bigger, such as a scan's page pictures, stays in `App`.
 */
@Serializable internal data object SubjectsRoute
@Serializable internal data object GeneratorRoute
@Serializable internal data object AccountRoute
@Serializable internal data object SchoolRoute
@Serializable internal data object PeopleRoute
@Serializable internal data object PermissionsRoute
@Serializable internal data object StudentLinksRoute
@Serializable internal data object TeachingRoute
@Serializable internal data object CorrectionsRoute
@Serializable internal data object ReleasesRoute
@Serializable internal data object FacultyFeaturesRoute
@Serializable internal data object PassingRatesRoute
@Serializable internal data object BoardRulesRoute
@Serializable internal data object OverridesRoute
@Serializable internal data object DepartmentsRoute
@Serializable internal data object AssessmentsRoute
@Serializable internal data object QuestionnairesRoute
@Serializable internal data class AssessmentRoomRoute(val id: String, val title: String)
@Serializable internal data class QuestionnaireRoute(val keyId: String, val keyName: String)
/** The superadmin's own home: the school at a glance and every control, instead of the teacher's subjects list. */
@Serializable internal data object SuperadminHomeRoute
/** The admin's home: the same control centre with the controls an admin has. */
@Serializable internal data object AdminHomeRoute
@Serializable internal data object RechecksRoute
@Serializable internal data object CalendarRoute
@Serializable internal data object AuditRoute
@Serializable internal data object SheetSettingsRoute
@Serializable internal data object BoardExamsRoute
@Serializable internal data object BoardSetupRoute
@Serializable internal data object BoardPresetsRoute
@Serializable internal data class BoardPresetEditorRoute(val id: Long?)
@Serializable internal data class BoardExamRoute(val id: Long, val name: String)
@Serializable internal data class ExamineeRoute(val subjectId: Long, val studentId: Long)
@Serializable internal data class StudentRoute(val classId: Long, val studentId: Long, val name: String)

/** [classId] null analyses every class of the subject together. */
@Serializable internal data class AnalysisRoute(val subjectId: Long, val classId: Long?, val keyId: Long)
@Serializable internal data object ClassesRoute
/** One class's ranking. */
@Serializable internal data class ClassRankingRoute(val subjectId: Long, val classId: Long, val subjectName: String, val className: String)
@Serializable internal data class ClassRoute(val subjectId: Long, val classId: Long, val subjectName: String, val className: String, val board: Boolean = false)
@Serializable internal data class KeyEditorRoute(val subjectId: Long, val keyId: Long?, val board: Boolean = false)
/** Check exams; [classId] is the class to start with when it was opened from a class screen. */
@Serializable internal data class CheckExamsRoute(val classId: Long? = null)
@Serializable internal data object AnswerKeysRoute

/** [studentId] null scans a whole class in a batch, to be named afterwards. */
@Serializable internal data class ScanRoute(val subjectId: Long, val classId: Long, val studentId: Long?, val keyId: Long)
@Serializable internal data class AssignRoute(val classId: Long, val keyId: Long?)

/** The scan being reviewed is held by `App`, since its page pictures are too big to be part of a route. */
@Serializable internal data class ReviewRoute(val subjectId: Long, val classId: Long, val studentId: Long, val keyId: Long)
@Serializable internal data class ResultImageRoute(val resultId: Long, val title: String, val shareName: String, val keyId: Long, val answers: String, val studentName: String?, val online: Boolean = false)
@Serializable internal data class SheetPreviewRoute(val questions: Int, val choices: Int, val fileName: String, val answers: String = "")
