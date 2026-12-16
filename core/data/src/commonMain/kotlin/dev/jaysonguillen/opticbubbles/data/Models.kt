package dev.jaysonguillen.opticbubbles.data

import dev.jaysonguillen.opticbubbles.sheet.SheetSpec

/** Where a passing mark was set: on the answer key itself, as the subject's default, or app-wide. */
enum class MarkSource {
    KEY, SUBJECT, APP;

    /** For a short note next to a mark, e.g. "60% · set on this answer key". */
    val note: String get() = when (this) {
        KEY -> "set on this answer key"
        SUBJECT -> "the subject's default"
        APP -> "the app default"
    }
}

/** [section] is an optional label like "7-A". */
/** [kind] is [KIND_CLASS] for a teacher's subject, or [KIND_BOARD] for a board or aptitude exam. */
data class Subject(val id: Long, val name: String, val section: String = "", val kind: String = KIND_CLASS)

const val KIND_CLASS = "class"
const val KIND_BOARD = "board"

data class SubjectSummary(val id: Long, val name: String, val section: String, val students: Int, val keys: Int, val scans: Int, val classes: Int = 0, val kind: String = KIND_CLASS)

/** A group of students taking a [Subject], e.g. "7-A". Students and scores belong to a class; answer keys belong to the subject. */
data class ClassGroup(val id: Long, val subjectId: Long, val name: String)

/** A class offered as the source of a copied class list: [label] is "Math · 7-A". */
data class ClassOption(val id: Long, val label: String, val students: Int)

data class ClassSummary(val id: Long, val subjectId: Long, val name: String, val students: Int, val scans: Int)

/** [examineeNo] is the seat or ID number of a board examinee; empty in an ordinary class. */
data class Student(val id: Long, val subjectId: Long, val name: String, val classId: Long = 0, val examineeNo: String = "")

/**
 * [answers] holds one char per item: the correct choice letter, or [UNSET] until the teacher picks one.
 * An item may take more than one correct letter, up to [maxCorrect]: the extra ones are in [alsoAccept], one entry per item
 * joined by commas, so item 3 taking A or C with item 4 taking only B is "answers = ??A?... , alsoAccept = ,,C,,...".
 */
data class AnswerKey(
    val id: Long,
    val subjectId: Long,
    val name: String,
    val spec: SheetSpec,
    val answers: String,
    val alsoAccept: String = "",
    val maxCorrect: Int = 1,
    /** This key's own passing mark in percent, or null to use the subject's, then the app-wide one. */
    val passingMark: Int? = null,
    /** The passing mark that actually applies to this key, and where it comes from. */
    val effectivePassingMark: Int = DEFAULT_PASSING_MARK,
    val passingMarkSource: MarkSource = MarkSource.APP,
    /** Board exams: this part's weight in the general average, relative to the other parts. */
    val weight: Int = 1,
) {
    init {
        require(answers.length == spec.questions) { "answers length must equal questions" }
        require(maxCorrect in 1..MAX_CORRECT) { "maxCorrect must be 1..$MAX_CORRECT" }
    }

    val isComplete: Boolean get() = UNSET !in answers

    private val extras: List<String> by lazy { parseExtras(alsoAccept, spec.questions) }

    /** Every letter that scores on item [i] (0-based), the main one first; empty while the item is unset. */
    fun accepted(i: Int): String = if (answers[i] == UNSET) "" else answers[i] + extras[i]

    fun accepts(i: Int, letter: Char): Boolean = letter != UNSET && letter in accepted(i)

    companion object {
        const val UNSET = '_'
        const val MAX_CORRECT = 3

        fun emptyAnswers(questions: Int) = UNSET.toString().repeat(questions)

        /** The distinct letters of [s], in alphabetical order. */
        fun letters(s: String): String = s.toSet().sorted().joinToString("")

        /** The extras of each of [questions] items; a missing or short [encoded] means none. */
        fun parseExtras(encoded: String, questions: Int): List<String> {
            val parts = if (encoded.isEmpty()) emptyList() else encoded.split(',')
            return List(questions) { parts.getOrElse(it) { "" } }
        }

        /** Splits what the teacher picked (a set of letters per item, "" = unset) into the stored [answers] and [alsoAccept]. */
        fun encode(accepted: List<String>): Pair<String, String> {
            val letters = accepted.map { letters(it) }
            val answers = letters.map { it.firstOrNull() ?: UNSET }.joinToString("")
            val extras = letters.map { it.drop(1) }
            return answers to (if (extras.all { it.isEmpty() }) "" else extras.joinToString(","))
        }

        /** The other way round: a set of letters per item, "" where nothing is picked. */
        fun decode(answers: String, alsoAccept: String): List<String> {
            val extras = parseExtras(alsoAccept, answers.length)
            return answers.indices.map { if (answers[it] == UNSET) "" else answers[it] + extras[it] }
        }

        /** Fits a stored key to [spec] and [maxCorrect]: letters the sheet doesn't have are dropped, each item keeps at most [maxCorrect]. */
        fun clean(spec: SheetSpec, answers: String, alsoAccept: String, maxCorrect: Int): Pair<String, String> {
            val allowed = spec.choiceLetters
            val picked = decode(answers.take(spec.questions).padEnd(spec.questions, UNSET), alsoAccept)
                .map { picked -> letters(picked.filter { it in allowed }).take(maxCorrect) }
            return encode(picked)
        }
    }
}

/** [answers] is what was read from the sheet: a letter, [BLANK], [MULTIPLE] or [PARTIAL]. */
data class ScanResult(
    val id: Long,
    /** Null while the sheet is unassigned: scanned, but not yet given to a student. */
    val studentId: Long?,
    val studentName: String?,
    val keyId: Long,
    val keyName: String,
    val score: Int,
    val total: Int,
    val answers: String,
    val scannedAt: Long,
    val hasImage: Boolean = false,
    val hasNameImage: Boolean = false,
    /** 1, 2, 3... in the order sheets were scanned in one batch. */
    val scanNo: Int? = null,
    /** The passing mark in percent that applies to this score's exam. */
    val passingMark: Int = DEFAULT_PASSING_MARK,
    /** How this score was checked. */
    val source: ScanSource = ScanSource.Camera,
) {
    val passed: Boolean get() = Grading.passed(score, total, passingMark)

    val isAssigned: Boolean get() = studentId != null

    companion object {
        const val BLANK = '_'
        const val MULTIPLE = '*'

        /** Something was shaded but not enough to count: a half-filled bubble, a tick, a cross. Never scores as correct. */
        const val PARTIAL = '~'
    }
}
