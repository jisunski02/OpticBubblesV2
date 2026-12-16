package dev.jaysonguillen.opticbubbles.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The school's board exam rules, kept on the server and set by an admin or the superadmin: the rule to pass (a general average, and a minimum every part must reach) and the
// presets a teacher starts a board exam from (a name, the rule, and the parts with their weights). Everything here is in whole percents.

const val ADMIN_BOARD_RULES_MAX_PARTS = 20
const val ADMIN_BOARD_RULES_NAME_LIMIT = 80
const val ADMIN_BOARD_RULES_NOTE_LIMIT = 400

/** One part of a board exam, as a share of the whole (the weights need not add up to 100: they are compared with each other). */
@Serializable data class AdminBoardRulesPart(val name: String, val weight: Int)

/** The rule to pass, which a teacher gets when they start a board exam without a preset. */
@Serializable
data class AdminBoardRulesSettings(
    @SerialName("general_average") val generalAverage: Int = 75,
    @SerialName("part_minimum") val partMinimum: Int = 50,
)

@Serializable
data class AdminBoardRulesPreset(
    val id: String,
    val name: String,
    val note: String = "",
    @SerialName("general_average") val generalAverage: Int = 75,
    @SerialName("part_minimum") val partMinimum: Int = 50,
    val position: Int = 0,
    val parts: List<AdminBoardRulesPart> = emptyList(),
)

@Serializable
data class AdminBoardRulesConfig(
    val settings: AdminBoardRulesSettings = AdminBoardRulesSettings(),
    val presets: List<AdminBoardRulesPreset> = emptyList(),
)

/** What the person types in the preset dialog. The numbers stay as text until saving, so a half-typed field never loses what was typed. */
data class AdminBoardRulesDraft(
    /** Null while making a new preset. */
    val id: String? = null,
    val name: String = "",
    val note: String = "",
    val averageText: String = "75",
    val minimumText: String = "50",
    val parts: List<AdminBoardRulesDraftPart> = listOf(AdminBoardRulesDraftPart()),
)

data class AdminBoardRulesDraftPart(val name: String = "", val weightText: String = "")

/** What is sent to make or change a preset. */
data class AdminBoardRulesPresetInput(val name: String, val note: String, val generalAverage: Int, val partMinimum: Int, val parts: List<AdminBoardRulesPart>)

fun adminBoardRulesDraftOf(preset: AdminBoardRulesPreset) = AdminBoardRulesDraft(
    id = preset.id, name = preset.name, note = preset.note, averageText = preset.generalAverage.toString(), minimumText = preset.partMinimum.toString(),
    parts = preset.parts.map { AdminBoardRulesDraftPart(it.name, it.weight.toString()) },
)

// ---- The rates ----------------------------------------------------------------------------------------------------------

enum class AdminBoardRulesRate { Average, Minimum }

sealed interface AdminBoardRulesStep {
    data class Change(val average: Int, val minimum: Int) : AdminBoardRulesStep
    /** Not done, with the line that says why. */
    data class Refused(val line: String) : AdminBoardRulesStep
}

/**
 * One step on the average or the minimum. The minimum may never be above the average, so raising it past the average, or lowering the average under the minimum, is
 * refused (not pulled along) so the person sees the rule instead of a number moving that they did not touch.
 */
fun adminBoardRulesStep(average: Int, minimum: Int, rate: AdminBoardRulesRate, delta: Int): AdminBoardRulesStep {
    val target = (if (rate == AdminBoardRulesRate.Average) average else minimum) + delta
    return when {
        target > 100 -> AdminBoardRulesStep.Refused("A rate cannot be above 100%.")
        target < 1 -> AdminBoardRulesStep.Refused("A rate cannot be below 1%.")
        rate == AdminBoardRulesRate.Minimum && target > average -> AdminBoardRulesStep.Refused("The part minimum cannot be above the general average ($average%). Raise the average first.")
        rate == AdminBoardRulesRate.Average && target < minimum -> AdminBoardRulesStep.Refused("The general average cannot be below the part minimum ($minimum%). Lower the minimum first.")
        rate == AdminBoardRulesRate.Average -> AdminBoardRulesStep.Change(target, minimum)
        else -> AdminBoardRulesStep.Change(average, target)
    }
}

