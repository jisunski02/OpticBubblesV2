package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.Downloaded
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanSource
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable private data class YearsReply(@SerialName("school_years") val schoolYears: List<RemoteYear>)
@Serializable private data class RemoteYear(val id: String, val label: String, @SerialName("is_current") val isCurrent: Boolean = false, @SerialName("passing_mark") val passingMark: Int? = null)
@Serializable private data class SubjectsReply(val subjects: List<RemoteSubject>)
@Serializable private data class RemoteSubject(val id: String, val name: String, @SerialName("passing_mark") val passingMark: Int? = null, val archived: Boolean = false)
@Serializable private data class RemoteRef(val id: String, val name: String = "")
@Serializable private data class ClassesReply(val classes: List<RemoteClass>)
/** [passingMark] is the one passing rate of the class's school year (and term): it applies to every exam of the class. */
@Serializable private data class RemoteClass(val id: String, val name: String, val subject: RemoteRef, @SerialName("passing_mark") val passingMark: Int? = null, val archived: Boolean = false)
@Serializable private data class StudentsReply(val students: List<RemoteStudent>)
@Serializable private data class RemoteStudent(val id: String, val name: String, val archived: Boolean = false, val enrollment: String = "enrolled")
@Serializable private data class KeysReply(val keys: List<RemoteKeyHeader>)
@Serializable private data class RemoteKeyHeader(val id: String, val status: String, val archived: Boolean = false)
@Serializable
private data class RemoteKey(
    val id: String, val name: String, val questions: Int, val choices: Int, @SerialName("max_correct") val maxCorrect: Int = 1,
    @SerialName("passing_mark") val passingMark: Int? = null, val answers: String = "",
    @SerialName("also_accept") val alsoAccept: List<String> = emptyList(),
)

@Serializable private data class ScansReply(val scans: List<RemoteScanHeader>)
@Serializable private data class RemoteScanHeader(val id: String, val key: RemoteRef, val student: RemoteRef? = null, val source: String? = null)
@Serializable
private data class RemoteScan(
    val id: String, val key: RemoteRef, val student: RemoteRef? = null, val answers: String = "", @SerialName("scan_no") val scanNo: Int? = null,
    @SerialName("scanned_at") val scannedAt: String = "",
    /** "camera", "upload" or "online"; a server that says nothing means camera. */
    val source: String? = null,
)

/** How many of one kind of thing a download added and updated. */
data class Counts(val added: Int = 0, val updated: Int = 0) {
    internal fun with(saved: Downloaded) = if (saved.created) copy(added = added + 1) else copy(updated = updated + 1)
}

data class DownloadSummary(val subjects: Counts, val classes: Counts, val students: Counts, val keys: Counts, val hasCurrentYear: Boolean, val scans: Counts = Counts()) {
    val isEmpty: Boolean get() = listOf(subjects, classes, students, keys, scans).all { it.added == 0 && it.updated == 0 }

    /** One plain sentence for the screen. */
    fun describe(): String = when {
        !hasCurrentYear && subjects.added + subjects.updated == 0 -> "Your school has no classes for you yet."
        isEmpty -> "Your school has nothing for you yet."
        else -> {
            val newThings = listOf("subject" to subjects.added, "class" to classes.added, "student" to students.added, "answer key" to keys.added, "score" to scans.added)
                .filter { it.second > 0 }.joinToString(", ") { (name, count) -> "$count ${if (count == 1) name else if (name == "class") "classes" else name + "s"}" }
            if (newThings.isEmpty()) "Everything is up to date." else "Added $newThings."
        }
    }
}

/**
 * Brings the teacher's subjects, this school year's classes with their students, and the approved answer keys from the school's server onto
 * this device. It only adds and updates: nothing is deleted, and anything made on the device is left alone. Downloaded rows are remembered by
 * the server's id, so doing it again updates them instead of copying them. A failure partway leaves what was already saved, and doing it again carries on.
 */
