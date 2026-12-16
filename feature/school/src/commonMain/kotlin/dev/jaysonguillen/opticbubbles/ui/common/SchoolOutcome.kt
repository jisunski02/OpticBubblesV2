package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CancellationException

/** Runs a call and turns whatever goes wrong into the line to show, so a use case never throws for an expected outcome. */
internal suspend fun <Value> schoolOutcomeOf(call: suspend () -> Value): SchoolOutcome<Value> =
    try { SchoolOutcome.Success(call()) } catch (cancelled: CancellationException) { throw cancelled } catch (failure: Exception) { SchoolOutcome.Failure(schoolProblem(failure)) }
