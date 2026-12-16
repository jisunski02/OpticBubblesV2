package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanSource
import dev.jaysonguillen.opticbubbles.network.ApiException
import dev.jaysonguillen.opticbubbles.network.SessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.io.encoding.Base64
import kotlin.time.Instant

@Serializable private data class UploadImages(val marked: String? = null, val name: String? = null)

@Serializable
private data class UploadBody(
    @SerialName("client_uuid") val clientUuid: String, @SerialName("key_id") val keyId: String, @SerialName("class_id") val classId: String,
    @SerialName("student_id") val studentId: String? = null, val answers: String, @SerialName("scan_no") val scanNo: Int? = null,
    @SerialName("scanned_at") val scannedAt: String, val platform: String, val images: UploadImages? = null,
    /** "camera" or "upload": how the sheet was taken. The server alone decides what an online assessment is. */
    val source: String = ScanSource.Camera.code,
)

@Serializable private data class AssignBody(@SerialName("student_id") val studentId: String)
@Serializable private data class UploadedScan(val id: String)

/** What one pass did. [stoppedEarly] is true when the connection or the sign-in gave out, so the rest is left for next time. */
data class UploadReport(val uploaded: Int, val named: Int, val refused: Int, val stoppedEarly: Boolean)

/**
 * Sends the scans waiting in the queue to the school's server: the answers it read and the marked sheet and name-line pictures. The server scores
 * the sheet itself from the answers and the key. A scan carries an id made on the device, so a retry after a dropped connection is stored once. A scan
 * named after it was sent is sent again only as "this one is Ana". A scan the server refuses for its own reasons (a key or class that is gone,
 * a wrong sheet) is marked with the reason and left alone until the teacher asks to try again; a lost connection or an ended sign-in stops the pass
 * and leaves everything queued.
 */
class ScanUploader(private val session: SessionManager, private val repository: Repository) {
    private val json = Json { encodeDefaults = true; explicitNulls = false }

    suspend fun run(): UploadReport {
        var uploaded = 0
        var named = 0
        var refused = 0
        for (pending in repository.pendingUploads()) {
            try {
                val serverId = pending.serverId
                if (serverId == null) {
                    val body = UploadBody(
                        pending.clientUuid, pending.keyRemoteId, pending.classRemoteId, pending.studentRemoteId, pending.answers, pending.scanNo,
                        Instant.fromEpochMilliseconds(pending.scannedAt).toString(), session.device.platform, pictures(pending.resultId),
                        if (pending.source == ScanSource.Upload) ScanSource.Upload.code else ScanSource.Camera.code,
                    )
                    val stored = session.post("/v1/scans", json.encodeToString(UploadBody.serializer(), body), UploadedScan.serializer())
                    repository.markUploaded(pending.resultId, stored.id, pending.studentRemoteId)
                    uploaded++
                } else if (pending.studentRemoteId != null) {
                    session.post("/v1/scans/$serverId/assign", json.encodeToString(AssignBody.serializer(), AssignBody(pending.studentRemoteId!!)), JsonElement.serializer())
                    repository.markAssigned(pending.resultId, pending.studentRemoteId!!)
                    named++
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ApiException) {
                if (!failure.refusesThisScanOnly()) return UploadReport(uploaded, named, refused, stoppedEarly = true)
                repository.markUploadFailed(pending.resultId, failure.message)
                refused++
            } catch (offline: Exception) {
                return UploadReport(uploaded, named, refused, stoppedEarly = true)
            }
        }
        return UploadReport(uploaded, named, refused, stoppedEarly = false)
    }

    private fun pictures(resultId: Long): UploadImages? {
        val marked = repository.resultImage(resultId)?.let { Base64.encode(it) }
        val name = repository.nameImage(resultId)?.let { Base64.encode(it) }
        return if (marked == null && name == null) null else UploadImages(marked, name)
    }

    /** A "no" about this sheet (it is wrong or its key or class is gone), as opposed to the sign-in, a limit or the server having trouble. */
    private fun ApiException.refusesThisScanOnly() = status in 400..499 && status != 401 && status != 408 && status != 429 && !isAccountProblem
}
