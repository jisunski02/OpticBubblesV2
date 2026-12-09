package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.network.Access
import dev.jaysonguillen.opticbubbles.ui.AllowEverything
import dev.jaysonguillen.opticbubbles.ui.Capabilities
import dev.jaysonguillen.opticbubbles.ui.Permissions

/** What the screens may offer, given who is signed in: everything when nobody is, the school's policy when someone is, nothing when blocked. */
internal fun policyPermissions(access: Access): Permissions = when (access) {
    Access.Unrestricted -> AllowEverything
    // The school's server owns subjects, classes and students for anyone signed in, whatever the policy says.
    is Access.Allowed -> Permissions { capability -> capability != Capabilities.EDIT_STRUCTURE && access.policy.allows(capability) }
    is Access.Blocked -> Permissions { false }
}
