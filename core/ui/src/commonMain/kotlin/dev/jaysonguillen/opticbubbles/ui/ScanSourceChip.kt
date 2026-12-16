package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import dev.jaysonguillen.opticbubbles.data.ScanSource

/**
 * The short word on a [ScanSourceChip]. A computer has no camera, so where sheets are scanned from files ([fromFiles], see [LocalScanFromFiles])
 * a camera scan is just a "Scan".
 */
fun scanSourceChipText(source: ScanSource, fromFiles: Boolean): String = when (source) {
    ScanSource.Camera -> if (fromFiles) "Scan" else "Camera"
    ScanSource.Upload -> "Upload"
    ScanSource.Online -> "Online"
}

private fun scanSourceChipIcon(source: ScanSource, fromFiles: Boolean): ImageVector = when (source) {
    ScanSource.Camera -> if (fromFiles) Icons.Rounded.DocumentScanner else Icons.Rounded.CameraAlt
    ScanSource.Upload -> Icons.Rounded.Image
    ScanSource.Online -> Icons.Rounded.Quiz
}

/** How a score was checked, as a small tag: online is indigo, an uploaded picture teal, a camera scan neutral. */
@Composable
fun ScanSourceChip(source: ScanSource) {
    val fromFiles = LocalScanFromFiles.current
    val dark = isSystemInDarkTheme()
    val container: Color
    val content: Color
    when (source) {
        ScanSource.Online -> { container = if (dark) Color(0xFF2E2A7A) else Color(0xFFE0E7FF); content = if (dark) Color(0xFFC7D2FE) else Color(0xFF3730A3) }
        ScanSource.Upload -> { container = if (dark) Color(0xFF0B4F4A) else Color(0xFFCCFBF1); content = if (dark) Color(0xFF99F6E4) else Color(0xFF0F5F58) }
        ScanSource.Camera -> { container = MaterialTheme.colorScheme.surfaceContainer; content = MaterialTheme.colorScheme.onSurfaceVariant }
    }
    Pill(scanSourceChipText(source, fromFiles), container, content, scanSourceChipIcon(source, fromFiles))
}
