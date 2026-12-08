package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/** The ids of the actions a school can switch on or off per role, as the server names them. */
object Capabilities {
    const val SET_PASSING_MARKS = "set_passing_marks"
    const val MANAGE_KEYS = "manage_keys"
    const val MANAGE_STUDENTS = "manage_students"
    const val CORRECT_SCORES = "correct_scores"
    const val RELEASE_RESULTS = "release_results"
    const val SHOW_MARKED_SHEETS = "show_marked_sheets"
}

/** Whether the person using the app may do something. Screens ask this to decide what to show, and never know about sign-in. */
fun interface Permissions {
    fun allows(capability: String): Boolean
}

/** Used when nobody is signed in: everything on the device is the teacher's own. */
val AllowEverything = Permissions { true }

val LocalPermissions = staticCompositionLocalOf { AllowEverything }

@Composable
fun allowed(capability: String): Boolean = LocalPermissions.current.allows(capability)
