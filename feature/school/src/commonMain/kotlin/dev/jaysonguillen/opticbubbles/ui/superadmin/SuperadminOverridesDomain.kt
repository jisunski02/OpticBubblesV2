package dev.jaysonguillen.opticbubbles.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The superadmin's finer switches ("Exceptions"): a capability turned off (or on) for one subject, one class or one teacher, on top of what the role may do.
// The most specific one wins: person, then class, then subject, then the role's own setting. Only the superadmin may read or change them (the server enforces it).

const val SUPERADMIN_OVERRIDES_REASON_LIMIT = 255

const val SUPERADMIN_OVERRIDES_EXPLANATION =
    "Turn a switch off or on for one subject, one class or one teacher. The most specific one wins: person, then class, then subject, then the role's setting."

/** What an exception is for. [wire] is the word the server uses. */
enum class SuperadminOverridesScopeType(val wire: String, val label: String, val noun: String) {
    Subject("subject", "Subject", "subject"),
    Class("class", "Class", "class"),
    User("user", "Person", "teacher"),
}

/** The filter chips above the list. */
enum class SuperadminOverridesFilter(val label: String, val scope: SuperadminOverridesScopeType?) {
    All("All", null),
    Subjects("Subjects", SuperadminOverridesScopeType.Subject),
    Classes("Classes", SuperadminOverridesScopeType.Class),
    People("People", SuperadminOverridesScopeType.User),
}

/** The switches worth offering for one subject, class or teacher; the order is the order of the picker. */
val SUPERADMIN_OVERRIDES_CAPABILITIES: List<String> = listOf(
    Capabilities.SCAN_SHEETS, Capabilities.RELEASE_RESULTS, Capabilities.MANAGE_STUDENTS, Capabilities.MANAGE_KEYS,
    Capabilities.CORRECT_SCORES, Capabilities.SET_PASSING_MARKS, Capabilities.REVIEW_RECHECKS, Capabilities.BOARD_EXAMS,
)

/** The switch as a noun phrase that reads well in front of "is off": "Scanning sheets is off for class 7-Rose". */
fun superadminOverridesCapabilityPhrase(capability: String): String = when (capability) {
    Capabilities.SCAN_SHEETS -> "Scanning sheets"
    Capabilities.RELEASE_RESULTS -> "Releasing results"
    Capabilities.MANAGE_STUDENTS -> "Adding and editing students"
    Capabilities.MANAGE_KEYS -> "Making answer keys"
    Capabilities.CORRECT_SCORES -> "Correcting scores"
    Capabilities.SET_PASSING_MARKS -> "Changing passing marks"
    Capabilities.REVIEW_RECHECKS -> "Answering recheck requests"
    Capabilities.BOARD_EXAMS -> "Board exams"
    else -> capabilityLabel(capability)
}

@Serializable data class SuperadminOverridesScope(val type: String = "", val id: String? = null, val name: String? = null)

@Serializable
data class SuperadminOverridesEntry(
    val id: String,
    val capability: String,
    val scope: SuperadminOverridesScope = SuperadminOverridesScope(),
    val allowed: Boolean = false,
    val reason: String? = null,
    @SerialName("updated_by") val updatedBy: String? = null,
    /** ISO time as the server sends it; it sorts as text. */
    @SerialName("updated_at") val updatedAt: String = "",
) {
    val scopeType: SuperadminOverridesScopeType? get() = SuperadminOverridesScopeType.entries.firstOrNull { it.wire == scope.type }
}

/** One subject, class or teacher an exception can be made for. */
data class SuperadminOverridesTarget(val type: SuperadminOverridesScopeType, val id: String, val name: String)

/** Everything the add dialog can pick from. */
data class SuperadminOverridesChoices(val subjects: List<SuperadminOverridesTarget>, val classes: List<SuperadminOverridesTarget>, val people: List<SuperadminOverridesTarget>) {
    fun of(type: SuperadminOverridesScopeType): List<SuperadminOverridesTarget> = when (type) {
        SuperadminOverridesScopeType.Subject -> subjects
        SuperadminOverridesScopeType.Class -> classes
        SuperadminOverridesScopeType.User -> people
    }
}

