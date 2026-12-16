package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64

// The questionnaire of one answer key, for an online assessment: for every item the question (text, and a picture if wanted) and the choices A, B, C...
// (as many as the key has), each with text and/or a picture. Multiple choice only. Kept on the school's server.

/** The largest picture the server takes (it refuses more, so the app says so before sending a big file over a slow connection). */
const val FACULTY_QUESTIONNAIRE_PICTURE_LIMIT_BYTES = 2 * 1024 * 1024

/** A picture a teacher picked from their device. */
class FacultyQuestionnairePicture(val fileName: String, val bytes: ByteArray)

/** Opens the device's file picker. Null when the person backed out. Each platform provides its own; where none is provided the Add picture buttons are not shown. */
fun interface FacultyQuestionnairePicturePicker {
    suspend fun pick(): FacultyQuestionnairePicture?
}

val LocalFacultyQuestionnairePicturePicker = staticCompositionLocalOf<FacultyQuestionnairePicturePicker?> { null }

/** Reads the bytes of a stored picture (`GET /v1/assessment-images/{id}`, which needs the bearer token). Null when it cannot be read. */
fun interface FacultyQuestionnairePictureFetcher {
    suspend fun fetch(imageId: String): ByteArray?
}

// ---- Models -------------------------------------------------------------------------------------------------------------

@Serializable data class FacultyQuestionnairePictureRef(val id: String, val alt: String = "")

@Serializable
data class FacultyQuestionnaireChoice(
    val position: Int,
    val body: String = "",
    val image: FacultyQuestionnairePictureRef? = null,
)

@Serializable
data class FacultyQuestionnaireItem(
    @SerialName("item_no") val itemNo: Int,
    val body: String = "",
    val image: FacultyQuestionnairePictureRef? = null,
    val choices: List<FacultyQuestionnaireChoice> = emptyList(),
)

@Serializable
data class FacultyQuestionnaireKey(val id: String = "", val name: String = "", val questions: Int = 0, val choices: Int = 0)

@Serializable
data class FacultyQuestionnaire(
    val key: FacultyQuestionnaireKey = FacultyQuestionnaireKey(),
    val items: List<FacultyQuestionnaireItem> = emptyList(),
    val complete: Boolean = false,
)

/** Where a picture belongs: to the question itself, or to one of its choices. */
sealed interface FacultyQuestionnaireTarget {
    data object Question : FacultyQuestionnaireTarget
    data class Choice(val position: Int) : FacultyQuestionnaireTarget
}

/** What the person types for one item. The pictures are not typed: they are sent as soon as they are picked, and the draft only remembers which ones are there. */
data class FacultyQuestionnaireDraft(
    val itemNo: Int,
    val body: String = "",
    val image: FacultyQuestionnairePictureRef? = null,
    val imageAlt: String = "",
    val choices: List<FacultyQuestionnaireDraftChoice> = emptyList(),
)

data class FacultyQuestionnaireDraftChoice(val position: Int, val body: String = "", val image: FacultyQuestionnairePictureRef? = null, val imageAlt: String = "")

/** What is sent to save the text of an item. */
data class FacultyQuestionnaireItemInput(val body: String, val imageAlt: String, val choices: List<FacultyQuestionnaireChoiceInput>)

data class FacultyQuestionnaireChoiceInput(val body: String, val imageAlt: String)

// ---- Rules --------------------------------------------------------------------------------------------------------------

/** "A" for the first choice, "B" for the second and so on. */
fun facultyQuestionnaireLetter(index: Int): String = ('A' + index).toString()

fun facultyQuestionnaireChoiceWritten(choice: FacultyQuestionnaireChoice): Boolean = choice.body.isNotBlank() || choice.image != null

/** An item is written when the question has text and every choice the key has carries text or a picture (the server asks the same before opening an assessment). */
fun facultyQuestionnaireItemWritten(item: FacultyQuestionnaireItem, choiceCount: Int): Boolean =
    item.body.isNotBlank() && (0 until choiceCount).all { index -> item.choices.getOrNull(index)?.let(::facultyQuestionnaireChoiceWritten) == true }

fun facultyQuestionnaireWrittenCount(questionnaire: FacultyQuestionnaire): Int =
    questionnaire.items.count { facultyQuestionnaireItemWritten(it, questionnaire.key.choices) }

