package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.network.Access
import dev.jaysonguillen.opticbubbles.ui.AllowEverything
import dev.jaysonguillen.opticbubbles.ui.Capabilities
import dev.jaysonguillen.opticbubbles.ui.Permissions

/**
 * What the screens may offer, given who is signed in: everything when nobody is, the school's policy when someone is, nothing when blocked. The school's server
 * owns subjects, classes and students for anyone signed in, and the faculty own the answer keys: admins and the superadmin ([role]) only look at keys, so they are
 * never offered making one, whatever the policy says.
 */
internal fun policyPermissions(access: Access, role: String? = null): Permissions = when (access) {
    Access.Unrestricted -> AllowEverything
    is Access.Allowed -> Permissions { capability ->
        capability != Capabilities.EDIT_STRUCTURE &&
            !(capability == Capabilities.MANAGE_KEYS && (role == "admin" || role == "superadmin")) &&
            access.policy.allows(capability)
    }
    is Access.Blocked -> Permissions { false }
}
