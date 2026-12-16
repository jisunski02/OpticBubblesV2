package dev.jaysonguillen.opticbubbles.ui

// The domain of the Release center: the rules around releasing results, the repository the screen's use cases need, and the use cases (one for each thing a person does).
// The models (ReleaseOverview, ReleaseExam, ReleaseResult ...) and the wording rules (warningText, confirmationLines, bulkBlockedReason ...) are in ReleaseApi.kt, which holds
// no Compose and no network call of its own beyond the SchoolApi extensions the data layer below uses.

/** Which of an exam's three page options a switch changes. */
enum class PageOption(val label: String) {
    MarkedSheet("Marked sheet"), ClassAverage("Class average"), PassingMark("Passing mark");

    /** Whether this option is on in [options]. */
    fun isOn(options: ExamOptions): Boolean = when (this) {
        MarkedSheet -> options.showMarkedSheet
        ClassAverage -> options.showClassAverage
        PassingMark -> options.showPassMark
    }

    /** The options after this one is flipped, the other two kept. */
    fun flipped(options: ExamOptions): ExamOptions = when (this) {
        MarkedSheet -> options.copy(showMarkedSheet = !options.showMarkedSheet)
        ClassAverage -> options.copy(showClassAverage = !options.showClassAverage)
        PassingMark -> options.copy(showPassMark = !options.showPassMark)
    }
}

/**
 * Release was asked for and the school held some of it back until the person confirms: what is waiting, and when it was meant to happen. [cannotConfirm] is the reason
 * when this person is not allowed to confirm over a warning (that is its own switch), so the dialog explains instead of offering a button that would be refused.
 */
data class HeldRelease(val items: List<ExamInClass>, val releaseAt: String?, val lines: List<String>, val cannotConfirm: String?)

/** What a result says is waiting to be confirmed, or null when nothing is. */
fun ReleaseResult.heldFor(releaseAt: String?): HeldRelease? =
    needConfirming.takeIf { it.isNotEmpty() }?.let { held ->
        HeldRelease(held.map { ExamInClass(it.key.id, it.schoolClass.id) }, releaseAt, confirmationLines(held), cannotConfirmReason())
    }

/** An exam (in a class) a dialog is about, with names to show. */
data class ExamPick(val items: List<ExamInClass>, val title: String)

/** What the data layer must give the use cases. */
interface FacultyReleaseRepository {
    suspend fun overview(): ReleaseOverview
    suspend fun release(items: List<ExamInClass>, releaseAt: String?, confirm: Boolean): ReleaseResult
    suspend fun withdraw(items: List<ExamInClass>, note: String?): ReleaseResult
    suspend fun history(item: ExamInClass): List<ReleaseEvent>
    /** Sets only [option] (to [value]); the school keeps the other two as they are. */
    suspend fun saveOption(keyId: String, classId: String, option: PageOption, value: Boolean): ExamOptions
}

class LoadReleaseOverview(private val repository: FacultyReleaseRepository) {
    suspend operator fun invoke(): SchoolOutcome<ReleaseOverview> = schoolOutcomeOf { repository.overview() }
}

/** Release now (no time) or at a time; a pair the school holds back comes back inside the result as needing confirmation, and is only released again with [confirm]. */
class ReleaseExams(private val repository: FacultyReleaseRepository) {
    suspend operator fun invoke(items: List<ExamInClass>, releaseAt: String? = null, confirm: Boolean = false): SchoolOutcome<ReleaseResult> =
        schoolOutcomeOf { repository.release(items, releaseAt, confirm) }
}

class WithdrawRelease(private val repository: FacultyReleaseRepository) {
    suspend operator fun invoke(items: List<ExamInClass>, note: String?): SchoolOutcome<ReleaseResult> = schoolOutcomeOf { repository.withdraw(items, note) }
}

class LoadReleaseHistory(private val repository: FacultyReleaseRepository) {
    suspend operator fun invoke(item: ExamInClass): SchoolOutcome<List<ReleaseEvent>> = schoolOutcomeOf { repository.history(item) }
}

/** Flips one of an exam's page options; only that one is sent, so the other two stay as the school has them. */
class ChooseExamOptions(private val repository: FacultyReleaseRepository) {
    suspend operator fun invoke(exam: ReleaseExam, classId: String, option: PageOption): SchoolOutcome<ExamOptions> = schoolOutcomeOf {
        repository.saveOption(exam.key.id, classId, option, !option.isOn(exam.options))
    }
}

/** The data layer: the school's server through [SchoolApi]. */
class FacultyReleaseServerRepository(private val api: SchoolApi) : FacultyReleaseRepository {
    override suspend fun overview(): ReleaseOverview = api.releaseOverview()
    override suspend fun release(items: List<ExamInClass>, releaseAt: String?, confirm: Boolean): ReleaseResult = api.releaseExams(items, releaseAt, confirm)
    override suspend fun withdraw(items: List<ExamInClass>, note: String?): ReleaseResult = api.withdrawExams(items, note)
    override suspend fun history(item: ExamInClass): List<ReleaseEvent> = api.releaseHistory(item.keyId, item.classId)
    override suspend fun saveOption(keyId: String, classId: String, option: PageOption, value: Boolean): ExamOptions = api.saveExamOptions(
        keyId, classId,
        showMarkedSheet = value.takeIf { option == PageOption.MarkedSheet },
        showClassAverage = value.takeIf { option == PageOption.ClassAverage },
        showPassMark = value.takeIf { option == PageOption.PassingMark },
    )
}
