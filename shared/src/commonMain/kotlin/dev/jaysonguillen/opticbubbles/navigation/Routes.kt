package dev.jaysonguillen.opticbubbles.navigation

import kotlinx.serialization.Serializable

/**
 * Every screen the app can show, as a type-safe Navigation Compose route. Routes carry only what a screen needs to find its
 * data again (ids, a name to show while it loads); anything bigger, such as a scan's page pictures, stays in `App`.
 */
@Serializable internal data object SubjectsRoute
@Serializable internal data object GeneratorRoute
@Serializable internal data object DataRoute
@Serializable internal data object AccountRoute
@Serializable internal data object SchoolRoute
@Serializable internal data object PeopleRoute
@Serializable internal data object PermissionsRoute
@Serializable internal data object StudentLinksRoute
@Serializable internal data object TeachingRoute
@Serializable internal data object CorrectionsRoute
@Serializable internal data object ReleasesRoute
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
@Serializable internal data class SubjectRoute(val id: Long, val name: String)
@Serializable internal data class ClassRoute(val subjectId: Long, val classId: Long, val subjectName: String, val className: String, val board: Boolean = false)
@Serializable internal data class KeyEditorRoute(val subjectId: Long, val keyId: Long?, val board: Boolean = false)
@Serializable internal data class ScanSetupRoute(val subjectId: Long, val classId: Long)

/** [studentId] null scans a whole class in a batch, to be named afterwards. */
@Serializable internal data class ScanRoute(val subjectId: Long, val classId: Long, val studentId: Long?, val keyId: Long)
@Serializable internal data class AssignRoute(val classId: Long, val keyId: Long?)

/** The scan being reviewed is held by `App`, since its page pictures are too big to be part of a route. */
@Serializable internal data class ReviewRoute(val subjectId: Long, val classId: Long, val studentId: Long, val keyId: Long)
@Serializable internal data class ResultImageRoute(val resultId: Long, val title: String, val shareName: String, val keyId: Long, val answers: String, val studentName: String?)
@Serializable internal data class SheetPreviewRoute(val questions: Int, val choices: Int, val fileName: String, val answers: String = "")
