package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

// The sheet settings: what the top of every printed sheet says, and the passing mark any exam falls back to.

/**
 * Runs one call of the generator feature and says how it went. Expected trouble becomes a [SchoolOutcome.Failure] with a line to show; cancelling is never swallowed,
 * or a screen that goes away would keep working. (`:feature:school` has its own helper, which this feature cannot see.)
 */
internal suspend fun <Value> generatorOutcomeOf(call: suspend () -> Value): SchoolOutcome<Value> =
    try {
        SchoolOutcome.Success(call())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (problem: Exception) {
        SchoolOutcome.Failure(problem.message ?: "Something went wrong.")
    }

/** What the settings screen shows and saves together. */
data class SheetSettingsValues(val header: SheetHeader, val passingMark: Int)

interface SheetSettingsRepository {
    suspend fun values(): SheetSettingsValues
    suspend fun save(values: SheetSettingsValues)
}

class LoadSheetSettings(private val repository: SheetSettingsRepository) {
    suspend operator fun invoke(): SchoolOutcome<SheetSettingsValues> = generatorOutcomeOf { repository.values() }
}

class SaveSheetSettings(private val repository: SheetSettingsRepository) {
    suspend operator fun invoke(values: SheetSettingsValues): SchoolOutcome<Unit> = generatorOutcomeOf { repository.save(values) }
}

/** The settings kept in the device's database. */
class LocalSheetSettingsRepository(private val repo: Repository) : SheetSettingsRepository {
    override suspend fun values() = SheetSettingsValues(repo.sheetHeader().first(), repo.passingMark().first())

    override suspend fun save(values: SheetSettingsValues) {
        repo.setSheetHeader(values.header)
        repo.setPassingMark(values.passingMark)
    }
}
