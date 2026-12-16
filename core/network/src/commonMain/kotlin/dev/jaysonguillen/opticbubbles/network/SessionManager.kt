package dev.jaysonguillen.opticbubbles.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/** Why nobody is signed in, when someone was. */
enum class SignedOutReason { Never, YouSignedOut, SessionEnded, AccountDisabled }

sealed interface SessionState {
    data class SignedOut(val reason: SignedOutReason = SignedOutReason.Never) : SessionState

    /** [offline] is true when the app opened without being able to reach the server and is going on what it remembers. */
    data class SignedIn(val account: Account, val serverUrl: String, val offline: Boolean = false) : SessionState
}

/**
 * Signing in and staying signed in. It holds the short-lived access token in memory only, keeps the long-lived refresh token in the
 * [SessionStore], and every request made through [get], [post], [put] and [delete] carries the access token and, if the server says it has
 * run out, refreshes it once and tries again. Several requests failing together refresh once between them.
 */
class SessionManager(
    engine: HttpClientEngine,
    private val store: SessionStore,
    val device: DeviceInfo,
) {
    private val http = HttpClient(engine) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 30_000
            socketTimeoutMillis = 30_000
        }
    }
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
    private val refreshLock = Mutex()

    private val mutableState = MutableStateFlow<SessionState>(SessionState.SignedOut())
    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    private val mutableRestored = MutableStateFlow(false)

    /** False until [restore] has finished looking for a saved sign-in, so the app doesn't flash the sign-in screen at someone who is already signed in. */
    val restored: StateFlow<Boolean> = mutableRestored.asStateFlow()

    private var accessToken: String? = null
    private var refreshToken: String? = null
    private var schoolSlug: String = ""

    // ---- Signing in and out ----------------------------------------------------------------------------------------

    /** Opens the app on what was remembered: signs in again with the stored refresh token, or goes on offline with what it remembers. */
    suspend fun restore() {
        try {
            val saved = store.load() ?: return mutableState.emit(SessionState.SignedOut())
            refreshToken = saved.refreshToken
            schoolSlug = saved.schoolSlug
            try {
                val reply = callRefresh(saved.serverUrl, saved.refreshToken)
                adopt(saved.serverUrl, saved.schoolSlug, reply)
            } catch (failure: NetworkException) {
                mutableState.emit(SessionState.SignedIn(saved.account, saved.serverUrl, offline = true))
            } catch (failure: ApiException) {
                endSession(if (failure.isAccountProblem) SignedOutReason.AccountDisabled else SignedOutReason.SessionEnded)
            }
        } finally {
            mutableRestored.value = true
        }
    }

    /** @throws ApiException when the school, email or password is refused (or the account is disabled or locked) @throws NetworkException when the server can't be reached */
    suspend fun signIn(serverUrl: String, school: String, email: String, password: String) {
        val base = normalise(serverUrl)
        val body = LoginBody(school.trim().lowercase(), email.trim(), password, DeviceBody(store.deviceId(), device.platform, device.label, device.appVersion))
        val response = send(HttpMethod.Post, base + "/v1/auth/login", json.encodeToString(LoginBody.serializer(), body), token = null)
        val reply = decode(TokenReply.serializer(), response)
        adopt(base, body.school, reply)
        mutableRestored.value = true
    }

    /**
     * Joins a school with the code that was emailed (nobody is signed in yet), setting the person's name and password. Afterwards they sign in as usual.
     * @throws ApiException when the code is wrong, used or expired @throws NetworkException when the server can't be reached
     */
    suspend fun acceptInvitation(serverUrl: String, code: String, name: String, password: String) {
        val base = normalise(serverUrl)
        send(HttpMethod.Post, base + "/v1/invitations/accept", json.encodeToString(AcceptBody.serializer(), AcceptBody(code.trim(), name.trim(), password)), token = null)
    }

    /** Signs out here whatever happens: the server is told if it can be reached, but being offline never keeps someone signed in. */
    suspend fun signOut() {
        val current = mutableState.value as? SessionState.SignedIn
        val token = accessToken
        if (current != null && token != null) {
            try {
                send(HttpMethod.Post, current.serverUrl + "/v1/auth/logout", null, token)
            } catch (ignored: Exception) {
                if (ignored is CancellationException) throw ignored
            }
        }
        endSession(SignedOutReason.YouSignedOut)
    }

    /**
     * Tells the server this app is going away (its window is closing, or it went to the background), so the person shows as offline at once instead of a
     * few minutes later. Best effort: it never throws, does nothing when nobody is signed in or there is no connection, and an app that is killed can't say
     * it (the server then notices after about three minutes). The next request the app makes puts the person back online.
     */
    suspend fun goAway() {
        if (mutableState.value !is SessionState.SignedIn) return
        try {
            authorized(HttpMethod.Post, "/v1/auth/away", "{}")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ignored: Exception) {
        }
    }

    /** Fetches who the server says this is, and what they may do, now. */
    suspend fun refreshAccount() {
        val current = signedIn()
        val reply = get("/v1/me", MeReply.serializer())
        val account = Account(reply.user, reply.school, reply.policy)
        store.load()?.let { store.save(it.copy(account = account)) }
        mutableState.emit(SessionState.SignedIn(account, current.serverUrl))
    }

    // ---- Requests for the rest of the app --------------------------------------------------------------------------

    suspend fun <T> get(path: String, serializer: KSerializer<T>): T = decode(serializer, authorized(HttpMethod.Get, path, null))

    /** The raw bytes of a signed-in GET, for pictures (the online assessment's question pictures), which are not JSON. */
    suspend fun getBytes(path: String): ByteArray = authorized(HttpMethod.Get, path, null).readRawBytes()

    suspend fun <T> post(path: String, body: String?, serializer: KSerializer<T>): T = decode(serializer, authorized(HttpMethod.Post, path, body))

    suspend fun <T> put(path: String, body: String?, serializer: KSerializer<T>): T = decode(serializer, authorized(HttpMethod.Put, path, body))

    suspend fun <T> patch(path: String, body: String?, serializer: KSerializer<T>): T = decode(serializer, authorized(HttpMethod.Patch, path, body))

    suspend fun delete(path: String) {
        authorized(HttpMethod.Delete, path, null)
    }

    suspend inline fun <reified T> get(path: String): T = get(path, serializer<T>())

    // ---- Internals -------------------------------------------------------------------------------------------------

    private fun signedIn(): SessionState.SignedIn =
        mutableState.value as? SessionState.SignedIn ?: throw ApiException(401, "unauthenticated", "Sign in first.")

    private suspend fun authorized(method: HttpMethod, path: String, body: String?): HttpResponse {
        val base = signedIn().serverUrl
        val used = accessToken ?: refreshNow(base, staleToken = null)
        return try {
            send(method, base + path, body, used)
        } catch (failure: ApiException) {
            if (failure.status != 401 || failure.isAccountProblem) throw failure
            // The access token ran out (or was ended): get a new one once and try again.
            send(method, base + path, body, refreshNow(base, staleToken = used))
        }
    }

    /** Gets a fresh access token. Callers that failed with the same old token share one refresh. */
    private suspend fun refreshNow(base: String, staleToken: String?): String = refreshLock.withLock {
        accessToken?.takeIf { it != staleToken }?.let { return it }
        val token = refreshToken ?: throw ApiException(401, "unauthenticated", "Sign in first.")
        try {
            val reply = callRefresh(base, token)
            adopt(base, schoolSlug, reply)
            reply.accessToken
        } catch (failure: ApiException) {
            endSession(if (failure.isAccountProblem) SignedOutReason.AccountDisabled else SignedOutReason.SessionEnded)
            throw failure
        }
    }

    private suspend fun callRefresh(base: String, token: String): TokenReply =
        decode(TokenReply.serializer(), send(HttpMethod.Post, base + "/v1/auth/refresh", json.encodeToString(RefreshBody.serializer(), RefreshBody(token)), token = null))

    private suspend fun adopt(base: String, school: String, reply: TokenReply) {
        accessToken = reply.accessToken
        refreshToken = reply.refreshToken
        schoolSlug = school
        val account = Account(reply.user, reply.school, reply.policy)
        store.save(StoredSession(base, school, reply.refreshToken, account))
        mutableState.emit(SessionState.SignedIn(account, base))
    }

    private suspend fun endSession(reason: SignedOutReason) {
        accessToken = null
        refreshToken = null
        store.clear()
        mutableState.emit(SessionState.SignedOut(reason))
    }

    /** Sends one request and turns anything but a success into an exception the screens can show. */
    private suspend fun send(method: HttpMethod, url: String, body: String?, token: String?): HttpResponse {
        val response = try {
            http.request {
                this.method = method
                url(url)
                token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            throw NetworkException(failure)
        }
        if (response.status.value in 200..299) {
            return response
        }
        throw errorOf(response)
    }

    private suspend fun errorOf(response: HttpResponse): ApiException {
        val text = runCatching { response.bodyAsText() }.getOrDefault("")
        val parsed = runCatching { json.decodeFromString(ErrorEnvelope.serializer(), text).error }.getOrNull()
        return if (parsed != null) {
            ApiException(response.status.value, parsed.code, parsed.message, parsed.requestId)
        } else {
            ApiException(response.status.value, "bad_response", "The server answered in a way the app doesn't understand (${response.status.value}).")
        }
    }

    private suspend fun <T> decode(serializer: KSerializer<T>, response: HttpResponse): T =
        try {
            json.decodeFromString(serializer, response.bodyAsText())
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            throw ApiException(response.status.value, "bad_response", "The server answered in a way the app doesn't understand.")
        }

    /** `http://host:port` with no trailing slash. A scheme is required: a typo should never quietly become plain http. */
    private fun normalise(address: String): String {
        val trimmed = address.trim().trimEnd('/')
        if (!(trimmed.startsWith("http://") || trimmed.startsWith("https://")) || trimmed.substringAfter("://").isBlank()) {
            throw InvalidServerAddress("Start the server address with http:// or https://, for example https://school.example.")
        }
        return trimmed
    }
}
