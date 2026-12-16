package dev.jaysonguillen.opticbubbles.ui

// The school calendar: years and their terms, and which year and term is current.

interface SuperadminCalendarRepository {
    suspend fun years(): List<YearEntry>
    suspend fun createYear(label: String, startsOn: String, endsOn: String)
    suspend fun createTerm(yearId: String, name: String, position: Int, startsOn: String, endsOn: String)
    suspend fun makeTermCurrent(termId: String)
    suspend fun makeYearCurrent(yearId: String)
}

/** A new term goes after the last one the year has. */
fun nextTermPosition(year: YearEntry): Int = (year.terms.maxOfOrNull { it.position } ?: 0) + 1

class LoadCalendar(private val repository: SuperadminCalendarRepository) {
    suspend operator fun invoke(): SchoolOutcome<List<YearEntry>> = schoolOutcomeOf { repository.years() }
}

class CreateSchoolYear(private val repository: SuperadminCalendarRepository) {
    suspend operator fun invoke(label: String, startsOn: String, endsOn: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.createYear(label, startsOn, endsOn) }
}

class AddSchoolTerm(private val repository: SuperadminCalendarRepository) {
    suspend operator fun invoke(year: YearEntry, name: String, startsOn: String, endsOn: String): SchoolOutcome<Unit> =
        schoolOutcomeOf { repository.createTerm(year.id, name, nextTermPosition(year), startsOn, endsOn) }
}

class MakeTermCurrent(private val repository: SuperadminCalendarRepository) {
    suspend operator fun invoke(termId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.makeTermCurrent(termId) }
}

class MakeYearCurrent(private val repository: SuperadminCalendarRepository) {
    suspend operator fun invoke(yearId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.makeYearCurrent(yearId) }
}

class SuperadminCalendarServerRepository(private val api: SchoolApi) : SuperadminCalendarRepository {
    override suspend fun years() = api.schoolYears()
    override suspend fun createYear(label: String, startsOn: String, endsOn: String) = api.createYear(label, startsOn, endsOn)
    override suspend fun createTerm(yearId: String, name: String, position: Int, startsOn: String, endsOn: String) = api.createTerm(yearId, name, position, startsOn, endsOn)
    override suspend fun makeTermCurrent(termId: String) = api.makeTermCurrent(termId)
    override suspend fun makeYearCurrent(yearId: String) = api.makeYearCurrent(yearId)
}
