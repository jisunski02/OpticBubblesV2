package dev.jaysonguillen.opticbubbles.ui

// Teaching setup: subjects, this year's classes, who teaches each class, and adding students. The server enforces who may; this is what the screen can ask for.

/** Everything the teaching screen lists: the current year (null before the superadmin sets one), its subjects and classes, and the active faculty a class can be given to. */
data class TeachingSnapshot(val year: YearEntry?, val subjects: List<SubjectRef>, val classes: List<ClassEntry>, val faculty: List<SchoolUser>) {
    fun classesOf(subject: SubjectRef): List<ClassEntry> = classes.filter { it.subject.id == subject.id }
}

interface AdminTeachingRepository {
    suspend fun snapshot(): TeachingSnapshot
    suspend fun createSubject(name: String)
    suspend fun createClass(subjectId: String, name: String, yearId: String)
    suspend fun addStudent(classId: String, name: String, studentNo: String)
    suspend fun assignTeacher(classId: String, teacherId: String)
    suspend fun removeTeacher(classId: String, teacherId: String)
}

class LoadTeaching(private val repository: AdminTeachingRepository) {
    suspend operator fun invoke(): SchoolOutcome<TeachingSnapshot> = schoolOutcomeOf { repository.snapshot() }
}

class CreateTeachingSubject(private val repository: AdminTeachingRepository) {
    suspend operator fun invoke(name: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.createSubject(name) }
}

class CreateTeachingClass(private val repository: AdminTeachingRepository) {
    suspend operator fun invoke(subjectId: String, name: String, yearId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.createClass(subjectId, name, yearId) }
}

class AddTeachingStudent(private val repository: AdminTeachingRepository) {
    suspend operator fun invoke(classId: String, name: String, studentNo: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.addStudent(classId, name, studentNo) }
}

/** Gives a class a teacher ([teaches] true) or takes the class from them. */
class ChangeClassTeacher(private val repository: AdminTeachingRepository) {
    suspend operator fun invoke(classId: String, teacherId: String, teaches: Boolean): SchoolOutcome<Unit> =
        schoolOutcomeOf { if (teaches) repository.assignTeacher(classId, teacherId) else repository.removeTeacher(classId, teacherId) }
}

class AdminTeachingServerRepository(private val api: SchoolApi) : AdminTeachingRepository {
    override suspend fun snapshot(): TeachingSnapshot {
        val year = api.currentYear()
        return TeachingSnapshot(year, api.subjectList(), year?.let { api.classes(it.id) }.orEmpty(), api.users().filter { it.role == "faculty" && it.status == "active" })
    }

    override suspend fun createSubject(name: String) = api.createSubject(name)
    override suspend fun createClass(subjectId: String, name: String, yearId: String) = api.createClass(subjectId, name, yearId)
    override suspend fun addStudent(classId: String, name: String, studentNo: String) = api.addStudent(classId, name, studentNo)
    override suspend fun assignTeacher(classId: String, teacherId: String) = api.assignTeacher(classId, teacherId)
    override suspend fun removeTeacher(classId: String, teacherId: String) = api.removeTeacher(classId, teacherId)
}

fun teachersLine(schoolClass: ClassEntry): String =
    if (schoolClass.faculty.isEmpty()) "No teacher yet" else "Taught by " + schoolClass.faculty.joinToString(", ") { it.name }
