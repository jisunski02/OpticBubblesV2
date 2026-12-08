package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.sheet.SheetSpec

sealed interface ScanStatus {
    data object Searching : ScanStatus
    /** The sheet in view isn't the one the chosen key is for; [found] is what it says it is, when the camera could read that. */
    data class WrongSheet(val found: SheetSpec? = null) : ScanStatus
    /** A sheet was just taken and scanning goes on: waiting for the next sheet to replace it. */
    data object NextSheet : ScanStatus
    data class Reading(val frames: Int, val needed: Int) : ScanStatus
}
