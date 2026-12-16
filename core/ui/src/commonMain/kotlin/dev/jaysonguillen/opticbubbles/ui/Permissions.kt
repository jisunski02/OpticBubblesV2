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

    // The faculty tools, each its own switch (the superadmin can also set them for one subject, class or person; the server answers, class by class, what is allowed).
    const val RELEASE_NOW = "release_now"
    const val SCHEDULE_RELEASE = "schedule_release"
    const val RELEASE_BULK = "release_bulk"
    const val WITHDRAW_RELEASE = "withdraw_release"
    const val RELEASE_OVERRIDE = "release_override"
    const val EXAM_PAGE_OPTIONS = "exam_page_options"
    const val REVIEW_RECHECKS = "review_rechecks"

    /** Board exams (kept on the device): one switch for all faculty. When it is off the feature is hidden from every teacher. */
    const val BOARD_EXAMS = "board_exams"

    /** Scanning sheets and sending their scores: a switch for all faculty and one for each teacher. Off means the scan buttons are disabled and the school refuses uploads. */
    const val SCAN_SHEETS = "scan_sheets"
    const val ONLINE_ASSESSMENT = "online_assessment"

    /** The student role's switch: whether students may ask for a released score to be checked again (off until the superadmin turns it on). */
    const val RECHECK_REQUESTS = "recheck_requests"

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
    Capabilities.RELEASE_NOW -> "Release results right away"
    Capabilities.SCHEDULE_RELEASE -> "Schedule a release for later"
    Capabilities.RELEASE_BULK -> "Release several exams or classes at once"
    Capabilities.WITHDRAW_RELEASE -> "Take released results back"
    Capabilities.RELEASE_OVERRIDE -> "Release over a warning"
    Capabilities.EXAM_PAGE_OPTIONS -> "Choose what students see with an exam"
    Capabilities.REVIEW_RECHECKS -> "Answer students' recheck requests"
    Capabilities.BOARD_EXAMS -> "Use board exams"
    Capabilities.SCAN_SHEETS -> "Scan answer sheets"
    Capabilities.ONLINE_ASSESSMENT -> "Run online assessments"
    Capabilities.RECHECK_REQUESTS -> "Students may ask for a recheck"
    else -> id.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

fun roleLabel(role: String): String = role.replaceFirstChar { it.uppercase() }
