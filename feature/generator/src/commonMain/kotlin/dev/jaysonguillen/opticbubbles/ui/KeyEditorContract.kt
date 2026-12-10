package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the answer-key editor. The draft (name, size, answers, marks) lives in the state, so going to "Preview answers" and coming back keeps what was typed.

data class KeyEditorState(
    val name: String = "",
    val questionsText: String = "20",
    val choices: Int = 4,
    /** The letters that score on each item ("" = not set yet); an item holds up to [maxCorrect] of them. */
    val accepted: List<String> = List(20) { "" },
    val maxCorrect: Int = 1,
    /** This exam's own passing mark; null means it uses the subject's, then the app-wide one. */
    val passingMark: Int? = null,
    val loaded: Boolean = false,
    /** A board part's weight in the general average, relative to the other parts. */
    val weightText: String = "1",
    val subjectMark: Int? = null,
    /** Whether the sheet (or the list of answers) is open instead of the form. */
    val onSheet: Boolean = false,
    val nameMissing: Boolean = false,
    /** The answers the key had when it was opened, so the list can show what has been changed. */
    val originalAnswers: List<String> = emptyList(),
    /** Changing a key that is the school's: whether it is being sent, and why the school or the device refused. */
    val sending: Boolean = false,
    val sendError: String? = null,
    val historyLines: List<String>? = null,
    val showingHistory: Boolean = false,
) {
    val spec: SheetSpec? get() = sheetSpecOrNull(questionsText, choices)

    /** Answers shown are always fitted to the current size, choice count and limit; what was picked beyond them is kept until saved. */
    val shown: List<String>?
        get() = spec?.let { sheet ->
            List(sheet.questions) { questionIndex -> AnswerKey.letters(accepted.getOrElse(questionIndex) { "" }.filter { it in sheet.choiceLetters }).take(maxCorrect) }
        }

    val answered: Int get() = shown?.count { it.isNotEmpty() } ?: 0

    /** The board part's weight as saved: whole, at least 1. */
    val weight: Int get() = weightText.toIntOrNull()?.coerceAtLeast(1) ?: 1

    fun canSave(locked: Boolean, board: Boolean): Boolean =
        !locked && !sending && spec != null && shown != null && name.isNotBlank() && (!board || (weightText.toIntOrNull() ?: 0) >= 1)
}

/** What the school is asked to do with a changed key; null for a key that only lives on the device. */
typealias KeyEditorSchoolSend = suspend (name: String, answers: String, alsoAccept: String, maxCorrect: Int, passingMark: Int?) -> String?

sealed interface KeyEditorIntent {
    data object Start : KeyEditorIntent
    data class ChangeName(val name: String) : KeyEditorIntent
    data class ChangeQuestions(val text: String) : KeyEditorIntent
    data class ChangeChoices(val choices: Int) : KeyEditorIntent
    data class ChangeAnswers(val accepted: List<String>) : KeyEditorIntent
    data object ClearAnswers : KeyEditorIntent
    data class ChangeMaxCorrect(val maxCorrect: Int) : KeyEditorIntent
    data class ChangePassingMark(val percent: Int?) : KeyEditorIntent
    data class ChangeWeight(val text: String) : KeyEditorIntent
    data object OpenSheet : KeyEditorIntent
    data object CloseSheet : KeyEditorIntent

    /** [schoolSend] is set when the key belongs to the school: the change goes there first. */
    data class Save(val board: Boolean, val schoolSend: KeyEditorSchoolSend?) : KeyEditorIntent
    data class OpenHistory(val history: suspend () -> List<String>?) : KeyEditorIntent
    data object CloseHistory : KeyEditorIntent
}

