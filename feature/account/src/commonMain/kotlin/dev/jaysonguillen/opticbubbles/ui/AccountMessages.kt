package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.SignedOutReason

/** A line to show on the sign-in form when the person was signed out without asking to be. */
fun signedOutNotice(reason: SignedOutReason): String? = when (reason) {
    SignedOutReason.SessionEnded -> "Your session ended. Sign in again."
    SignedOutReason.AccountDisabled -> "This account has been disabled. Contact your school administrator."
    SignedOutReason.Never, SignedOutReason.YouSignedOut -> null
}
