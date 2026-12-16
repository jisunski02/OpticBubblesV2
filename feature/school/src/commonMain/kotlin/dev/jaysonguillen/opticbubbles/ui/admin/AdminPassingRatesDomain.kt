package dev.jaysonguillen.opticbubbles.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The school's passing rate: one rate for every kind of exam, set for each school year and, if wanted, for one term of it. A year or term whose end date has passed is
// frozen (the server says `locked`), so last year's records never move. The school's server keeps the rules; this file holds the words and the arithmetic.

const val ADMIN_PASSING_RATE_MIN = 1
const val ADMIN_PASSING_RATE_MAX = 100

/** One term of a school year. [passingMark] is null while the term follows its year; [effective] is the rate that really applies. */
@Serializable
data class AdminPassingRateTerm(
    val id: String,
    val name: String = "",
    @SerialName("is_current") val current: Boolean = false,
    @SerialName("passing_mark") val passingMark: Int? = null,
    val effective: Int = 0,
    val locked: Boolean = false,
)

@Serializable
data class AdminPassingRateYear(
    val id: String,
    val label: String = "",
    @SerialName("is_current") val current: Boolean = false,
    @SerialName("starts_on") val startsOn: String = "",
    @SerialName("ends_on") val endsOn: String = "",
    @SerialName("passing_mark") val passingMark: Int = 0,
    val locked: Boolean = false,
    val terms: List<AdminPassingRateTerm> = emptyList(),
)

@Serializable
data class AdminPassingRatesData(
    @SerialName("default") val defaultMark: Int = 75,
    val years: List<AdminPassingRateYear> = emptyList(),
) {
    /** The year the school is in now (the one the big gauge shows); null when no year is marked current. */
    val currentYear: AdminPassingRateYear? get() = years.firstOrNull { it.current }
}

/** Keeps a rate a whole number from 1 to 100, which is all the school accepts. */
fun adminPassingRateClamp(rate: Int): Int = rate.coerceIn(ADMIN_PASSING_RATE_MIN, ADMIN_PASSING_RATE_MAX)

/** The rate after one tap of minus (-1) or plus (+1), never below 1 or above 100. */
fun adminPassingRateStep(rate: Int, direction: Int): Int = adminPassingRateClamp(rate + direction)

/** The words for a year: "2025-2026 · current" or "2025-2026 · ended" (a year that is neither is just its label). */
fun adminPassingRateYearLabel(year: AdminPassingRateYear): String = when {
    year.current -> "${year.label} · current"
    year.locked -> "${year.label} · ended"
    else -> year.label
}

/** A term follows its year until it is given a rate of its own. */
fun adminPassingRateFollowsYear(term: AdminPassingRateTerm): Boolean = term.passingMark == null

/** The line on a term row: what applies and where it comes from. */
fun adminPassingRateTermLine(term: AdminPassingRateTerm): String =
    if (adminPassingRateFollowsYear(term)) "Same as the year (${term.effective}%)" else "Its own rate: ${term.passingMark}%"

/** The school's years as they are listed: the current one first, then the rest newest first. */
fun adminPassingRatesInOrder(years: List<AdminPassingRateYear>): List<AdminPassingRateYear> =
    years.sortedWith(compareByDescending<AdminPassingRateYear> { it.current }.thenByDescending { it.startsOn })

/** The trend chart's points, a year's label and its rate, from the oldest year to the newest. */
fun adminPassingRatesTrend(years: List<AdminPassingRateYear>): List<Pair<String, Int>> =
    years.sortedBy { it.startsOn }.map { it.label to it.passingMark }

interface AdminPassingRatesRepository {
    suspend fun load(): AdminPassingRatesData
    suspend fun setYear(yearId: String, mark: Int)
    /** A null [mark] makes the term follow its year again. */
    suspend fun setTerm(termId: String, mark: Int?)
    suspend fun setDefault(mark: Int)
}

class LoadPassingRates(private val repository: AdminPassingRatesRepository) {
    suspend operator fun invoke(): SchoolOutcome<AdminPassingRatesData> = schoolOutcomeOf { repository.load() }
}

class ChangeYearPassingRate(private val repository: AdminPassingRatesRepository) {
    suspend operator fun invoke(yearId: String, mark: Int): SchoolOutcome<Unit> = schoolOutcomeOf { repository.setYear(yearId, adminPassingRateClamp(mark)) }
}

class ChangeTermPassingRate(private val repository: AdminPassingRatesRepository) {
    suspend operator fun invoke(termId: String, mark: Int?): SchoolOutcome<Unit> = schoolOutcomeOf { repository.setTerm(termId, mark?.let(::adminPassingRateClamp)) }
}

class ChangeDefaultPassingRate(private val repository: AdminPassingRatesRepository) {
    suspend operator fun invoke(mark: Int): SchoolOutcome<Unit> = schoolOutcomeOf { repository.setDefault(adminPassingRateClamp(mark)) }
}

/** What the server answers to a change; only that it was accepted. */
@Serializable private data class AdminPassingRateReply(@SerialName("passing_mark") val passingMark: Int? = null)

/** The data layer: the school's server through [SchoolApi]. */
class AdminPassingRatesServerRepository(private val api: SchoolApi) : AdminPassingRatesRepository {
    override suspend fun load(): AdminPassingRatesData = api.session.get("/v1/passing-rates", AdminPassingRatesData.serializer())

    override suspend fun setYear(yearId: String, mark: Int) {
        api.session.put("/v1/passing-rates/years/$yearId", buildJsonObject { put("passing_mark", mark) }.toString(), AdminPassingRateReply.serializer())
    }

    override suspend fun setTerm(termId: String, mark: Int?) {
        val body = buildJsonObject { if (mark == null) put("passing_mark", JsonNull) else put("passing_mark", mark) }.toString()
        api.session.put("/v1/passing-rates/terms/$termId", body, AdminPassingRateReply.serializer())
    }

    override suspend fun setDefault(mark: Int) {
        api.session.put("/v1/school-settings/passing-mark", buildJsonObject { put("passing_mark", mark) }.toString(), AdminPassingRateReply.serializer())
    }
}
