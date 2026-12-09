package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.network.signInProblem
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class PublishKeyBody(
    val name: String, val questions: Int, val choices: Int, val answers: String, @SerialName("max_correct") val maxCorrect: Int,
    @SerialName("passing_mark") val passingMark: Int? = null, @SerialName("also_accept") val alsoAccept: List<String>? = null,
)

@Serializable private data class PublishedKeyReply(val id: String, val status: String = "")

/**
 * Sends an answer key made on this device to the school's server, so it belongs to the school (its approval, its locking and the scans made with it
 * all happen there). Only a complete key is sent; once sent it is the school's and is no longer edited here. A key with a failure stays on this device,
 * and saving it again tries again.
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
            val submitted = session.post("/v1/keys/${created.id}/submit", "{}", PublishedKeyReply.serializer())
            when (submitted.status) {
                "pending" -> "Sent to your school. It can be used for scanning once an admin approves it."
                "approved" -> "Sent to your school and approved."
                else -> "Sent to your school."
            }
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (failure: Exception) {
            "Saved on this device, but your school didn't get it: ${signInProblem(failure)} Save it again to retry."
        }
    }
}
