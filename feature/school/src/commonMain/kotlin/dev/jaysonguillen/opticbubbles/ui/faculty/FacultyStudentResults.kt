package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.ScanSource
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// What the Student links screen shows: every subject with its classes, the students in them and the scores they have, plus a status that says
// whether all the scores of a subject are in yet. The grouping and the statuses are plain functions so they can be tested without a server.

/**
 * One student's score on one exam (an answer key): the latest sheet scanned for them. [takenAt] is when the sheet was scanned (the exam was taken) and
 * [recordedAt] when its result was saved on the school's server, both as the server wrote them (ISO 8601, "" if it didn't say).
 */
data class ExamResult(
    val examName: String, val score: Int, val total: Int, val passed: Boolean, val takenAt: String = "", val recordedAt: String = "",
    val keyId: String = "",
    /** Whether the school has released this exam's results to the student's class, so the student's page shows the score; null when that isn't known. */
    val released: Boolean? = null,
    /** How the sheet was checked (camera, an uploaded picture or an online assessment), as the server says. */
    val source: ScanSource = ScanSource.Camera,
) {
    val percent: Int get() = if (total == 0) 0 else score * 100 / total
}

data class StudentResultsRow(val student: StudentEntry, val results: List<ExamResult>)

/** A class with its roster, the exams that have been scanned for it and the sheets that nobody has been named for yet. */
data class ClassResults(val schoolClass: ClassEntry, val students: List<StudentResultsRow>, val exams: List<String>, val unnamedSheets: Int)

data class SubjectResults(val subject: SubjectRef, val classes: List<ClassResults>)

/** Whether the scores for a class or a subject are all in. [word] is the one word shown on its label. */
enum class ScoreStatus(val word: String) { NoScores("Pending"), Incomplete("Incomplete"), Complete("Complete") }

data class ScoreStatusLine(val status: ScoreStatus, val label: String, val detail: String)

private fun countedNoun(count: Int, one: String, many: String = one + "s") = "$count ${if (count == 1) one else many}"

/** Scores still to come in a class: for every exam scanned, the enrolled students who have no sheet for it. */
fun ClassResults.missingScores(): Int = students.sumOf { row -> exams.size - row.results.size }

/**
 * A class with no sheet at all has no scores yet. Otherwise it is complete when every enrolled student has a score for every exam that has been
 * scanned for the class and no sheet is waiting to be named; anything else is incomplete, and the detail says what is missing.
 */
fun ClassResults.status(): ScoreStatusLine {
    if (exams.isEmpty() && unnamedSheets == 0) return ScoreStatusLine(ScoreStatus.NoScores, ScoreStatus.NoScores.word, "Nothing has been scanned for this class.")
    val missing = missingScores()
    if (missing == 0 && unnamedSheets == 0) {
        return ScoreStatusLine(ScoreStatus.Complete, ScoreStatus.Complete.word, "All ${countedNoun(students.size, "student")} scored on ${countedNoun(exams.size, "exam")}.")
    }
    val parts = buildList {
        if (missing > 0) add("${countedNoun(missing, "score")} still to come")
        if (unnamedSheets > 0) add("${countedNoun(unnamedSheets, "sheet")} not named yet")
    }
    return ScoreStatusLine(ScoreStatus.Incomplete, ScoreStatus.Incomplete.word, parts.joinToString(", ").replaceFirstChar { it.uppercase() } + ".")
}

/** Students in a class who have at least one score. */
fun ClassResults.scoredStudents(): Int = students.count { it.results.isNotEmpty() }

/** A subject is complete only when every one of its classes is; it has no scores only when none of its classes has any. */
fun SubjectResults.status(): ScoreStatusLine {
    val statuses = classes.map { it.status() }
    return when {
        classes.isEmpty() || statuses.all { it.status == ScoreStatus.NoScores } ->
            ScoreStatusLine(ScoreStatus.NoScores, ScoreStatus.NoScores.word, if (classes.isEmpty()) "No classes this year." else "Nothing has been scanned for ${countedNoun(classes.size, "class", "classes")} yet.")
        statuses.all { it.status == ScoreStatus.Complete } ->
            ScoreStatusLine(ScoreStatus.Complete, ScoreStatus.Complete.word, "Every class has all its scores: ready for checking.")
        else -> {
            val missing = classes.sumOf { it.missingScores() }
            val unnamed = classes.sumOf { it.unnamedSheets }
            val empty = statuses.count { it.status == ScoreStatus.NoScores }
            val parts = buildList {
                if (missing > 0) add("${countedNoun(missing, "score")} still to come")
                if (unnamed > 0) add("${countedNoun(unnamed, "sheet")} not named yet")
                if (empty > 0) add("${countedNoun(empty, "class", "classes")} with no scores")
            }
            ScoreStatusLine(ScoreStatus.Incomplete, ScoreStatus.Incomplete.word, "Not ready for checking: " + parts.joinToString(", ") + ".")
        }
    }
}

