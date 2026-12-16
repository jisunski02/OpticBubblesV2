package dev.jaysonguillen.opticbubbles.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The parts of the app faculty use that an admin or the superadmin can switch: board exams (one switch for all faculty; off hides it from every teacher) and scanning
// (a switch for all faculty and one for each teacher; off greys out their scan buttons and the school refuses their uploads). The school's server keeps the rules.

/** Board exams and scanning, as the school words them, and whether faculty have each. */
@Serializable data class AdminFacultyFeature(val code: String, val label: String = "", val allowed: Boolean = true)

/** One teacher and whether they may scan (a teacher can be switched off on their own, on top of the school-wide switch). */
@Serializable data class AdminScanningTeacher(val id: String, val name: String, val email: String = "", val allowed: Boolean = true)

@Serializable
data class AdminFacultyFeaturesData(
    val features: List<AdminFacultyFeature> = emptyList(),
    @SerialName("scanning_users") val scanningTeachers: List<AdminScanningTeacher> = emptyList(),
) {
    fun feature(code: String): AdminFacultyFeature? = features.firstOrNull { it.code == code }

    /** Whether scanning is on for all faculty (when it is off, no teacher's own switch can turn it back on). */
    val scanningForAll: Boolean get() = feature(Capabilities.SCAN_SHEETS)?.allowed ?: true
}

/** The line under a teacher's switch: why it cannot be on, or who it is. */
fun adminScanningTeacherLine(teacher: AdminScanningTeacher, scanningForAll: Boolean): String = when {
    !scanningForAll -> "Off for all faculty"
    !teacher.allowed -> "Switched off for this teacher"
    else -> teacher.email
}

interface AdminFacultyFeaturesRepository {
    suspend fun load(): AdminFacultyFeaturesData
    suspend fun setFeature(code: String, allowed: Boolean)
    suspend fun setTeacherScanning(teacherId: String, allowed: Boolean)
}

class LoadFacultyFeatures(private val repository: AdminFacultyFeaturesRepository) {
    suspend operator fun invoke(): SchoolOutcome<AdminFacultyFeaturesData> = schoolOutcomeOf { repository.load() }
}

class ChangeFacultyFeature(private val repository: AdminFacultyFeaturesRepository) {
    suspend operator fun invoke(code: String, allowed: Boolean): SchoolOutcome<Unit> = schoolOutcomeOf { repository.setFeature(code, allowed) }
}

class ChangeTeacherScanning(private val repository: AdminFacultyFeaturesRepository) {
    suspend operator fun invoke(teacherId: String, allowed: Boolean): SchoolOutcome<Unit> = schoolOutcomeOf { repository.setTeacherScanning(teacherId, allowed) }
}

/** What the server answers to a change; only that it was accepted. */
@Serializable private data class AdminFacultyFeatureReply(val allowed: Boolean = true)

/** The data layer: the school's server through [SchoolApi]. */
class AdminFacultyFeaturesServerRepository(private val api: SchoolApi) : AdminFacultyFeaturesRepository {
    override suspend fun load(): AdminFacultyFeaturesData = api.session.get("/v1/faculty-features", AdminFacultyFeaturesData.serializer())

    override suspend fun setFeature(code: String, allowed: Boolean) {
        api.session.put("/v1/faculty-features/$code", buildJsonObject { put("allowed", allowed) }.toString(), AdminFacultyFeatureReply.serializer())
    }

    override suspend fun setTeacherScanning(teacherId: String, allowed: Boolean) {
        api.session.put("/v1/faculty-features/scan_sheets/users/$teacherId", buildJsonObject { put("allowed", allowed) }.toString(), AdminFacultyFeatureReply.serializer())
    }
}