sealed interface KeyEditorResult {
    data class Loaded(val key: AnswerKey?) : KeyEditorResult
    data class SubjectMarkChanged(val percent: Int?) : KeyEditorResult
    data class NameChanged(val name: String) : KeyEditorResult
    data class QuestionsChanged(val text: String) : KeyEditorResult
    data class ChoicesChanged(val choices: Int) : KeyEditorResult
    data class AnswersChanged(val accepted: List<String>) : KeyEditorResult
    data class MaxCorrectChanged(val maxCorrect: Int) : KeyEditorResult
    data class PassingMarkChanged(val percent: Int?) : KeyEditorResult
    data class WeightChanged(val text: String) : KeyEditorResult
    data class SheetToggled(val open: Boolean) : KeyEditorResult
    /** Saving was asked for with no name: back to the form, where the name is asked for. */
    data object NameMissingFlagged : KeyEditorResult
    data object SendStarted : KeyEditorResult
    data object SendSucceeded : KeyEditorResult
    data class SendFailed(val message: String) : KeyEditorResult
    data object HistoryOpened : KeyEditorResult
    data class HistoryLoaded(val lines: List<String>) : KeyEditorResult
    data object HistoryClosed : KeyEditorResult
}

sealed interface KeyEditorEffect {
    /** The key was saved: the app is told (it may send the key to the school) and the editor closes. */
    data class Saved(val keyId: Long, val created: Boolean) : KeyEditorEffect
}

fun reduceKeyEditor(state: KeyEditorState, result: KeyEditorResult): KeyEditorState = when (result) {
    is KeyEditorResult.Loaded -> result.key?.let { key ->
        val decoded = AnswerKey.decode(key.answers, key.alsoAccept)
        state.copy(
            name = key.name, questionsText = key.spec.questions.toString(), choices = key.spec.choices, accepted = decoded, originalAnswers = decoded,
            maxCorrect = key.maxCorrect, passingMark = key.passingMark, weightText = key.weight.toString(), loaded = true,
        )
    } ?: state.copy(loaded = true)
    is KeyEditorResult.SubjectMarkChanged -> state.copy(subjectMark = result.percent)
    is KeyEditorResult.NameChanged -> state.copy(name = result.name, nameMissing = false)
    is KeyEditorResult.QuestionsChanged -> state.copy(questionsText = result.text)
    is KeyEditorResult.ChoicesChanged -> state.copy(choices = result.choices)
    is KeyEditorResult.AnswersChanged -> state.copy(accepted = result.accepted)
    is KeyEditorResult.MaxCorrectChanged -> state.copy(maxCorrect = result.maxCorrect)
    is KeyEditorResult.PassingMarkChanged -> state.copy(passingMark = result.percent)
    is KeyEditorResult.WeightChanged -> state.copy(weightText = result.text.filter(Char::isDigit).take(3))
    is KeyEditorResult.SheetToggled -> state.copy(onSheet = result.open)
    KeyEditorResult.NameMissingFlagged -> state.copy(nameMissing = true, onSheet = false)
    KeyEditorResult.SendStarted -> state.copy(sending = true, sendError = null)
    KeyEditorResult.SendSucceeded -> state.copy(sending = false)
    is KeyEditorResult.SendFailed -> state.copy(sending = false, sendError = result.message)
    KeyEditorResult.HistoryOpened -> state.copy(showingHistory = true, historyLines = null)
    is KeyEditorResult.HistoryLoaded -> state.copy(historyLines = result.lines)
    KeyEditorResult.HistoryClosed -> state.copy(showingHistory = false)
}

