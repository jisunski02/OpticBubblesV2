package dev.jaysonguillen.opticbubbles.ui

// The domain of the Student links screen: the scores by subject, what a search shows, and the two link dialogs (a student's own link, a subject's link for all classes).
// The endpoints stay in SchoolApi / SchoolApiMore / StudentResults; the repositories below are the only thing the use cases see of them.

/** What was tapped on the Student links screen: the student, with the class and subject they were looked at in and their scores there. */
data class StudentLinksPicked(val row: StudentResultsRow, val className: String, val subjectName: String, val subjectId: String? = null)

/** A class as the screen draws it: [rows] are the students that match the search, [open] says whether its students are shown. */
data class StudentLinksVisibleClass(val results: ClassResults, val rows: List<StudentResultsRow>, val open: Boolean)

/** A subject as the screen draws it. [classes] is only filled in while the subject is [open]. */
data class StudentLinksVisibleSubject(val results: SubjectResults, val open: Boolean, val classes: List<StudentLinksVisibleClass>)

/**
 * What the list shows for the [search] and the ids the person has [opened] (subject ids and class ids). Everything starts closed; a search opens whatever matches and
 * hides the classes and subjects with no matching student.
 */
fun studentLinksVisible(subjects: List<SubjectResults>, search: String, opened: Set<String>): List<StudentLinksVisibleSubject> {
    val needle = search.trim().lowercase()
    val searching = needle.isNotEmpty()
    return subjects.mapNotNull { subject ->
        val matching = subject.classes.map { schoolClass ->
            val rows = schoolClass.students.filter { !searching || it.student.name.lowercase().contains(needle) || (it.student.studentNo ?: "").lowercase().contains(needle) }
            StudentLinksVisibleClass(schoolClass, rows, open = schoolClass.schoolClass.id in opened || searching)
        }.filter { !searching || it.rows.isNotEmpty() }
        if (matching.isEmpty()) return@mapNotNull null
        val open = subject.subject.id in opened || searching
        StudentLinksVisibleSubject(subject, open, if (open) matching else emptyList())
    }
}

interface FacultyStudentResultsRepository {
    suspend fun subjects(): List<SubjectResults>
}

class LoadStudentResults(private val repository: FacultyStudentResultsRepository) {
    suspend operator fun invoke(): SchoolOutcome<List<SubjectResults>> = schoolOutcomeOf { repository.subjects() }
}

class FacultyStudentResultsServerRepository(private val api: SchoolApi) : FacultyStudentResultsRepository {
    override suspend fun subjects(): List<SubjectResults> = api.resultsBySubject()
}

/** What a link dialog shows of a link: the line about it, whether there is one to take back, and the address and PIN only while they can be copied as they are. */
data class StudentLinkView(val line: String, val active: Boolean, val url: String?, val pin: String?)

/** What Copy link handed over: the text for the clipboard and whether a new link had to be made for it. */
data class StudentLinkCopy(val url: String, val madeNew: Boolean)

/** One link (a student's or a subject's) as the dialogs need it. */
interface FacultyStudentLinkRepository {
    suspend fun status(): StudentLinkView
    /** Asks the server now and hands over the link as it is while it is good; makes a new one only when it has expired, is missing or can't be copied. */
    suspend fun copy(): StudentLinkCopy
    suspend fun takeBack()
}

class LoadStudentLinkStatus(private val repository: FacultyStudentLinkRepository) {
    suspend operator fun invoke(): SchoolOutcome<StudentLinkView> = schoolOutcomeOf { repository.status() }
}

class CopyStudentLink(private val repository: FacultyStudentLinkRepository) {
    suspend operator fun invoke(): SchoolOutcome<StudentLinkCopy> = schoolOutcomeOf { repository.copy() }
}

class TakeBackStudentLink(private val repository: FacultyStudentLinkRepository) {
    suspend operator fun invoke(): SchoolOutcome<Unit> = schoolOutcomeOf { repository.takeBack() }
}

/** A student's personal link (one hour, with a PIN). */
class FacultyStudentLinkServerRepository(private val api: SchoolApi, private val studentId: String, private val subjectId: String? = null) : FacultyStudentLinkRepository {
    override suspend fun status(): StudentLinkView {
        val status = api.linkStatus(studentId, subjectId)
        return StudentLinkView(linkLine(status), status.active, status.takeIf { it.canCopy }?.url, status.takeIf { it.canCopy }?.pin)
    }

    override suspend fun copy(): StudentLinkCopy = api.linkToCopy(studentId, subjectId).let { StudentLinkCopy(it.url, it.madeNew) }
    override suspend fun takeBack() { api.revokeLink(studentId, subjectId) }
}

/** A subject's link for all its classes (one day, no PIN). */
class FacultySubjectLinkServerRepository(private val api: SchoolApi, private val subjectId: String) : FacultyStudentLinkRepository {
    override suspend fun status(): StudentLinkView {
        val status = api.subjectLinkStatus(subjectId)
        return StudentLinkView(subjectLinkLine(status), status.active, status.takeIf { it.canCopy }?.url, pin = null)
    }

    override suspend fun copy(): StudentLinkCopy = api.subjectLinkToCopy(subjectId).let { StudentLinkCopy(it.url, it.madeNew) }
    override suspend fun takeBack() { api.revokeSubjectLink(subjectId) }
}
