package dev.jaysonguillen.opticbubbles.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

class AccessTest {
    private val now = Instant.parse("2026-12-10T12:00:00Z")

    private fun signedIn(status: String = "active", validUntil: String = "2026-12-17T12:00:00Z", capabilities: Map<String, Capability> = emptyMap()) =
        SessionState.SignedIn(
            Account(UserInfo("U", "Mia", "mia@school.test", "faculty"), SchoolInfo("S", "School"), Policy(1, status, capabilities, validUntil)),
            "http://localhost:8080",
        )

    @Test
    fun nobodySignedInMeansTheAppWorksOnItsOwn() {
        assertEquals(Access.Unrestricted, SessionState.SignedOut().access(now))
    }

    @Test
    fun anActivePolicyInsideItsAllowanceIsAllowed() {
        assertIs<Access.Allowed>(signedIn().access(now))
    }

    @Test
    fun anAccountTheSchoolSwitchedOffIsBlockedWhateverTheDate() {
        for (status in listOf("disabled", "suspended", "invited")) {
            assertEquals(Access.Blocked(BlockReason.Disabled), signedIn(status = status).access(now), status)
        }
    }

    @Test
    fun aPolicyPastItsAllowanceIsBlockedAsExpiredAtTheExactMoment() {
        val state = signedIn(validUntil = "2026-12-10T12:00:00Z")
        assertEquals(Access.Blocked(BlockReason.Expired), state.access(now))
        assertIs<Access.Allowed>(state.access(Instant.parse("2026-12-10T11:59:59Z")))
    }

    @Test
    fun anUnreadableDateFailsClosed() {
        assertEquals(Access.Blocked(BlockReason.Expired), signedIn(validUntil = "soon").access(now))
    }

    @Test
    fun aDisabledAccountIsToldApartFromAnExpiredOne() {
        assertEquals(Access.Blocked(BlockReason.Disabled), signedIn(status = "disabled", validUntil = "2020-01-01T00:00:00Z").access(now))
    }

    @Test
    fun anAccountsDatabaseKeyIsSafeInAFileNameAndDiffersPerPersonAndSchool() {
        fun account(school: String, user: String) = Account(UserInfo(user, "N", "n@s.test", "faculty"), SchoolInfo(school, "School"), Policy(1, "active", emptyMap(), "2999-01-01T00:00:00Z"))
        assertEquals("01SCHOOL-01USER", account("01SCHOOL", "01USER").databaseKey())
        assertEquals("S1-U1", account("S/1", "U..1").databaseKey(), "slashes and dots are dropped")
        assertTrue(account("S1", "U1").databaseKey() != account("S1", "U2").databaseKey())
        assertTrue(account("S1", "U1").databaseKey() != account("S2", "U1").databaseKey())
    }
}
