package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.BoardGrading
import dev.jaysonguillen.opticbubbles.data.BoardPreset
import dev.jaysonguillen.opticbubbles.data.BoardRule
import kotlin.coroutines.cancellation.CancellationException

// What the board setup and preset editor forms share: the rule to pass and the parts with their weights, typed as text so a half-typed number isn't rejected.
// All of it is pure, so the rules (digits only, weights adding up to 100) are tested without a screen.

/** Runs a board call and turns an exception into a [SchoolOutcome.Failure]; cancellation is never swallowed. */
internal suspend fun <Value> boardOutcomeOf(call: suspend () -> Value): SchoolOutcome<Value> =
    try {
        SchoolOutcome.Success(call())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        SchoolOutcome.Failure(failure.message ?: "Something went wrong")
    }

/** One part being typed in: its name and weight as text. */
data class BoardPartLine(val name: String, val weight: String)

private val BOARD_FIRST_PART = BoardPartLine("Part 1", "100")

/** The rule fields and the part lines of a setup or preset form. */
data class BoardFormFields(
    val average: String = "75",
    val minimum: String = "50",
    val everyPart: Boolean = false,
    val parts: List<BoardPartLine> = listOf(BOARD_FIRST_PART),
) {
    val averageValue: Int? get() = average.toIntOrNull()?.takeIf { it in 1..100 }
    val minimumValue: Int? get() = if (everyPart) averageValue else minimum.toIntOrNull()?.takeIf { it in 1..100 }
    val rule: BoardRule? get() = averageValue?.let { averageNeeded -> minimumValue?.let { partMinimum -> BoardRule(averageNeeded, partMinimum) } }
    val partsValid: Boolean get() = areBoardPartsValid(parts)

    /** The parts as saved: trimmed names with whole-number weights. Only call when [partsValid]. */
    val partsToSave: List<Pair<String, Int>> get() = parts.map { it.name.trim() to it.weight.toInt() }
}

/** What the weights add up to; a board exam needs exactly 100 (each weight is that part's percent of the general average). */
fun boardWeightTotal(parts: List<BoardPartLine>): Int = parts.sumOf { it.weight.toIntOrNull() ?: 0 }

fun areBoardPartsValid(parts: List<BoardPartLine>): Boolean =
    parts.isNotEmpty() && boardWeightTotal(parts) == 100 && parts.all { it.name.isNotBlank() && (it.weight.toIntOrNull() ?: 0) >= 1 } &&
        parts.map { it.name.trim().lowercase() }.toSet().size == parts.size

/** Gives every part the same share, the leftover points going to the first ones so the total is exactly 100. */
fun splitBoardPartsEqually(parts: List<BoardPartLine>): List<BoardPartLine> {
    val partCount = parts.size.coerceAtLeast(1)
    return parts.mapIndexed { index, part -> part.copy(weight = (100 / partCount + if (index < 100 % partCount) 1 else 0).toString()) }
}

/** Scales the weights the way they stand to add up to exactly 100, keeping their proportions. */
fun scaleBoardPartsTo100(parts: List<BoardPartLine>): List<BoardPartLine> {
    val scaled = BoardGrading.shares(parts.map { it.weight.toIntOrNull() ?: 1 })
    return parts.mapIndexed { index, part -> part.copy(weight = scaled[index].toString()) }
}

/** The form as a saved preset fills it. [everyPartFromRule] is true where a preset whose minimum equals its average should switch "every part" on (the editor does, the setup screen doesn't). */
fun boardFormOf(preset: BoardPreset, everyPartFromRule: Boolean): BoardFormFields {
    val shares = BoardGrading.shares(preset.parts.map { it.second })
    val lines = preset.parts.mapIndexed { index, part -> BoardPartLine(part.first, shares[index].toString()) }.ifEmpty { listOf(BOARD_FIRST_PART) }
    return BoardFormFields(
        average = preset.rule.generalAverage.toString(), minimum = preset.rule.partMinimum.toString(),
        everyPart = everyPartFromRule && preset.rule.partMinimum >= preset.rule.generalAverage, parts = lines,
    )
}

/** What the person can do to a form. */
sealed interface BoardFormEdit {
    data class Average(val text: String) : BoardFormEdit
    data class Minimum(val text: String) : BoardFormEdit
    data class EveryPart(val on: Boolean) : BoardFormEdit
    data class RenamePart(val index: Int, val name: String) : BoardFormEdit
    data class SetWeight(val index: Int, val weight: String) : BoardFormEdit
    /** [by] is -1 to move the part up, 1 to move it down. */
    data class MovePart(val index: Int, val by: Int) : BoardFormEdit
    data class RemovePart(val index: Int) : BoardFormEdit
    data object AddPart : BoardFormEdit
    data object SplitEqually : BoardFormEdit
    data object ScaleTo100 : BoardFormEdit
}

/** The pure step from one form to the next. Percent fields keep only digits (three at most). */
fun applyBoardFormEdit(form: BoardFormFields, edit: BoardFormEdit): BoardFormFields = when (edit) {
    is BoardFormEdit.Average -> form.copy(average = edit.text.filter(Char::isDigit).take(3))
    is BoardFormEdit.Minimum -> form.copy(minimum = edit.text.filter(Char::isDigit).take(3))
    is BoardFormEdit.EveryPart -> form.copy(everyPart = edit.on)
    is BoardFormEdit.RenamePart -> form.withPart(edit.index) { it.copy(name = edit.name.replace("\n", "")) }
    is BoardFormEdit.SetWeight -> form.withPart(edit.index) { it.copy(weight = edit.weight) }
    is BoardFormEdit.MovePart -> {
        val target = edit.index + edit.by
        if (edit.index !in form.parts.indices || target !in form.parts.indices) form
        else form.copy(parts = form.parts.toMutableList().also { moving -> moving.add(target, moving.removeAt(edit.index)) })
    }
    is BoardFormEdit.RemovePart ->
        if (form.parts.size > 1 && edit.index in form.parts.indices) form.copy(parts = form.parts.filterIndexed { index, _ -> index != edit.index }) else form
    BoardFormEdit.AddPart -> form.copy(parts = form.parts + BoardPartLine("", (100 - boardWeightTotal(form.parts)).coerceIn(1, 100).toString()))
    BoardFormEdit.SplitEqually -> form.copy(parts = splitBoardPartsEqually(form.parts))
    BoardFormEdit.ScaleTo100 -> form.copy(parts = scaleBoardPartsTo100(form.parts))
}

private fun BoardFormFields.withPart(index: Int, change: (BoardPartLine) -> BoardPartLine): BoardFormFields =
    if (index !in parts.indices) this else copy(parts = parts.mapIndexed { position, part -> if (position == index) change(part) else part })