/** What the server says about one scanned sheet of a class (`GET /v1/classes/{id}/scans`). */
@Serializable
data class ClassScanLine(
    val id: String, val key: ScanKeyRef, val student: ScanStudentRef? = null,
    val score: Int = 0, val total: Int = 0, val passed: Boolean = false,
    @SerialName("scanned_at") val scannedAt: String = "", @SerialName("uploaded_at") val uploadedAt: String = "",
    /** "camera", "upload" or "online"; an older server sends nothing, which reads as camera. */
    val source: String? = null,
)
@Serializable data class ScanKeyRef(val id: String, val name: String = "")
@Serializable data class ScanStudentRef(val id: String, val name: String = "")

/**
 * Puts a class's sheets against its roster. [scans] come newest first, so when a student was scanned twice for the same exam the newer sheet counts.
 * Students are listed by name; each student's results follow the order the exams were first seen. [released] says, per exam (key id), whether its results are
 * released to this class.
 */
fun buildClassResults(schoolClass: ClassEntry, roster: List<StudentEntry>, scans: List<ClassScanLine>, released: Map<String, Boolean> = emptyMap()): ClassResults {
    val examNames = LinkedHashMap<String, String>()
    for (scan in scans.asReversed()) if (scan.key.id !in examNames) examNames[scan.key.id] = scan.key.name
    val named = scans.filter { it.student != null }
    val rows = roster.filter { !it.archived }.sortedBy { it.name.lowercase() }.map { student ->
        val own = named.filter { it.student?.id == student.id }.distinctBy { it.key.id }
        val results = examNames.keys.mapNotNull { keyId -> own.firstOrNull { it.key.id == keyId } }
            .map { ExamResult(it.key.name, it.score, it.total, it.passed, it.scannedAt, it.uploadedAt, it.key.id, released[it.key.id], ScanSource.fromCode(it.source)) }
        StudentResultsRow(student, results)
    }
    return ClassResults(schoolClass, rows, examNames.values.toList(), unnamedSheets = scans.count { it.student == null })
}

@Serializable private data class ResultsRosterReply(val students: List<ResultsRosterStudent>)
@Serializable
private data class ResultsRosterStudent(
    val id: String, val name: String, @SerialName("student_no") val studentNo: String? = null, val archived: Boolean = false, val enrollment: String = "enrolled",
)
@Serializable private data class ClassScansReply(val scans: List<ClassScanLine>)

/** Every subject the person can see this year, with its classes, students and scores. Subjects and classes are listed by name. */
suspend fun SchoolApi.resultsBySubject(): List<SubjectResults> {
    val year = currentYear() ?: return emptyList()
    val perClass = classes(year.id).map { schoolClass ->
        val roster = session.get("/v1/classes/${schoolClass.id}/students", ResultsRosterReply.serializer()).students
            .filter { it.enrollment == "enrolled" }.map { StudentEntry(it.id, it.name, it.studentNo, it.archived) }
        val scans = buildList {
            var offset = 0
            while (true) {
                val page = session.get("/v1/classes/${schoolClass.id}/scans?limit=100&offset=$offset", ClassScansReply.serializer()).scans
                if (page.isEmpty()) break
                addAll(page)
                offset += page.size
            }
        }
        // Whether each exam's results are released to this class (what the student's page shows); an exam whose releases can't be read is left unknown.
        val released = scans.map { it.key.id }.distinct().mapNotNull { keyId ->
            val classIds = try { releasedClasses(keyId) } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) { null }
            classIds?.let { keyId to (schoolClass.id in it) }
        }.toMap()
        buildClassResults(schoolClass, roster, scans, released)
    }
    return perClass.groupBy { it.schoolClass.subject.id }.map { (_, classes) ->
        SubjectResults(classes.first().schoolClass.subject, classes.sortedBy { it.schoolClass.name.lowercase() })
    }.sortedBy { it.subject.name.lowercase() }
}
