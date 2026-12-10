package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CancellationException

/** Runs a repository call and turns a thrown error into a [SchoolOutcome.Failure], so a use case never throws for an expected problem. Cancellation is passed on. */
internal suspend fun <Value> scanOutcomeOf(call: suspend () -> Value): SchoolOutcome<Value> =
    try {
        SchoolOutcome.Success(call())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        SchoolOutcome.Failure(failure.message ?: "Something went wrong")
    }
