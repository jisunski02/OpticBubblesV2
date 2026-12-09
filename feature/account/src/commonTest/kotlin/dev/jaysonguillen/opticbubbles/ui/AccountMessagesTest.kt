package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.signInProblem
import dev.jaysonguillen.opticbubbles.network.ApiException
import dev.jaysonguillen.opticbubbles.network.InvalidServerAddress
import dev.jaysonguillen.opticbubbles.network.NetworkException
import dev.jaysonguillen.opticbubbles.network.SignedOutReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountMessagesTest {
    @Test
    fun wrongCredentialsNeverSayWhichPartWasWrong() {
        val message = signInProblem(ApiException(401, "invalid_credentials", "Wrong email or password."))
        assertEquals("That school, email or password isn't right.", message)
    }

    @Test
    fun tooManyTriesAndDisabledAccountsAreToldApart() {
        assertTrue(signInProblem(ApiException(429, "too_many_attempts", "slow down")).startsWith("Too many tries"))
        assertTrue(signInProblem(ApiException(403, "account_disabled", "x")).contains("administrator"))
    }

    @Test
    fun serverFaultsAndNoConnectionAreExplained() {
        assertTrue(signInProblem(ApiException(500, "internal", "x")).contains("server had a problem"))
        assertTrue(signInProblem(NetworkException()).contains("Couldn't reach the server"))
        assertTrue(signInProblem(InvalidServerAddress("Start with http://")).startsWith("Start with"))
        assertEquals("Something went wrong. Try again.", signInProblem(IllegalStateException("boom")))
    }

    @Test
    fun onlyUnaskedForSignOutsGetANotice() {
        assertNull(signedOutNotice(SignedOutReason.Never))
        assertNull(signedOutNotice(SignedOutReason.YouSignedOut))
        assertTrue(signedOutNotice(SignedOutReason.SessionEnded)!!.contains("Sign in again"))
        assertTrue(signedOutNotice(SignedOutReason.AccountDisabled)!!.contains("disabled"))
    }

    @Test
    fun capabilitiesReadAsPlainWords() {
        assertEquals("Correct scanned scores", capabilityLabel("correct_scores"))
        assertEquals("Edit answer keys", capabilityLabel("edit_answer_keys"))
        assertEquals("Faculty", roleLabel("faculty"))
    }
}

class BlockedMessagesTest {
    @Test
    fun eachReasonSaysWhatToDoAndThatTheRecordsAreSafe() {
        for (reason in dev.jaysonguillen.opticbubbles.network.BlockReason.entries) {
            assertTrue(blockedExplanation(reason).contains("records on this device are safe"), reason.name)
        }
        assertTrue(blockedExplanation(dev.jaysonguillen.opticbubbles.network.BlockReason.Disabled).contains("administrator"))
        assertTrue(blockedExplanation(dev.jaysonguillen.opticbubbles.network.BlockReason.Expired).contains("Connect to the internet"))
        assertTrue(blockedTitle(dev.jaysonguillen.opticbubbles.network.BlockReason.Disabled) != blockedTitle(dev.jaysonguillen.opticbubbles.network.BlockReason.Expired))
    }
}
