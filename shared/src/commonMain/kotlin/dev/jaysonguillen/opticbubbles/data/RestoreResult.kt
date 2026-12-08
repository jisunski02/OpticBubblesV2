package dev.jaysonguillen.opticbubbles.data

/** What a restore did. */
sealed interface RestoreResult {
    data class Restored(val subjects: Int, val students: Int, val scores: Int) : RestoreResult
    data class Rejected(val reason: String) : RestoreResult
}