/** What the person has chosen in the add dialog. Off is the default, because turning something off is what an exception is usually for. */
data class SuperadminOverridesDraft(
    val capability: String? = null,
    val scopeType: SuperadminOverridesScopeType = SuperadminOverridesScopeType.Class,
    val target: SuperadminOverridesTarget? = null,
    val allowed: Boolean = false,
    val reason: String = "",
)

/** What is sent to set one. */
data class SuperadminOverridesInput(val capability: String, val scopeType: SuperadminOverridesScopeType, val scopeId: String, val allowed: Boolean, val reason: String?)

// ---- Rules --------------------------------------------------------------------------------------------------------------

/** The exceptions a filter chip shows. */
fun superadminOverridesFiltered(entries: List<SuperadminOverridesEntry>, filter: SuperadminOverridesFilter): List<SuperadminOverridesEntry> =
    if (filter.scope == null) entries else entries.filter { it.scopeType == filter.scope }

/** Most recently changed first, so what the superadmin just did is at the top; entries with the same time keep a steady order by capability then name. */
fun superadminOverridesInOrder(entries: List<SuperadminOverridesEntry>): List<SuperadminOverridesEntry> =
    entries.sortedWith(compareByDescending<SuperadminOverridesEntry> { it.updatedAt }.thenBy { it.capability }.thenBy { it.scope.name.orEmpty().lowercase() })

/** "class 7-Rose", "subject Math", or just the name for a teacher. */
fun superadminOverridesScopeText(type: SuperadminOverridesScopeType?, name: String?): String {
    val shown = name?.takeIf { it.isNotBlank() } ?: "(removed)"
    return when (type) {
        SuperadminOverridesScopeType.Subject -> "subject $shown"
        SuperadminOverridesScopeType.Class -> "class $shown"
        SuperadminOverridesScopeType.User -> shown
        null -> shown
    }
}

/** "Scanning sheets is off for class 7-Rose". */
fun superadminOverridesSentence(capability: String, allowed: Boolean, type: SuperadminOverridesScopeType?, name: String?): String =
    "${superadminOverridesCapabilityPhrase(capability)} is ${if (allowed) "on" else "off"} for ${superadminOverridesScopeText(type, name)}"

fun superadminOverridesSentence(entry: SuperadminOverridesEntry): String = superadminOverridesSentence(entry.capability, entry.allowed, entry.scopeType, entry.scope.name)

/** The first thing missing from the draft, or null when it can be saved. */
fun superadminOverridesProblem(draft: SuperadminOverridesDraft): String? {
    if (draft.capability == null) return "Choose what to switch."
    if (draft.target == null) return "Choose the ${draft.scopeType.noun} this is for."
    if (draft.target.type != draft.scopeType) return "Choose the ${draft.scopeType.noun} this is for."
    if (draft.reason.trim().length > SUPERADMIN_OVERRIDES_REASON_LIMIT) return "The reason can have at most $SUPERADMIN_OVERRIDES_REASON_LIMIT letters."
    return null
}

/** A hint under the reason field: a teacher sees the reason next to the disabled button, so an off switch should say why. */
fun superadminOverridesReasonHint(draft: SuperadminOverridesDraft): String =
    if (draft.allowed) "A reason is only kept for a switch that is off." else if (draft.reason.isBlank()) "Tip: say why, the teacher sees it next to the greyed-out button." else "The teacher will see this."

/** What to send for a draft, or null while it still has a problem. A reason is kept only for an off switch (the server drops it otherwise). */
fun superadminOverridesInputOf(draft: SuperadminOverridesDraft): SuperadminOverridesInput? {
    if (superadminOverridesProblem(draft) != null) return null
    val target = draft.target ?: return null
    return SuperadminOverridesInput(draft.capability ?: return null, draft.scopeType, target.id, draft.allowed, draft.reason.trim().takeIf { !draft.allowed && it.isNotEmpty() })
}