/** Ready for an online assessment: every item of the key is written. */
fun facultyQuestionnaireReady(questionnaire: FacultyQuestionnaire): Boolean =
    questionnaire.key.questions > 0 && questionnaire.items.size >= questionnaire.key.questions && facultyQuestionnaireWrittenCount(questionnaire) >= questionnaire.key.questions

fun facultyQuestionnaireProgressLine(questionnaire: FacultyQuestionnaire): String =
    "${facultyQuestionnaireWrittenCount(questionnaire)} of ${questionnaire.key.questions} items written"

/** The draft to start editing an item from: what the server has, with one choice for every letter the key needs. */
fun facultyQuestionnaireDraftOf(item: FacultyQuestionnaireItem, choiceCount: Int): FacultyQuestionnaireDraft = FacultyQuestionnaireDraft(
    itemNo = item.itemNo, body = item.body, image = item.image, imageAlt = item.image?.alt.orEmpty(),
    choices = (0 until choiceCount).map { index ->
        val choice = item.choices.getOrNull(index) ?: FacultyQuestionnaireChoice(position = index + 1)
        FacultyQuestionnaireDraftChoice(choice.position, choice.body, choice.image, choice.image?.alt.orEmpty())
    },
)

/** The item as a blank item, for a number the server did not list. */
fun facultyQuestionnaireBlankItem(itemNo: Int, choiceCount: Int) = FacultyQuestionnaireItem(itemNo, choices = (0 until choiceCount).map { FacultyQuestionnaireChoice(it + 1) })

/** The first thing wrong with a draft, in words, or null when it can be saved. */
fun facultyQuestionnaireProblem(draft: FacultyQuestionnaireDraft): String? {
    if (draft.body.isBlank()) return "Write the question."
    draft.choices.forEachIndexed { index, choice ->
        if (choice.body.isBlank() && choice.image == null) return "Choice ${facultyQuestionnaireLetter(index)} needs text or a picture."
    }
    return null
}

/** True when the text of the draft differs from what the server has, so leaving the item would lose something. Pictures are saved at once and do not count. */
fun facultyQuestionnaireDraftChanged(draft: FacultyQuestionnaireDraft, item: FacultyQuestionnaireItem): Boolean {
    val saved = facultyQuestionnaireDraftOf(item, draft.choices.size)
    return draft.body != saved.body || (draft.image != null && draft.imageAlt != saved.imageAlt) ||
        draft.choices.zip(saved.choices).any { (typed, stored) -> typed.body != stored.body || (typed.image != null && typed.imageAlt != stored.imageAlt) }
}

fun facultyQuestionnaireInputOf(draft: FacultyQuestionnaireDraft): FacultyQuestionnaireItemInput? {
    if (facultyQuestionnaireProblem(draft) != null) return null
    return FacultyQuestionnaireItemInput(draft.body.trim(), draft.imageAlt.trim(), draft.choices.map { FacultyQuestionnaireChoiceInput(it.body.trim(), it.imageAlt.trim()) })
}

/** The line to show when a picture is too big (or empty), or null when it can be sent. */
fun facultyQuestionnairePictureProblem(sizeBytes: Int): String? = when {
    sizeBytes <= 0 -> "That picture is empty. Pick another one."
    sizeBytes > FACULTY_QUESTIONNAIRE_PICTURE_LIMIT_BYTES -> "That picture is ${facultyQuestionnaireMegabytes(sizeBytes)} MB. Pictures can be at most 2 MB: pick a smaller one."
    else -> null
}

private fun facultyQuestionnaireMegabytes(sizeBytes: Int): String {
    val tenths = (sizeBytes.toLong() * 10 + 1024 * 1024 - 1) / (1024 * 1024)
    return "${tenths / 10}.${tenths % 10}"
}

/** The picture as the base64 text the server takes. */
fun facultyQuestionnaireBase64(bytes: ByteArray): String = Base64.encode(bytes)

// ---- Use cases ----------------------------------------------------------------------------------------------------------

interface FacultyQuestionnaireRepository {
    suspend fun load(): FacultyQuestionnaire
    suspend fun saveItem(itemNo: Int, input: FacultyQuestionnaireItemInput)
    suspend fun putPicture(itemNo: Int, target: FacultyQuestionnaireTarget, bytes: ByteArray, alt: String)
    suspend fun removePicture(itemNo: Int, target: FacultyQuestionnaireTarget)
    /** The bytes of a stored picture, or null when they cannot be read. */
    suspend fun picture(imageId: String): ByteArray?
}

