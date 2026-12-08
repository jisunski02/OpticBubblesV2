package dev.jaysonguillen.opticbubbles.scan

import androidx.camera.view.transform.OutputTransform

/**
 * [marks] are in the analysed frame's own pixel coordinates, [transform] says how that frame sits in the preview,
 * and [at] (uptime millis) lets the screen drop a mark that has gone stale.
 */
class LiveOverlay(
    val marks: List<LiveMark>,
    val right: Int,
    val wrong: Int,
    val transform: OutputTransform?,
    val at: Long,
)
