package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Recheck requests: a student asks, from their page, for one released score to be looked at again; the teachers of the class answer. The server keeps the rules (the
// switch, the window, the limit) and the students' page; this is the domain of the teachers' queue and of the admin's two settings.

/** Runs a call and turns whatever goes wrong into the line to show, so a use case never throws for an expected outcome. */
internal suspend fun <Value> schoolOutcomeOf(call: suspend () -> Value): SchoolOutcome<Value> =
    try { SchoolOutcome.Success(call()) } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) { SchoolOutcome.Failure(schoolProblem(failure)) }

enum class RecheckStatus(val code: String, val label: String) { Open("open", "Waiting"), Resolved("resolved", "Answered"), Declined("declined", "Declined") }

/** What a teacher can say to a request. A decline and "the score did not change" must carry a note the student will read. */
enum class RecheckAnswer(val label: String) {
    ScoreChanged("The score changed"), NoChange("The score stays"), Decline("Decline");

    val needsNote: Boolean get() = this != ScoreChanged
}

@Serializable data class RecheckStudent(val name: String, @SerialName("student_no") val studentNo: String? = null)

/** One item the student disputes: what the scanner read, what the key accepts, and whether they already agree. */
@Serializable data class DisputedItem(val item: Int, val read: String = "", val key: String = "", val matches: Boolean = false)

@Serializable
data class RecheckItem(
    val id: String, val status: String = "open", val outcome: String? = null, val reason: String = "", val student: RecheckStudent, val exam: String = "",
    @SerialName("class") val schoolClass: SubjectRef, val subject: String = "", @SerialName("scan_id") val scanId: String = "", val score: Int = 0, val total: Int = 0,
    val corrected: Boolean = false, @SerialName("asked_at") val askedAt: String = "", @SerialName("decided_by") val decidedBy: String? = null,
    @SerialName("decided_at") val decidedAt: String? = null, @SerialName("decision_note") val decisionNote: String? = null,
    /** The items the student named, and how many answer letters the exam has (A..). */
    val items: List<DisputedItem> = emptyList(), val choices: Int = 4,
) {
    /** The letters a fix can be: A up to the exam's last choice. */
    val letters: List<String> get() = (0 until choices.coerceIn(2, 5)).map { ('A' + it).toString() }

    val recheckStatus: RecheckStatus get() = RecheckStatus.entries.firstOrNull { it.code == status } ?: RecheckStatus.Open

    /** "The score changed", "The score stays" or "Declined": what became of an answered request. */
    val answerLine: String? get() = when {
        recheckStatus == RecheckStatus.Declined -> "Declined"
        recheckStatus == RecheckStatus.Resolved && outcome == "score_changed" -> "The score changed"
        recheckStatus == RecheckStatus.Resolved -> "The score stays"
        else -> null
    }
}

/** How long after a release a student may ask, and how many requests one student may have waiting. */
@Serializable data class RecheckRules(@SerialName("window_days") val windowDays: Int = 7, @SerialName("max_open") val maxOpen: Int = 3)

@Serializable data class RecheckCounts(val open: Int = 0, val resolved: Int = 0, val declined: Int = 0)

@Serializable data class RecheckQueue(val counts: RecheckCounts = RecheckCounts(), val settings: RecheckRules = RecheckRules(), val requests: List<RecheckItem> = emptyList())

interface RecheckRepository {
    suspend fun queue(status: RecheckStatus?): RecheckQueue
    /** @param fixes item number to the letter it should be: the sheet is corrected first, at once. */
    suspend fun answer(requestId: String, answer: RecheckAnswer, note: String?, fixes: Map<Int, String>)
    suspend fun saveRules(rules: RecheckRules): RecheckRules
}

class LoadRechecks(private val repository: RecheckRepository) {
    suspend operator fun invoke(status: RecheckStatus? = null): SchoolOutcome<RecheckQueue> = schoolOutcomeOf { repository.queue(status) }
}

class AnswerRecheck(private val repository: RecheckRepository) {
    suspend operator fun invoke(requestId: String, answer: RecheckAnswer, note: String?, fixes: Map<Int, String> = emptyMap()): SchoolOutcome<Unit> =
        schoolOutcomeOf { repository.answer(requestId, answer, note, fixes) }
}

class ChangeRecheckRules(private val repository: RecheckRepository) {
    suspend operator fun invoke(rules: RecheckRules): SchoolOutcome<RecheckRules> = schoolOutcomeOf { repository.saveRules(rules) }
}

class SchoolRecheckRepository(private val api: SchoolApi) : RecheckRepository {
    override suspend fun queue(status: RecheckStatus?): RecheckQueue =
        api.session.get("/v1/rechecks" + (status?.let { "?status=${it.code}" } ?: ""), RecheckQueue.serializer())

    override suspend fun answer(requestId: String, answer: RecheckAnswer, note: String?, fixes: Map<Int, String>) {
        val body = buildJsonObject {
            if (answer == RecheckAnswer.ScoreChanged || answer == RecheckAnswer.NoChange) put("outcome", if (answer == RecheckAnswer.ScoreChanged) "score_changed" else "no_change")
            if (!note.isNullOrBlank()) put("note", note.trim())
            if (answer == RecheckAnswer.ScoreChanged && fixes.isNotEmpty()) put("fixes", buildJsonObject { for ((item, letter) in fixes) put(item.toString(), letter) })
        }.toString()
        val path = if (answer == RecheckAnswer.Decline) "decline" else "resolve"
        api.session.post("/v1/rechecks/$requestId/$path", body, AnsweredReply.serializer())
    }

    override suspend fun saveRules(rules: RecheckRules): RecheckRules {
        val body = buildJsonObject { put("window_days", rules.windowDays); put("max_open", rules.maxOpen) }.toString()
        return api.session.put("/v1/rechecks/settings", body, RecheckRules.serializer())
    }
}

/** What the server says when it answers a request; only that it did. */
@Serializable private data class AnsweredReply(val status: String = "")
