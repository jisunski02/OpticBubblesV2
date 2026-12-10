package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

// Domain of the marked-sheet screen: a saved score drawn from its answers, or the photo taken at scan time.

interface ResultImageRepository {
    fun photo(resultId: Long): ByteArray?
    fun key(keyId: Long): Flow<AnswerKey?>
}

class LoadResultPhoto(private val repository: ResultImageRepository) {
    suspend operator fun invoke(resultId: Long): SchoolOutcome<ByteArray?> = scanOutcomeOf { repository.photo(resultId) }
}

class LoadResultImageKey(private val repository: ResultImageRepository) {
    suspend operator fun invoke(keyId: Long): SchoolOutcome<AnswerKey?> = scanOutcomeOf { repository.key(keyId).first() }
}

/**
 * Whether the photo (rather than the sheet drawn from the answers) is on screen: when the teacher asked for it, or when there is no key to draw
 * the sheet from. Without a photo there is nothing to show instead, so the drawn sheet stays.
 */
fun resultImageShowsPhoto(photoRequested: Boolean, hasPhoto: Boolean, keyKnown: Boolean): Boolean =
    photoRequested && hasPhoto || !keyKnown && hasPhoto

class ResultImageDataRepository(private val repository: Repository) : ResultImageRepository {
    override fun photo(resultId: Long) = repository.resultImage(resultId)
    override fun key(keyId: Long) = repository.key(keyId)
}
