package dev.jaysonguillen.opticbubbles.ui

// The domain of the teacher's questionnaire library: one entry per answer key, grouped by subject. The rules (status filter, search, grouping, counters, wording) are pure;
// the data layer reuses the calls the online assessments already make (subjects, a subject's ready keys, a key's questionnaire progress).

// ---- Models ----------------------------------------------------------------------------------------------------------------

/**
 * One answer key in the library. [progress] is null until the key's questionnaire has been read; [unreadable] is true when reading it failed
 * (the card then offers a retry, and the other keys are not affected).
 */
data class FacultyQuestionnairesKey(
    val id: String, val name: String, val subject: SubjectRef, val questions: Int, val choices: Int,
    val progress: FacultyAssessmentsProgress? = null, val unreadable: Boolean = false,
) {
    /** Ready means the school calls the questionnaire complete. */
    val ready: Boolean get() = progress?.complete == true

    /** Read, and not yet complete. */
    val toFinish: Boolean get() = progress != null && !progress.complete
}

/** The subjects the teacher has and the usable answer keys of each. */
data class FacultyQuestionnairesLibrary(val subjects: List<SubjectRef>, val keys: List<FacultyQuestionnairesKey>)

/** One subject heading with the keys that are shown under it. */
data class FacultyQuestionnairesGroup(val subject: SubjectRef, val keys: List<FacultyQuestionnairesKey>)

data class FacultyQuestionnairesCounts(val keys: Int = 0, val ready: Int = 0, val toFinish: Int = 0)

// ---- Rules -----------------------------------------------------------------------------------------------------------------

enum class FacultyQuestionnairesFilter(val label: String) {
    All("All"), Ready("Ready"), ToFinish("To finish");

    /** A key whose questionnaire is still being read, or could not be read, is only under All: it is neither ready nor known to be unfinished. */
    fun matches(key: FacultyQuestionnairesKey): Boolean = when (this) {
        All -> true
        Ready -> key.ready
        ToFinish -> key.toFinish
    }
}

private fun String.forSearch(): String = lowercase().filterNot { it.isWhitespace() }

/** True when the search text (ignoring case and spaces) is part of the subject's name or the key's name. A blank search matches everything. */
fun facultyQuestionnairesMatchesSearch(key: FacultyQuestionnairesKey, search: String): Boolean {
    val wanted = search.forSearch()
    return wanted.isEmpty() || key.name.forSearch().contains(wanted) || key.subject.name.forSearch().contains(wanted)
}

/** The keys under a filter and a search, grouped by subject in the order the subjects came; a subject with nothing to show is left out, and each subject keeps its keys' order. */
fun facultyQuestionnairesGroups(
    subjects: List<SubjectRef>, keys: List<FacultyQuestionnairesKey>, filter: FacultyQuestionnairesFilter, search: String,
): List<FacultyQuestionnairesGroup> {
    val shown = keys.filter { filter.matches(it) && facultyQuestionnairesMatchesSearch(it, search) }
    return subjects.mapNotNull { subject ->
        val ofSubject = shown.filter { it.subject.id == subject.id }
        if (ofSubject.isEmpty()) null else FacultyQuestionnairesGroup(subject, ofSubject)
    }
}

fun facultyQuestionnairesCounts(keys: List<FacultyQuestionnairesKey>): FacultyQuestionnairesCounts =
    FacultyQuestionnairesCounts(keys.size, keys.count { it.ready }, keys.count { it.toFinish })

/** "20 items · 4 choices". */
fun facultyQuestionnairesSizeLine(key: FacultyQuestionnairesKey): String = "${key.questions} items · ${key.choices} choices"

/** "x of N written", or why there is no count yet. */
fun facultyQuestionnairesProgressLine(key: FacultyQuestionnairesKey): String = when {
    key.progress != null -> facultyAssessmentsProgressLine(key.progress)
    key.unreadable -> "Could not read"
    else -> "Reading…"
}

/** How much of the questionnaire is written, from 0 to 1 (0 while unknown). */
fun facultyQuestionnairesFraction(key: FacultyQuestionnairesKey): Float {
    val progress = key.progress ?: return 0f
    return if (progress.total <= 0) 0f else (progress.written.toFloat() / progress.total).coerceIn(0f, 1f)
}

/** Write when nothing is written yet (or it is not known), Edit once something is. */
fun facultyQuestionnairesActionLabel(key: FacultyQuestionnairesKey): String =
    if ((key.progress?.written ?: 0) > 0) "Edit questions" else "Write questions"

fun facultyQuestionnairesCountsLine(counts: FacultyQuestionnairesCounts): String = "${counts.keys} keys · ${counts.ready} ready · ${counts.toFinish} to finish"

const val FACULTY_QUESTIONNAIRES_INTRO = "Write the questions of an answer key once. Use them in an online assessment for any class."
const val FACULTY_QUESTIONNAIRES_EMPTY = "No answer keys yet. Make an answer key in a subject first."

// ---- Repository, use cases, data ---------------------------------------------------------------------------------------------

interface FacultyQuestionnairesRepository {
    suspend fun subjects(): List<SubjectRef>
    suspend fun keysOf(subjectId: String): List<ReadyKey>
    suspend fun progress(keyId: String): FacultyAssessmentsProgress
}

/** Reads the teacher's subjects and each one's usable keys (no questionnaire is opened yet, so the list can be shown at once). */
class LoadFacultyQuestionnairesLibrary(private val repository: FacultyQuestionnairesRepository) {
    suspend operator fun invoke(): SchoolOutcome<FacultyQuestionnairesLibrary> = schoolOutcomeOf {
        val subjects = repository.subjects()
        val keys = subjects.flatMap { subject ->
            repository.keysOf(subject.id).map { key ->
                FacultyQuestionnairesKey(key.id, key.name, subject, key.questions, key.choices)
            }
        }
        FacultyQuestionnairesLibrary(subjects, keys)
    }
}

class ReadFacultyQuestionnairesProgress(private val repository: FacultyQuestionnairesRepository) {
    suspend operator fun invoke(keyId: String): SchoolOutcome<FacultyAssessmentsProgress> = schoolOutcomeOf { repository.progress(keyId) }
}

/** The data layer: the same calls the online assessments make, through [SchoolApi]. */
class FacultyQuestionnairesServerRepository(private val api: SchoolApi) : FacultyQuestionnairesRepository {
    private val assessments = FacultyAssessmentsServerRepository(api)

    override suspend fun subjects(): List<SubjectRef> = api.subjectList()
    override suspend fun keysOf(subjectId: String): List<ReadyKey> = api.readyKeys(subjectId)
    override suspend fun progress(keyId: String): FacultyAssessmentsProgress = assessments.progress(keyId)
}
