package dev.jaysonguillen.opticbubbles.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What survives closing the app: where the server is, who signed in, and the long-lived token that lets the app sign in again by itself. */
@Serializable
data class StoredSession(val serverUrl: String, val schoolSlug: String, val refreshToken: String, val account: Account)

/** Keeps the session between runs. The refresh token in it is a secret, so real implementations keep it somewhere the platform protects. */
interface SessionStore {
    suspend fun load(): StoredSession?
    suspend fun save(session: StoredSession)
    suspend fun clear()

    /** An id for this installation, made once and kept even after signing out. */
    suspend fun deviceId(): String
}

/** A small place to keep a few secret strings, which each platform implements with what it has (Keystore, Keychain, a private file). */
interface SecretStorage {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
}

/** The session store used everywhere, on top of whichever [SecretStorage] the platform provides. */
class SecureSessionStore(private val secrets: SecretStorage, private val newId: () -> String = ::randomUuid) : SessionStore {
    override suspend fun load(): StoredSession? =
        secrets.get(SESSION)?.let { runCatching { json.decodeFromString<StoredSession>(it) }.getOrNull() }

    override suspend fun save(session: StoredSession) = secrets.put(SESSION, json.encodeToString(StoredSession.serializer(), session))

    override suspend fun clear() = secrets.remove(SESSION)

    override suspend fun deviceId(): String = secrets.get(DEVICE) ?: newId().also { secrets.put(DEVICE, it) }

    private companion object {
        const val SESSION = "session"
        const val DEVICE = "device_id"
        val json = Json { ignoreUnknownKeys = true }
    }
}

/** Keeps everything in memory only. For tests, and for places that have no secure storage yet. */
class InMemorySessionStore(private var stored: StoredSession? = null, private val id: String = "00000000-0000-4000-8000-000000000000") : SessionStore {
    override suspend fun load(): StoredSession? = stored
    override suspend fun save(session: StoredSession) { stored = session }
    override suspend fun clear() { stored = null }
    override suspend fun deviceId(): String = id
}

/** A random version 4 UUID, as the server expects for a device. */
internal fun randomUuid(): String {
    val bytes = kotlin.random.Random.nextBytes(16)
    bytes[6] = ((bytes[6].toInt() and 0x0f) or 0x40).toByte()
    bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
    val hex = bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
}