/** The rule in a few words, as shown on a preset. Equal numbers mean every part must pass at the average. */
fun adminBoardRulesRuleLine(average: Int, minimum: Int): String =
    if (minimum >= average) "$average% average · every part must pass" else "$average% average · no part below $minimum%"

const val ADMIN_BOARD_RULES_EXPLANATION = "A board examinee passes when the weighted general average reaches the first number and no part is below the second."

// ---- The stacked bar ----------------------------------------------------------------------------------------------------

/**
 * Each weight as a whole percent of the total, adding up to exactly 100 (the leftover points go to the biggest remainders), so the bar never runs over or falls short.
 * With nothing to share (no parts, or all weights zero) every share is 0.
 */
fun adminBoardRulesShares(weights: List<Int>): List<Int> {
    val total = weights.sumOf { it.coerceAtLeast(0) }
    if (total <= 0) return weights.map { 0 }
    val floors = weights.map { it.coerceAtLeast(0) * 100 / total }
    var leftover = 100 - floors.sum()
    val remainders = weights.mapIndexed { index, weight -> index to (weight.coerceAtLeast(0) * 100 % total) }.sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { it.first })
    val shares = floors.toMutableList()
    for ((index, _) in remainders) {
        if (leftover == 0) break
        shares[index] += 1
        leftover -= 1
    }
    return shares
}

// ---- Checking a draft ---------------------------------------------------------------------------------------------------

private fun wholePercent(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..100 }

/** The first thing wrong with a draft, in words, or null when it can be saved. */
fun adminBoardRulesProblem(draft: AdminBoardRulesDraft): String? {
    val name = draft.name.trim()
    val average = wholePercent(draft.averageText)
    val minimum = wholePercent(draft.minimumText)
    if (name.isEmpty()) return "Give the preset a name."
    if (name.length > ADMIN_BOARD_RULES_NAME_LIMIT) return "The name can have at most $ADMIN_BOARD_RULES_NAME_LIMIT letters."
    if (draft.note.trim().length > ADMIN_BOARD_RULES_NOTE_LIMIT) return "The note can have at most $ADMIN_BOARD_RULES_NOTE_LIMIT letters."
    if (average == null) return "The general average must be a whole number from 1 to 100."
    if (minimum == null) return "The part minimum must be a whole number from 1 to 100."
    if (minimum > average) return "The part minimum cannot be above the general average."
    if (draft.parts.isEmpty()) return "Add at least one part."
    if (draft.parts.size > ADMIN_BOARD_RULES_MAX_PARTS) return "A preset can have at most $ADMIN_BOARD_RULES_MAX_PARTS parts."
    val seen = mutableSetOf<String>()
    draft.parts.forEachIndexed { index, part ->
        val partName = part.name.trim()
        if (partName.isEmpty()) return "Part ${index + 1} needs a name."
        if (partName.length > ADMIN_BOARD_RULES_NAME_LIMIT) return "Part ${index + 1}: the name can have at most $ADMIN_BOARD_RULES_NAME_LIMIT letters."
        if (wholePercent(part.weightText) == null) return "\"$partName\" needs a weight from 1 to 100."
        if (!seen.add(partName.lowercase())) return "Two parts are called \"$partName\"."
    }
    return null
}

/** What to send for a draft, or null while it still has a problem. */
fun adminBoardRulesInputOf(draft: AdminBoardRulesDraft): AdminBoardRulesPresetInput? {
    if (adminBoardRulesProblem(draft) != null) return null
    return AdminBoardRulesPresetInput(
        draft.name.trim(), draft.note.trim(), draft.averageText.trim().toInt(), draft.minimumText.trim().toInt(),
        draft.parts.map { AdminBoardRulesPart(it.name.trim(), it.weightText.trim().toInt()) },
    )
}

