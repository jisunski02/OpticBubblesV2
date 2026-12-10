package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the marked-sheet screen.

class ResultImageState(
    /** The photo marked up at scan time; null while loading or when the score was saved without one. */
    val photoBytes: ByteArray? = null,
    val key: AnswerKey? = null,
    val photoRequested: Boolean = false,
)

sealed interface ResultImageIntent {
    data object Start : ResultImageIntent
    data class ShowPhoto(val shown: Boolean) : ResultImageIntent
    data object Share : ResultImageIntent
}

sealed interface ResultImageResult {
    data class PhotoLoaded(val bytes: ByteArray?) : ResultImageResult
    data class KeyLoaded(val key: AnswerKey?) : ResultImageResult
    data class PhotoRequested(val shown: Boolean) : ResultImageResult
}

sealed interface ResultImageEffect {
    class Share(val fileName: String, val bytes: ByteArray) : ResultImageEffect
}

fun reduceResultImage(state: ResultImageState, result: ResultImageResult): ResultImageState = when (result) {
    is ResultImageResult.PhotoLoaded -> ResultImageState(result.bytes, state.key, state.photoRequested)
    is ResultImageResult.KeyLoaded -> ResultImageState(state.photoBytes, result.key, state.photoRequested)
    is ResultImageResult.PhotoRequested -> ResultImageState(state.photoBytes, state.key, result.shown)
}

class ResultImageStore(
    private val resultId: Long,
    private val keyId: Long,
    private val shareName: String,
    private val loadPhoto: LoadResultPhoto,
    private val loadKey: LoadResultImageKey,
    scope: CoroutineScope,
) : MviStore<ResultImageState, ResultImageIntent, ResultImageResult, ResultImageEffect>(ResultImageState(), scope) {
    override fun reduce(state: ResultImageState, result: ResultImageResult) = reduceResultImage(state, result)

    override fun onIntent(intent: ResultImageIntent) {
        when (intent) {
            ResultImageIntent.Start -> {
                if (state.value.photoBytes == null) scope.launch { (loadPhoto(resultId) as? SchoolOutcome.Success)?.let { dispatch(ResultImageResult.PhotoLoaded(it.value)) } }
                if (state.value.key == null) scope.launch { (loadKey(keyId) as? SchoolOutcome.Success)?.let { dispatch(ResultImageResult.KeyLoaded(it.value)) } }
            }
            is ResultImageIntent.ShowPhoto -> dispatch(ResultImageResult.PhotoRequested(intent.shown))
            ResultImageIntent.Share -> state.value.photoBytes?.let { send(ResultImageEffect.Share("$shareName.jpg", it)) }
        }
    }
}
