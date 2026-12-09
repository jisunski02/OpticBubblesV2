package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.network.Access
import dev.jaysonguillen.opticbubbles.network.BlockReason
import dev.jaysonguillen.opticbubbles.network.Capability
import dev.jaysonguillen.opticbubbles.network.Policy
import dev.jaysonguillen.opticbubbles.ui.Capabilities
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PolicyPermissionsTest {
    private val policy = Policy(
        1, "active",
        mapOf(Capabilities.MANAGE_STUDENTS to Capability(true), Capabilities.MANAGE_KEYS to Capability(false), Capabilities.CORRECT_SCORES to Capability(true, requiresApproval = true)),
        "2030-01-01T00:00:00Z",
    )

    @Test
    fun withNobodySignedInEverythingIsAllowed() {
        val permissions = policyPermissions(Access.Unrestricted)
        assertTrue(Capabilities.MANAGE_KEYS.let(permissions::allows))
        assertTrue(permissions.allows("anything"))
    }

    @Test
    fun aSignedInPersonGetsExactlyWhatThePolicyAllows() {
        val permissions = policyPermissions(Access.Allowed(policy))
        assertTrue(permissions.allows(Capabilities.MANAGE_STUDENTS))
        assertFalse(permissions.allows(Capabilities.MANAGE_KEYS), "switched off")
        assertTrue(permissions.allows(Capabilities.CORRECT_SCORES), "needing approval still lets them do it; the server holds it for approval")
        assertFalse(permissions.allows(Capabilities.RELEASE_RESULTS), "not mentioned means not allowed")
    }

    @Test
    fun theSchoolsServerAlwaysOwnsSubjectsClassesAndStudentsForAnyoneSignedIn() {
        val generous = policy.copy(capabilities = policy.capabilities + (Capabilities.EDIT_STRUCTURE to Capability(true)))
        assertFalse(policyPermissions(Access.Allowed(generous)).allows(Capabilities.EDIT_STRUCTURE), "not even a policy that lists it can switch it on")
        assertTrue(policyPermissions(Access.Unrestricted).allows(Capabilities.EDIT_STRUCTURE), "only the never-shown signed-out state could")
        assertFalse(policyPermissions(Access.Blocked(BlockReason.Disabled)).allows(Capabilities.EDIT_STRUCTURE))
    }

    @Test
    fun adminsAndTheSuperadminAreNeverOfferedMakingAnswerKeysBecauseTheFacultyOwnThem() {
        val everything = policy.copy(capabilities = policy.capabilities + (Capabilities.MANAGE_KEYS to Capability(true)))
        assertTrue(policyPermissions(Access.Allowed(everything), "faculty").allows(Capabilities.MANAGE_KEYS))
        assertFalse(policyPermissions(Access.Allowed(everything), "admin").allows(Capabilities.MANAGE_KEYS))
        assertFalse(policyPermissions(Access.Allowed(everything), "superadmin").allows(Capabilities.MANAGE_KEYS))
        assertTrue(policyPermissions(Access.Allowed(everything), "admin").allows(Capabilities.MANAGE_STUDENTS), "everything else follows the policy")
    }

    @Test
    fun aBlockedAccountMayDoNothing() {
        val permissions = policyPermissions(Access.Blocked(BlockReason.Disabled))
        assertFalse(permissions.allows(Capabilities.MANAGE_STUDENTS))
    }
}
