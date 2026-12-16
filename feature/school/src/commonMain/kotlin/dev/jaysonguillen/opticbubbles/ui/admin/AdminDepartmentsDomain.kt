package dev.jaysonguillen.opticbubbles.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Departments (colleges): every faculty member belongs to one, and an admin heads each, looking over its faculty. The school's server keeps the rules (only a superadmin
// makes departments and names heads; an admin or the superadmin moves faculty; a department with faculty cannot be archived); this file holds the models, the words and
// the calls.

/** A person named: the head of a department. */
@Serializable data class AdminDepartmentPerson(val id: String, val name: String, val email: String = "")

/** One department as the list shows it: its head and how many faculty it has (and how many of them have an active account). */
@Serializable
data class AdminDepartment(val id: String, val name: String, val head: AdminDepartmentPerson? = null, val faculty: Int = 0, val active: Int = 0)

/** A faculty member of a department, as its head sees them. */
@Serializable
data class AdminDepartmentMember(
    val id: String, val name: String, val email: String = "", val status: String = "active", val online: Boolean = false,
    @SerialName("last_active_at") val lastActiveAt: String? = null, val classes: Int = 0,
)

/** One department with its faculty. */
@Serializable
data class AdminDepartmentDetail(val id: String, val name: String, val head: AdminDepartmentPerson? = null, val faculty: List<AdminDepartmentMember> = emptyList())

@Serializable private data class AdminDepartmentsReply(val departments: List<AdminDepartment> = emptyList())

/** The answer to "how is this faculty member doing": online now, or when they were last seen; an account that is not active says so. */
fun adminDepartmentMemberLine(member: AdminDepartmentMember): String = when {
    member.status != "active" -> member.status.replaceFirstChar { it.uppercase() }
    member.online -> "Online now"
    member.lastActiveAt != null -> "Last seen ${signedInAt(member.lastActiveAt)}"
    else -> "Hasn't signed in yet"
}

/** A name a department can be given: not blank, up to 160 characters. */
fun adminDepartmentNameProblem(name: String): String? = when {
    name.isBlank() -> "Give the department a name."
    name.trim().length > 160 -> "The name can be up to 160 characters."
    else -> null
}

/** Why a department cannot be archived yet, or null when it can: its faculty are moved out first. */
fun adminDepartmentArchiveBlock(department: AdminDepartmentDetail): String? =
    if (department.faculty.isEmpty()) null else "Move its ${department.faculty.size} faculty to another department first."

// ---- The school's calls --------------------------------------------------------------------------------------------------

suspend fun SchoolApi.departments(): List<AdminDepartment> = session.get("/v1/departments", AdminDepartmentsReply.serializer()).departments

suspend fun SchoolApi.department(id: String): AdminDepartmentDetail = session.get("/v1/departments/$id", AdminDepartmentDetail.serializer())

suspend fun SchoolApi.makeDepartment(name: String, headId: String?) {
    session.post("/v1/departments", buildJsonObject { put("name", name.trim()); if (headId != null) put("head_id", headId) }.toString(), JsonElement.serializer())
}

/** Renames and/or changes the head; a null [headId] with [changeHead] set takes the head away. */
suspend fun SchoolApi.changeDepartment(id: String, name: String?, changeHead: Boolean, headId: String?) {
    val body = buildJsonObject {
        if (name != null) put("name", name.trim())
        if (changeHead) put("head_id", if (headId == null) JsonNull else JsonPrimitive(headId))
    }.toString()
    session.patch("/v1/departments/$id", body, JsonElement.serializer())
}

suspend fun SchoolApi.archiveDepartment(id: String) = session.delete("/v1/departments/$id")

suspend fun SchoolApi.moveFaculty(userId: String, departmentId: String) {
    session.put("/v1/users/$userId/department", buildJsonObject { put("department_id", departmentId) }.toString(), JsonElement.serializer())
}

// ---- Repository and use cases --------------------------------------------------------------------------------------------

interface AdminDepartmentsRepository {
    suspend fun departments(): List<AdminDepartment>
    suspend fun department(id: String): AdminDepartmentDetail
    /** The admins a department can be headed by. */
    suspend fun admins(): List<AdminDepartmentPerson>
    suspend fun make(name: String, headId: String?)
    suspend fun rename(id: String, name: String)
    suspend fun setHead(id: String, headId: String?)
    suspend fun archive(id: String)
    suspend fun move(userId: String, departmentId: String)
}

class LoadDepartments(private val repository: AdminDepartmentsRepository) {
    suspend operator fun invoke(): SchoolOutcome<List<AdminDepartment>> = schoolOutcomeOf { repository.departments() }
}

class LoadDepartment(private val repository: AdminDepartmentsRepository) {
    suspend operator fun invoke(id: String): SchoolOutcome<AdminDepartmentDetail> = schoolOutcomeOf { repository.department(id) }
}

class LoadDepartmentAdmins(private val repository: AdminDepartmentsRepository) {
    suspend operator fun invoke(): SchoolOutcome<List<AdminDepartmentPerson>> = schoolOutcomeOf { repository.admins() }
}

class MakeDepartment(private val repository: AdminDepartmentsRepository) {
    suspend operator fun invoke(name: String, headId: String?): SchoolOutcome<Unit> {
        adminDepartmentNameProblem(name)?.let { return SchoolOutcome.Failure(it) }
        return schoolOutcomeOf { repository.make(name, headId) }
    }
}

class RenameDepartment(private val repository: AdminDepartmentsRepository) {
    suspend operator fun invoke(id: String, name: String): SchoolOutcome<Unit> {
        adminDepartmentNameProblem(name)?.let { return SchoolOutcome.Failure(it) }
        return schoolOutcomeOf { repository.rename(id, name) }
    }
}

class SetDepartmentHead(private val repository: AdminDepartmentsRepository) {
    suspend operator fun invoke(id: String, headId: String?): SchoolOutcome<Unit> = schoolOutcomeOf { repository.setHead(id, headId) }
}

class ArchiveDepartment(private val repository: AdminDepartmentsRepository) {
    suspend operator fun invoke(id: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.archive(id) }
}

class MoveFacultyToDepartment(private val repository: AdminDepartmentsRepository) {
    suspend operator fun invoke(userId: String, departmentId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.move(userId, departmentId) }
}

class AdminDepartmentsServerRepository(private val api: SchoolApi) : AdminDepartmentsRepository {
    override suspend fun departments() = api.departments()
    override suspend fun department(id: String) = api.department(id)
    override suspend fun admins() = api.users().filter { it.role == "admin" && it.status != "disabled" }.map { AdminDepartmentPerson(it.id, it.name, it.email) }
    override suspend fun make(name: String, headId: String?) = api.makeDepartment(name, headId)
    override suspend fun rename(id: String, name: String) = api.changeDepartment(id, name, changeHead = false, headId = null)
    override suspend fun setHead(id: String, headId: String?) = api.changeDepartment(id, null, changeHead = true, headId = headId)
    override suspend fun archive(id: String) = api.archiveDepartment(id)
    override suspend fun move(userId: String, departmentId: String) = api.moveFaculty(userId, departmentId)
}