fun adminBoardRulesRestoreLine(added: Int): String = when (added) {
    0 -> "All the standard presets are already here."
    1 -> "Added 1 standard preset."
    else -> "Added $added standard presets."
}

// ---- Use cases ----------------------------------------------------------------------------------------------------------

interface AdminBoardRulesRepository {
    suspend fun load(): AdminBoardRulesConfig
    suspend fun saveSettings(average: Int, minimum: Int)
    suspend fun createPreset(input: AdminBoardRulesPresetInput)
    suspend fun updatePreset(id: String, input: AdminBoardRulesPresetInput)
    suspend fun deletePreset(id: String)
    /** Adds the standard presets that are missing and says how many were added. */
    suspend fun restoreStandardPresets(): Int
}

class AdminBoardRulesLoad(private val repository: AdminBoardRulesRepository) {
    suspend operator fun invoke(): SchoolOutcome<AdminBoardRulesConfig> = schoolOutcomeOf { repository.load() }
}

class AdminBoardRulesChangeRate(private val repository: AdminBoardRulesRepository) {
    suspend operator fun invoke(average: Int, minimum: Int): SchoolOutcome<Unit> = schoolOutcomeOf { repository.saveSettings(average, minimum) }
}

/** Makes a preset, or changes the one the draft came from. A draft with a problem is never sent. */
class AdminBoardRulesSavePreset(private val repository: AdminBoardRulesRepository) {
    suspend operator fun invoke(draft: AdminBoardRulesDraft): SchoolOutcome<Unit> {
        val input = adminBoardRulesInputOf(draft) ?: return SchoolOutcome.Failure(adminBoardRulesProblem(draft) ?: "Check the preset.")
        return schoolOutcomeOf { draft.id?.let { repository.updatePreset(it, input) } ?: repository.createPreset(input) }
    }
}

class AdminBoardRulesDeletePreset(private val repository: AdminBoardRulesRepository) {
    suspend operator fun invoke(id: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.deletePreset(id) }
}

class AdminBoardRulesRestorePresets(private val repository: AdminBoardRulesRepository) {
    suspend operator fun invoke(): SchoolOutcome<Int> = schoolOutcomeOf { repository.restoreStandardPresets() }
}

// ---- Data layer ---------------------------------------------------------------------------------------------------------

@Serializable private data class AdminBoardRulesRestoreReply(val added: Int = 0)

private fun adminBoardRulesBody(input: AdminBoardRulesPresetInput): String = buildJsonObject {
    put("name", input.name)
    put("note", input.note)
    put("general_average", input.generalAverage)
    put("part_minimum", input.partMinimum)
    put("parts", buildJsonArray {
        for (part in input.parts) add(buildJsonObject { put("name", part.name); put("weight", part.weight) })
    })
}.toString()

/** The school's server through [SchoolApi]. */
class AdminBoardRulesServerRepository(private val api: SchoolApi) : AdminBoardRulesRepository {
    override suspend fun load(): AdminBoardRulesConfig = api.session.get("/v1/board/config", AdminBoardRulesConfig.serializer())

    override suspend fun saveSettings(average: Int, minimum: Int) {
        api.session.put("/v1/board/settings", buildJsonObject { put("general_average", average); put("part_minimum", minimum) }.toString(), JsonObject.serializer())
    }

    override suspend fun createPreset(input: AdminBoardRulesPresetInput) {
        api.session.post("/v1/board/presets", adminBoardRulesBody(input), JsonObject.serializer())
    }

    override suspend fun updatePreset(id: String, input: AdminBoardRulesPresetInput) {
        api.session.put("/v1/board/presets/$id", adminBoardRulesBody(input), JsonObject.serializer())
    }

    override suspend fun deletePreset(id: String) = api.session.delete("/v1/board/presets/$id")

    override suspend fun restoreStandardPresets(): Int = api.session.post("/v1/board/presets/restore-defaults", null, AdminBoardRulesRestoreReply.serializer()).added
}
