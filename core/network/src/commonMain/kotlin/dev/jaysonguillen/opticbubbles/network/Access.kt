package dev.jaysonguillen.opticbubbles.network

import kotlin.time.Instant

enum class BlockReason {
    /** The school switched this account off (disabled or suspended). */
    Disabled,

    /** The device hasn't been able to check with the server for longer than the school allows. */
    Expired,
}

/** What the signed-in state means for using the app right now. */
sealed interface Access {
    /** Nobody is signed in: the app works on its own, as it always has. */
    data object Unrestricted : Access

    /** Signed in and in good standing: the policy says which actions are allowed. */
    data class Allowed(val policy: Policy) : Access

    data class Blocked(val reason: BlockReason) : Access
}

/**
 * Turns who is signed in into what they may do at [now]. A policy that isn't `active`, or that has run past its `valid_until`
 * (the offline allowance the server gave it), blocks the app; a `valid_until` that can't be read counts as run out.
 */
fun SessionState.access(now: Instant): Access = when (this) {
    is SessionState.SignedOut -> Access.Unrestricted
    is SessionState.SignedIn -> {
        val policy = account.policy
        val validUntil = runCatching { Instant.parse(policy.validUntil) }.getOrNull()
        when {
            policy.status != "active" -> Access.Blocked(BlockReason.Disabled)
            validUntil == null || now >= validUntil -> Access.Blocked(BlockReason.Expired)
            else -> Access.Allowed(policy)
        }
    }
}
