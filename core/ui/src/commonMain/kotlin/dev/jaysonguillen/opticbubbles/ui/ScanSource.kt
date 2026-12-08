package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * True where sheets are scanned from picture files instead of a camera (the desktop app). The screens use it to pick the
 * icon and the words, so a computer never talks about a camera it doesn't have.
 */
val LocalScanFromFiles = staticCompositionLocalOf { false }

/** The icon for starting a scan: a camera on a phone, an upload on a computer. */
@Composable
fun scanIcon(): ImageVector = if (LocalScanFromFiles.current) Icons.Rounded.UploadFile else Icons.Rounded.CameraAlt