class KeyEditorStore(
    private val subjectId: Long,
    private val keyId: Long?,
    private val loadKey: LoadKeyForEditing,
    private val observeSubjectMark: ObserveKeySubjectMark,
    private val saveOnDevice: SaveKeyOnDevice,
    private val saveWithSchool: SaveKeyWithSchool,
    private val loadHistory: LoadKeyEditHistory,
    scope: CoroutineScope,
) : MviStore<KeyEditorState, KeyEditorIntent, KeyEditorResult, KeyEditorEffect>(KeyEditorState(loaded = keyId == null), scope) {

    private var loading: Job? = null
    private var watchingSubjectMark: Job? = null

    override fun reduce(state: KeyEditorState, result: KeyEditorResult) = reduceKeyEditor(state, result)

    override fun onIntent(intent: KeyEditorIntent) {
        when (intent) {
            KeyEditorIntent.Start -> start()
            is KeyEditorIntent.ChangeName -> dispatch(KeyEditorResult.NameChanged(intent.name))
            is KeyEditorIntent.ChangeQuestions -> dispatch(KeyEditorResult.QuestionsChanged(intent.text))
            is KeyEditorIntent.ChangeChoices -> dispatch(KeyEditorResult.ChoicesChanged(intent.choices))
            is KeyEditorIntent.ChangeAnswers -> dispatch(KeyEditorResult.AnswersChanged(intent.accepted))
            KeyEditorIntent.ClearAnswers -> state.value.spec?.let { sheet -> dispatch(KeyEditorResult.AnswersChanged(List(sheet.questions) { "" })) }
            is KeyEditorIntent.ChangeMaxCorrect -> dispatch(KeyEditorResult.MaxCorrectChanged(intent.maxCorrect))
            is KeyEditorIntent.ChangePassingMark -> dispatch(KeyEditorResult.PassingMarkChanged(intent.percent))
            is KeyEditorIntent.ChangeWeight -> dispatch(KeyEditorResult.WeightChanged(intent.text))
            KeyEditorIntent.OpenSheet -> dispatch(KeyEditorResult.SheetToggled(true))
            KeyEditorIntent.CloseSheet -> dispatch(KeyEditorResult.SheetToggled(false))
            is KeyEditorIntent.Save -> save(intent)
            is KeyEditorIntent.OpenHistory -> {
                dispatch(KeyEditorResult.HistoryOpened)
                scope.launch {
                    val lines = when (val outcome = loadHistory(intent.history)) {
                        is SchoolOutcome.Success -> outcome.value
                        is SchoolOutcome.Failure -> emptyList()
                    }
                    dispatch(KeyEditorResult.HistoryLoaded(lines))
                }
            }
            KeyEditorIntent.CloseHistory -> dispatch(KeyEditorResult.HistoryClosed)
        }
    }

    /** A quiet refresh: the key is read once, so coming back from the preview never overwrites the draft. */
    private fun start() {
        if (keyId != null && !state.value.loaded && loading?.isActive != true) {
            loading = scope.launch {
                val key = (loadKey(keyId) as? SchoolOutcome.Success)?.value
                dispatch(KeyEditorResult.Loaded(key))
            }
        }
        if (watchingSubjectMark == null) {
            watchingSubjectMark = scope.launch { observeSubjectMark(subjectId).collect { percent -> dispatch(KeyEditorResult.SubjectMarkChanged(percent)) } }
        }
    }

    private fun save(intent: KeyEditorIntent.Save) {
        val current = state.value
        val sheet = current.spec
        val shown = current.shown
        if (sheet == null || shown == null) return
        // A key needs a name; if it has none yet, go back to the form where it is asked for.
        if (current.name.isBlank()) {
            dispatch(KeyEditorResult.NameMissingFlagged)
            return
        }
        val (main, also) = AnswerKey.encode(shown)
        val draft = KeyEditorDraft(current.name, sheet, main, also, current.maxCorrect, current.passingMark, weight = if (intent.board) current.weight else null)
        val schoolSend = intent.schoolSend
        if (schoolSend != null && keyId != null) {
            dispatch(KeyEditorResult.SendStarted)
            scope.launch {
                when (val outcome = saveWithSchool(keyId, draft, schoolSend)) {
                    is SchoolOutcome.Success -> { dispatch(KeyEditorResult.SendSucceeded); send(KeyEditorEffect.Saved(outcome.value.keyId, outcome.value.created)) }
                    is SchoolOutcome.Failure -> dispatch(KeyEditorResult.SendFailed(outcome.message))
                }
            }
            return
        }
        scope.launch {
            when (val outcome = saveOnDevice(subjectId, keyId, draft)) {
                is SchoolOutcome.Success -> send(KeyEditorEffect.Saved(outcome.value.keyId, outcome.value.created))
                is SchoolOutcome.Failure -> dispatch(KeyEditorResult.SendFailed(outcome.message))
            }
        }
    }
}
