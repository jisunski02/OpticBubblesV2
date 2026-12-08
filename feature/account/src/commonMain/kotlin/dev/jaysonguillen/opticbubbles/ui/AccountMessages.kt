package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.ApiException
import dev.jaysonguillen.opticbubbles.network.InvalidServerAddress
import dev.jaysonguillen.opticbubbles.network.NetworkException
import dev.jaysonguillen.opticbubbles.network.SignedOutReason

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

/** A line to show on the sign-in form when the person was signed out without asking to be. */
fun signedOutNotice(reason: SignedOutReason): String? = when (reason) {
    SignedOutReason.SessionEnded -> "Your session ended. Sign in again."
    SignedOutReason.AccountDisabled -> "This account has been disabled. Contact your school administrator."
    SignedOutReason.Never, SignedOutReason.YouSignedOut -> null
}

/** Capability ids as people read them. Unknown ones are made readable from their id. */
fun capabilityLabel(id: String): String = when (id) {
    Capabilities.SET_PASSING_MARKS -> "Change passing marks"
    Capabilities.MANAGE_KEYS -> "Make answer keys"
    Capabilities.MANAGE_STUDENTS -> "Add and edit students"
    Capabilities.CORRECT_SCORES -> "Correct scanned scores"
    Capabilities.RELEASE_RESULTS -> "Release results to students"
    Capabilities.SHOW_MARKED_SHEETS -> "Students see their marked sheet"
    else -> id.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

fun roleLabel(role: String): String = role.replaceFirstChar { it.uppercase() }
