package dev.jaysonguillen.opticbubbles.ui

// Score corrections faculty asked for: an admin approves one or turns it down with a reason the faculty member will read.

interface CorrectionsRepository {
    suspend fun waiting(): List<WaitingCorrection>
    suspend fun approve(correctionId: String)
    suspend fun turnDown(correctionId: String, reason: String)
}

class LoadWaitingCorrections(private val repository: CorrectionsRepository) {
    suspend operator fun invoke(): SchoolOutcome<List<WaitingCorrection>> = schoolOutcomeOf { repository.waiting() }
}

class ApproveWaitingCorrection(private val repository: CorrectionsRepository) {
    suspend operator fun invoke(correctionId: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.approve(correctionId) }
}

class TurnDownWaitingCorrection(private val repository: CorrectionsRepository) {
    suspend operator fun invoke(correctionId: String, reason: String): SchoolOutcome<Unit> = schoolOutcomeOf { repository.turnDown(correctionId, reason) }
}

class SchoolCorrectionsRepository(private val api: SchoolApi) : CorrectionsRepository {
    override suspend fun waiting() = api.waitingCorrections()
    override suspend fun approve(correctionId: String) = api.approveCorrection(correctionId)
    override suspend fun turnDown(correctionId: String, reason: String) = api.turnDownCorrection(correctionId, reason)
}
