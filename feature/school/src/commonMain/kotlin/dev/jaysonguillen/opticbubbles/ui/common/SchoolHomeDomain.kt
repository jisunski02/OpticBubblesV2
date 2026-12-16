package dev.jaysonguillen.opticbubbles.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The domain of the superadmin's home: the school at a glance (people, teaching, sheets scanned and how they did, what waits) as the server counts it.

@Serializable data class SchoolHomeYear(val id: String = "", val label: String = "")

@Serializable
data class SchoolHomePeople(
    val superadmin: Int = 0, val admin: Int = 0, val faculty: Int = 0, val invited: Int = 0, val disabled: Int = 0, val online: Int = 0,
) {
    /** People who can sign in. */
    val active: Int get() = superadmin + admin + faculty
}

@Serializable data class SchoolHomeTeaching(val subjects: Int = 0, val classes: Int = 0, val students: Int = 0)

@Serializable data class SchoolHomeDay(val day: String = "", val sheets: Int = 0)

@Serializable
data class SchoolHomeScans(
    val total: Int = 0, val today: Int = 0, val passed: Int = 0,
    @SerialName("average_percent") val averagePercent: Int = 0,
    @SerialName("per_day") val perDay: List<SchoolHomeDay> = emptyList(),
)

@Serializable data class SchoolHomeTeacher(val name: String = "", val sheets: Int = 0)

@Serializable data class SchoolHomeWaiting(val corrections: Int = 0, val rechecks: Int = 0, val invitations: Int = 0) {
    val total: Int get() = corrections + rechecks + invitations
}

/** The school at a glance, as `GET /v1/overview` answers it. */
@Serializable
data class SchoolHomeData(
    @SerialName("school_year") val schoolYear: SchoolHomeYear? = null,
    @SerialName("passing_mark") val passingMark: Int = 75,
    val people: SchoolHomePeople = SchoolHomePeople(),
    val teaching: SchoolHomeTeaching = SchoolHomeTeaching(),
    val scans: SchoolHomeScans = SchoolHomeScans(),
    @SerialName("top_teachers") val topTeachers: List<SchoolHomeTeacher> = emptyList(),
    val waiting: SchoolHomeWaiting = SchoolHomeWaiting(),
)

/** How many of the sheets passed, as a whole percent; 0 when nothing has been scanned. */
fun schoolHomePassPercent(scans: SchoolHomeScans): Int = if (scans.total == 0) 0 else scans.passed * 100 / scans.total

/** The tallest bar of the daily chart, never zero, so the bars scale and an empty fortnight does not divide by zero. */
fun schoolHomeChartTop(days: List<SchoolHomeDay>): Int = maxOf(1, days.maxOfOrNull { it.sheets } ?: 0)

/** The day's short label under a bar: the day of the month. */
fun schoolHomeDayLabel(day: String): String = day.takeLast(2).trimStart('0').ifEmpty { "0" }

/** One sentence about the last fortnight. */
fun schoolHomeActivityLine(scans: SchoolHomeScans): String {
    val fortnight = scans.perDay.sumOf { it.sheets }
    return when {
        scans.total == 0 -> "No sheet has been scanned yet."
        fortnight == 0 -> "Nothing scanned in the last 14 days."
        else -> "$fortnight sheet${if (fortnight == 1) "" else "s"} in the last 14 days, ${scans.today} today."
    }
}

/** The people chart's slices: each role with its count, in the order shown; roles nobody has are left out. */
fun schoolHomePeopleSlices(people: SchoolHomePeople): List<Pair<String, Int>> =
    listOf("Superadmin" to people.superadmin, "Admins" to people.admin, "Faculty" to people.faculty).filter { it.second > 0 }

/** The most a teacher scanned, never zero, to scale the teachers' bars. */
fun schoolHomeTeacherTop(teachers: List<SchoolHomeTeacher>): Int = maxOf(1, teachers.maxOfOrNull { it.sheets } ?: 0)

interface SchoolHomeRepository {
    suspend fun overview(): SchoolHomeData
}

class LoadSchoolHome(private val repository: SchoolHomeRepository) {
    suspend operator fun invoke(): SchoolOutcome<SchoolHomeData> = schoolOutcomeOf { repository.overview() }
}

/** The data layer: the school's server through [SchoolApi]. */
class SchoolHomeServerRepository(private val api: SchoolApi) : SchoolHomeRepository {
    override suspend fun overview(): SchoolHomeData = api.session.get("/v1/overview", SchoolHomeData.serializer())
}
