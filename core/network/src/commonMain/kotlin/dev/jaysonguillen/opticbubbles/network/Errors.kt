package dev.jaysonguillen.opticbubbles.network

/** The server answered, and said no (or something went wrong on its side). [code] is the server's short machine code, such as `invalid_credentials`. */
class ApiException(val status: Int, val code: String, override val message: String, val requestId: String? = null) : Exception(message) {
    val isAccountProblem: Boolean get() = code.startsWith("account_")
    val isTooManyAttempts: Boolean get() = status == 429
}

/** There was no answer: no connection, the server is down, or it took too long. Nothing was changed on the server. */
class NetworkException(override val cause: Throwable? = null) : Exception("Couldn't reach the server. Check the connection and the server address.")

/** The server address wasn't something a request can be made to. */
class InvalidServerAddress(override val message: String) : Exception(message)

/** What to tell the person when signing in fails. Never says which of school, email or password was wrong. */
fun signInProblem(failure: Throwable): String = when (failure) {
    is InvalidServerAddress -> failure.message ?: "That server address doesn't look right."
    is NetworkException -> failure.message ?: "Couldn't reach the server."
    is ApiException -> when {
        failure.code == "invalid_credentials" -> "That school, email or password isn't right."
        failure.isTooManyAttempts -> "Too many tries. Wait a few minutes and try again."
        failure.isAccountProblem -> "This account can't be used right now. Contact your school administrator."
        failure.status >= 500 -> "The server had a problem. Try again in a moment."
        else -> failure.message
    }
    else -> "Something went wrong. Try again."
}