class FacultyQuestionnaireLoad(private val repository: FacultyQuestionnaireRepository) {
    suspend operator fun invoke(): SchoolOutcome<FacultyQuestionnaire> = schoolOutcomeOf { repository.load() }
}

/** Saves the text of an item. A draft with a problem is never sent. */
class FacultyQuestionnaireSaveItem(private val repository: FacultyQuestionnaireRepository) {
    suspend operator fun invoke(draft: FacultyQuestionnaireDraft): SchoolOutcome<Unit> {
        val input = facultyQuestionnaireInputOf(draft) ?: return SchoolOutcome.Failure(facultyQuestionnaireProblem(draft) ?: "Check the item.")
        return schoolOutcomeOf { repository.saveItem(draft.itemNo, input) }
    }
}

/** Sends a picked picture, unless it is over the size the server takes. */
class FacultyQuestionnaireAttachPicture(private val repository: FacultyQuestionnaireRepository) {
    suspend operator fun invoke(itemNo: Int, target: FacultyQuestionnaireTarget, picture: FacultyQuestionnairePicture, alt: String): SchoolOutcome<Unit> {
        facultyQuestionnairePictureProblem(picture.bytes.size)?.let { return SchoolOutcome.Failure(it) }
        return schoolOutcomeOf { repository.putPicture(itemNo, target, picture.bytes, alt.trim()) }
    }
}

class FacultyQuestionnaireRemovePicture(private val repository: FacultyQuestionnaireRepository) {
    suspend operator fun invoke(itemNo: Int, target: FacultyQuestionnaireTarget): SchoolOutcome<Unit> = schoolOutcomeOf { repository.removePicture(itemNo, target) }
}

class FacultyQuestionnaireFetchPicture(private val repository: FacultyQuestionnaireRepository) {
    suspend operator fun invoke(imageId: String): SchoolOutcome<ByteArray?> = schoolOutcomeOf { repository.picture(imageId) }
}

// ---- Data layer ---------------------------------------------------------------------------------------------------------

private fun facultyQuestionnaireItemBody(input: FacultyQuestionnaireItemInput): String = buildJsonObject {
    put("body", input.body)
    put("image_alt", input.imageAlt)
    put("choices", buildJsonArray {
        for (choice in input.choices) add(buildJsonObject { put("body", choice.body); put("image_alt", choice.imageAlt) })
    })
}.toString()

/** The school's server through [SchoolApi]. [fetcher] reads picture bytes (the session has no raw download of its own); without it the pictures just are not shown. */
class FacultyQuestionnaireServerRepository(
    private val api: SchoolApi,
    private val keyId: String,
    private val fetcher: FacultyQuestionnairePictureFetcher? = null,
) : FacultyQuestionnaireRepository {
    private fun itemPath(itemNo: Int) = "/v1/keys/$keyId/questionnaire/items/$itemNo"

    private fun picturePath(itemNo: Int, target: FacultyQuestionnaireTarget) = when (target) {
        FacultyQuestionnaireTarget.Question -> "${itemPath(itemNo)}/image"
        is FacultyQuestionnaireTarget.Choice -> "${itemPath(itemNo)}/choices/${target.position}/image"
    }

    override suspend fun load(): FacultyQuestionnaire = api.session.get("/v1/keys/$keyId/questionnaire", FacultyQuestionnaire.serializer())

    override suspend fun saveItem(itemNo: Int, input: FacultyQuestionnaireItemInput) {
        api.session.put(itemPath(itemNo), facultyQuestionnaireItemBody(input), JsonObject.serializer())
    }

    override suspend fun putPicture(itemNo: Int, target: FacultyQuestionnaireTarget, bytes: ByteArray, alt: String) {
        val body = buildJsonObject {
            put("image_base64", facultyQuestionnaireBase64(bytes))
            if (alt.isNotBlank()) put("alt", alt)
        }.toString()
        api.session.put(picturePath(itemNo, target), body, JsonObject.serializer())
    }

    override suspend fun removePicture(itemNo: Int, target: FacultyQuestionnaireTarget) = api.session.delete(picturePath(itemNo, target))

    override suspend fun picture(imageId: String): ByteArray? = fetcher?.fetch(imageId)
}
