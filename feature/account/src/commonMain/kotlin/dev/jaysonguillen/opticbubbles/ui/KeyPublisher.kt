package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.network.signInProblem
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class PublishKeyBody(
    val name: String, val questions: Int, val choices: Int, val answers: String, @SerialName("max_correct") val maxCorrect: Int,
    @SerialName("passing_mark") val passingMark: Int? = null, @SerialName("also_accept") val alsoAccept: List<String>? = null,
)

@Serializable private data class PublishedKeyReply(val id: String, val status: String = "", @SerialName("can_edit") val canEdit: Boolean = false)

@Serializable
private data class EditHistoryReply(val edits: List<EditHistoryLine> = emptyList())

@Serializable
private data class EditHistoryLine(
    val at: String, val by: String, val items: List<EditedItem> = emptyList(),
    @SerialName("sheets_recalculated") val sheetsRecalculated: Int = 0,
)

@Serializable private data class EditedItem(val item: Int, val from: String, val to: String)

@Serializable private data class KeyFacultyReply(val owner: String? = null, val named: List<KeyFacultyPerson> = emptyList(), val available: List<KeyFacultyPerson> = emptyList())
@Serializable private data class KeyFacultyPerson(val id: String, val name: String)

/**
 * Sends an answer key made on this device to the school's server, so it belongs to the school (its locking and the scans made with it all happen there).
 * Nobody approves a key: it is ready the moment it is complete. Only a complete key is sent; once sent it is the school's and is changed through the school
 * (by the faculty who own it). A key with a failure stays on this device, and saving it again tries again.
 */
class KeyPublisher(private val session: SessionManager, private val repository: Repository) {
    private val json = Json { encodeDefaults = true; explicitNulls = false }

    /** @return one plain sentence saying what happened, for the screen. */
    suspend fun publish(localKeyId: Long): String {
        val key = repository.key(localKeyId).first() ?: return "The key couldn't be found."
        if (repository.isSchoolKey(localKeyId)) return "This key already belongs to your school."
        val remoteSubject = repository.remoteIdOfSubject(key.subjectId) ?: return "This subject isn't your school's, so the key stays on this device."
        if (!key.isComplete) return "Saved. Set every answer, then save again to send it to your school."
        return try {
            val body = PublishKeyBody(
                key.name, key.spec.questions, key.spec.choices, key.answers, key.maxCorrect, key.passingMark,
                key.alsoAccept.takeIf { it.isNotEmpty() }?.split(","),
            )
            val created = session.post("/v1/subjects/$remoteSubject/keys", json.encodeToString(PublishKeyBody.serializer(), body), PublishedKeyReply.serializer())
            repository.linkPublishedKey(localKeyId, created.id)
            "Sent to your school. It is ready to scan with."
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (failure: Exception) {
            "Saved on this device, but your school didn't get it: ${signInProblem(failure)} Save it again to retry."
        }
    }

    /**
     * Sends a change to a key that is the school's: its name, answers, extra accepted letters, how many answers an item may have and its passing mark.
     * The school records it (who, when, which items changed) and works out again the score of every sheet already scored with the key.
     *
     * @return null when the change was made, otherwise one plain sentence saying why the school refused it
     */
    suspend fun edit(localKeyId: Long, name: String, answers: String, alsoAccept: String, maxCorrect: Int, passingMark: Int?): String? {
        val remote = repository.remoteIdOfKey(localKeyId) ?: return "This key isn't on your school's server."
        return try {
            // Everything is sent every time, including "no extra letters" and "no passing mark of its own", which are empty values and not left out.
            val body = buildJsonObject {
                put("name", name)
                put("answers", answers)
                put("max_correct", maxCorrect)
                put("passing_mark", passingMark?.let { JsonPrimitive(it) } ?: JsonNull)
                put("also_accept", if (alsoAccept.isEmpty()) JsonArray(emptyList()) else JsonArray(alsoAccept.split(",").map { JsonPrimitive(it) }))
            }
            session.patch("/v1/keys/$remote", body.toString(), PublishedKeyReply.serializer())
            null
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (failure: Exception) {
            signInProblem(failure)
        }
    }

    /** Whether this person may change the school key: only the faculty who made it and those an admin named. Null when the school can't be asked (what is known stands). */
    suspend fun canChange(localKeyId: Long): Boolean? {
        val remote = repository.remoteIdOfKey(localKeyId) ?: return null
        return try {
            session.get("/v1/keys/$remote", PublishedKeyReply.serializer()).canEdit
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (failure: Exception) {
            null
        }
    }

    /** Who may change this key and who could be added (admins and the superadmin ask), or null if the school can't be asked. */
    suspend fun faculty(localKeyId: Long): KeyFacultyChoices? {
        val remote = repository.remoteIdOfKey(localKeyId) ?: return null
        return try { session.get("/v1/keys/$remote/faculty", KeyFacultyReply.serializer()).choices() } catch (failure: kotlinx.coroutines.CancellationException) { throw failure } catch (failure: Exception) { null }
    }

    /** Names a faculty member who may change this key too, or takes them off it again. @return the people now, or null if the school refused or can't be reached */
    suspend fun setFaculty(localKeyId: Long, personId: String, named: Boolean): KeyFacultyChoices? {
        val remote = repository.remoteIdOfKey(localKeyId) ?: return null
        return try {
            val path = "/v1/keys/$remote/faculty/$personId"
            val reply = if (named) session.put(path, "{}", KeyFacultyReply.serializer()) else { session.delete(path); session.get("/v1/keys/$remote/faculty", KeyFacultyReply.serializer()) }
            reply.choices()
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (failure: Exception) {
            null
        }
    }

    private fun KeyFacultyReply.choices() = KeyFacultyChoices(owner, named.map { KeyFacultyMember(it.id, it.name) }, available.map { KeyFacultyMember(it.id, it.name) })

    /** The edits made to a school key, newest first, as lines to read ("Dec 9, 2026 5:23 PM · teacher@x.test · item 1 A to B"), or null if they can't be loaded. */
    suspend fun history(localKeyId: Long): List<String>? {
        val remote = repository.remoteIdOfKey(localKeyId) ?: return null
        return try {
            session.get("/v1/keys/$remote/history", EditHistoryReply.serializer()).edits.map { edit ->
                val items = edit.items.joinToString(", ") { "item ${it.item} ${it.from} to ${it.to}" }
                "${signedTime(edit.at)} · ${edit.by} · " + items.ifEmpty { "details changed" } +
                    if (edit.sheetsRecalculated > 0) " · ${edit.sheetsRecalculated} sheet score(s) recalculated" else ""
            }
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (failure: Exception) {
            null
        }
    }

    private fun signedTime(serverTime: String): String {
        val moment = runCatching { kotlin.time.Instant.parse(serverTime).toEpochMilliseconds() }.getOrNull() ?: return serverTime
        return dev.jaysonguillen.opticbubbles.data.Dates.shortWithTime(moment)
    }
}
