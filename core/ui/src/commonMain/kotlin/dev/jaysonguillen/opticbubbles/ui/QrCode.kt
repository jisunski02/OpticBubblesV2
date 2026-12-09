package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import qrcode.QRCode
import qrcode.raw.ErrorCorrectionLevel

/** A QR code as a grid of modules: true is dark. Row 0 is the top. */
object QrMatrix {
    fun of(text: String): List<List<Boolean>> =
        QRCode.ofSquares().withErrorCorrectionLevel(ErrorCorrectionLevel.MEDIUM).build(text).rawData.map { row -> row.map { square -> square.dark } }
}

/** The QR code for [text], drawn black on white with the quiet border scanners need, so a phone camera can open a link from the screen or a printout. */
@Composable
fun QrCode(text: String, modifier: Modifier = Modifier, size: Dp = 200.dp) {
    val modules = remember(text) { QrMatrix.of(text) }
    Canvas(modifier.size(size)) {
        drawRect(Color.White)
        val quietZone = 4
        val moduleSize = this.size.width / (modules.size + quietZone * 2)
        for ((row, line) in modules.withIndex()) {
            for ((column, dark) in line.withIndex()) {
                if (dark) drawRect(Color.Black, Offset((column + quietZone) * moduleSize, (row + quietZone) * moduleSize), Size(moduleSize, moduleSize))
            }
        }
    }
}