fun superadminOverridesEmptyLine(filter: SuperadminOverridesFilter): String =
    if (filter == SuperadminOverridesFilter.All) "There are no exceptions. Every subject, class and teacher follows the role's setting."
    else "There are no exceptions for ${filter.label.lowercase()}."

// ---- Use cases ----------------------------------------------------------------------------------------------------------

interface SuperadminOverridesRepository {
    suspend fun list(): List<SuperadminOverridesEntry>
    /** The subjects, this year's classes and the active teachers an exception can be made for. */
    suspend fun choices(): SuperadminOverridesChoices
    suspend fun set(input: SuperadminOverridesInput)
    suspend fun remove(id: String)
}

class SuperadminOverridesLoad(private val repository: SuperadminOverridesRepository) {
    suspend operator fun invoke(): SchoolOutcome<List<SuperadminOverridesEntry>> = schoolOutcomeOf { repository.list() }
}

class SuperadminOverridesLoadChoices(private val repository: SuperadminOverridesRepository) {
    suspend operator fun invoke(): SchoolOutcome<SuperadminOverridesChoices> = schoolOutcomeOf { repository.choices() }
}

/** Sets one exception. A draft with a problem is never sent. */
class SuperadminOverridesSave(private val repository: SuperadminOverridesRepository) {
    suspend operator fun invoke(draft: SuperadminOverridesDraft): SchoolOutcome<Unit> {
        val input = superadminOverridesInputOf(draft) ?: return SchoolOutcome.Failure(superadminOverridesProblem(draft) ?: "Check the exception.")
        return schoolOutcomeOf { repository.set(input) }
    }
}

class SuperadminOverridesRemove(private val repository: SuperadminOverridesRepository) {
    suspend operator fun invoke(id: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.remove(id) }
}

// ---- Data layer ---------------------------------------------------------------------------------------------------------

@Serializable private data class SuperadminOverridesReply(val overrides: List<SuperadminOverridesEntry> = emptyList())

internal fun superadminOverridesBody(input: SuperadminOverridesInput): String = buildJsonObject {
    put("capability", input.capability)
    put("scope_type", input.scopeType.wire)
    put("scope_id", input.scopeId)
    put("allowed", input.allowed)
    input.reason?.let { put("reason", it) }
}.toString()

/** The school's server through [SchoolApi]. */
class SuperadminOverridesServerRepository(private val api: SchoolApi) : SuperadminOverridesRepository {
    override suspend fun list(): List<SuperadminOverridesEntry> = api.session.get("/v1/capability-overrides", SuperadminOverridesReply.serializer()).overrides

    override suspend fun choices(): SuperadminOverridesChoices {
        val subjects = api.subjectList().map { SuperadminOverridesTarget(SuperadminOverridesScopeType.Subject, it.id, it.name) }
        // Classes are named with their subject, as the server names them, so two "7-Rose" classes can be told apart.
        val classes = api.currentYear()?.let { year -> api.classes(year.id) }.orEmpty()
            .map { SuperadminOverridesTarget(SuperadminOverridesScopeType.Class, it.id, "${it.subject.name} · ${it.name}") }
        val people = api.users().filter { it.role == "faculty" && it.status == "active" }.map { SuperadminOverridesTarget(SuperadminOverridesScopeType.User, it.id, it.name) }
        return SuperadminOverridesChoices(subjects.sortedBy { it.name.lowercase() }, classes.sortedBy { it.name.lowercase() }, people.sortedBy { it.name.lowercase() })
    }

    override suspend fun set(input: SuperadminOverridesInput) {
        api.session.put("/v1/capability-overrides", superadminOverridesBody(input), JsonObject.serializer())
    }

    override suspend fun remove(id: String) = api.session.delete("/v1/capability-overrides/$id")
}
