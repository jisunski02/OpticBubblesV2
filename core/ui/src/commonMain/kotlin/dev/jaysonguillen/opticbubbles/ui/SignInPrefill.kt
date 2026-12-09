package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * What the sign-in form starts with. Empty everywhere except where an app shell asks for it: the desktop app reads `OPTICBUBBLES_SERVER`,
 * `OPTICBUBBLES_SCHOOL`, `OPTICBUBBLES_EMAIL` and `OPTICBUBBLES_PASSWORD` so a copy can open with the form already filled in (handy for trying
 * several accounts side by side). It never signs in by itself: the person still presses Sign in.
 */
data class SignInPrefill(val server: String = "", val school: String = "", val email: String = "", val password: String = "") {
    companion object {
        /** Builds it from a lookup of variables, so it can be tested without touching the real environment. */
        fun from(variable: (String) -> String?) = SignInPrefill(
            server = variable("OPTICBUBBLES_SERVER").orEmpty(), school = variable("OPTICBUBBLES_SCHOOL").orEmpty(),
            email = variable("OPTICBUBBLES_EMAIL").orEmpty(), password = variable("OPTICBUBBLES_PASSWORD").orEmpty(),
        )
    }
}

val LocalSignInPrefill = staticCompositionLocalOf { SignInPrefill() }
