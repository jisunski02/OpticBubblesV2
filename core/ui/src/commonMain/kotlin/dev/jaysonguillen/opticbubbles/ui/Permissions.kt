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

    /**
     * Creating, renaming and deleting subjects, classes and students. Not a school setting: for a signed-in person these belong to the school's server
     * (an admin sets them up under School tools), so the app never offers them. Board exams, which stay on the device, are not affected.
     */
    const val EDIT_STRUCTURE = "edit_structure"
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