class SchoolDownload(private val session: SessionManager, private val repository: Repository) {
    suspend fun run(): DownloadSummary {
        var subjects = Counts()
        var classes = Counts()
        var students = Counts()
        var keys = Counts()
        var scans = Counts()
        val localClasses = mutableMapOf<String, Long>()
        val localSubjects = mutableMapOf<String, Long>()
        val subjectMarks = mutableMapOf<Long, Int>()

        for (subject in session.get("/v1/subjects", SubjectsReply.serializer()).subjects.filter { !it.archived }) {
            // A subject has no passing mark of its own: one rate applies to every exam, and it comes with each class below.
            val saved = repository.saveDownloadedSubject(subject.id, subject.name, null)
            localSubjects[subject.id] = saved.id
            subjects = subjects.with(saved)
        }

        val currentYear = session.get("/v1/school-years", YearsReply.serializer()).schoolYears.firstOrNull { it.isCurrent }
        // The app's own passing mark follows the school's rate for the current year, so what Settings shows is the school's, not something typed here.
        currentYear?.passingMark?.let { repository.setPassingMark(it) }
        if (currentYear != null) {
            val remoteClasses = session.get("/v1/classes?school_year=${currentYear.id}", ClassesReply.serializer()).classes.filter { !it.archived }
            for (remoteClass in remoteClasses) {
                val subjectId = localSubjects[remoteClass.subject.id] ?: continue
                // The class keeps the rate of its school year, so a later year's rate never changes what its scores said.
                val savedClass = repository.saveDownloadedClass(remoteClass.id, subjectId, remoteClass.name, remoteClass.passingMark)
                remoteClass.passingMark?.let { subjectMarks.getOrPut(subjectId) { it } }
                classes = classes.with(savedClass)
                localClasses[remoteClass.id] = savedClass.id
                val roster = session.get("/v1/classes/${remoteClass.id}/students", StudentsReply.serializer()).students
                for (student in roster.filter { !it.archived && it.enrollment == "enrolled" }) {
                    students = students.with(repository.saveDownloadedStudent(student.id, savedClass.id, student.name))
                }
            }
        }

        // The subject shows the rate of its current classes, as the one passing rate.
        for ((subjectId, mark) in subjectMarks) repository.setSubjectPassingMark(subjectId, mark)

        for ((remoteSubjectId, subjectId) in localSubjects) {
            val headers = session.get("/v1/subjects/$remoteSubjectId/keys", KeysReply.serializer()).keys
            for (header in headers.filter { !it.archived && it.status in USABLE_KEY_STATUSES }) {
                val key = session.get("/v1/keys/${header.id}", RemoteKey.serializer())
                val saved = repository.saveDownloadedKey(
                    key.id, subjectId, key.name, SheetSpec(key.questions, key.choices), key.answers, key.alsoAccept.joinToString(","), key.maxCorrect, null,
                )
                keys = keys.with(saved)
            }
        }

        // The scores already made for these classes (on another device, or earlier): each sheet is fetched once, then remembered.
        for ((remoteClassId, classId) in localClasses) {
            var offset = 0
            while (true) {
                val page = session.get("/v1/classes/$remoteClassId/scans?limit=100&offset=$offset", ScansReply.serializer()).scans
                if (page.isEmpty()) break
                offset += page.size
                val known = repository.knownScanIds()
                // Scores saved before the school said how they were checked get their real tag now (a no-op for the ones this device sent itself).
                for (header in page.filter { it.id in known && it.source != null }) repository.setDownloadedResultSource(header.id, ScanSource.fromCode(header.source))
                for (header in page.filter { it.id !in known }) {
                    val keyId = repository.localIdOfRemoteKey(header.key.id) ?: continue
                    val key = repository.key(keyId).first() ?: continue
                    val scan = session.get("/v1/scans/${header.id}", RemoteScan.serializer())
                    if (scan.answers.length != key.spec.questions) continue
                    val studentId = scan.student?.let { repository.localIdOfRemoteStudent(it.id, classId) }
                    val when_ = runCatching { kotlin.time.Instant.parse(scan.scannedAt).toEpochMilliseconds() }.getOrDefault(0L)
                    if (repository.saveDownloadedResult(scan.id, classId, studentId, key, scan.answers, when_, scan.scanNo, ScanSource.fromCode(scan.source))) scans = scans.copy(added = scans.added + 1)
                }
            }
        }
        return DownloadSummary(subjects, classes, students, keys, hasCurrentYear = currentYear != null, scans = scans)
    }

    private companion object {
        /** Drafts and keys waiting for approval aren't ready to score with. */
        val USABLE_KEY_STATUSES = setOf("approved", "locked")
    }
}
