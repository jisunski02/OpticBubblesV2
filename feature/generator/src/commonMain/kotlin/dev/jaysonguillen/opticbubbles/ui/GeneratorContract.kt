package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.CoroutineScope

// MVI for the blank answer sheet screen. There is nothing to load or save here, so it has no use cases: the store only keeps what the person typed and picked.

data class SheetGeneratorState(
    val questionsText: String = "20",
    val choices: Int = 4,
) {
    /** The sheet these two make, or null while the number of questions is not one a sheet can have. */
    val spec: SheetSpec? get() = sheetSpecOrNull(questionsText, choices)

    /** The file the sheet is saved as. */
    val fileName: String? get() = spec?.let { "answer-sheet-${it.questions}-${it.choices}" }
}

/** A typed number of questions makes a sheet only inside the range the layout supports. */
fun sheetSpecOrNull(questionsText: String, choices: Int): SheetSpec? =
    questionsText.toIntOrNull()?.takeIf { it in SheetSpec.MIN_QUESTIONS..SheetSpec.MAX_QUESTIONS }?.let { SheetSpec(it, choices) }

sealed interface SheetGeneratorIntent {
    data class ChangeQuestions(val text: String) : SheetGeneratorIntent
    data class ChangeChoices(val choices: Int) : SheetGeneratorIntent
}

sealed interface SheetGeneratorResult {
    data class QuestionsChanged(val text: String) : SheetGeneratorResult
    data class ChoicesChanged(val choices: Int) : SheetGeneratorResult
}

fun reduceSheetGenerator(state: SheetGeneratorState, result: SheetGeneratorResult): SheetGeneratorState = when (result) {
    is SheetGeneratorResult.QuestionsChanged -> state.copy(questionsText = result.text)
    is SheetGeneratorResult.ChoicesChanged -> state.copy(choices = result.choices)
}

class SheetGeneratorStore(scope: CoroutineScope) :
    MviStore<SheetGeneratorState, SheetGeneratorIntent, SheetGeneratorResult, Nothing>(SheetGeneratorState(), scope) {

    override fun reduce(state: SheetGeneratorState, result: SheetGeneratorResult) = reduceSheetGenerator(state, result)

    override fun onIntent(intent: SheetGeneratorIntent) {
        when (intent) {
            is SheetGeneratorIntent.ChangeQuestions -> dispatch(SheetGeneratorResult.QuestionsChanged(intent.text))
            is SheetGeneratorIntent.ChangeChoices -> dispatch(SheetGeneratorResult.ChoicesChanged(intent.choices))
        }
    }
}
