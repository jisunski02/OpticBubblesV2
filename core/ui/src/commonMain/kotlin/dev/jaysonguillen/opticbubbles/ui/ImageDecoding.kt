package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.ui.graphics.ImageBitmap

/** Decodes JPEG/PNG bytes, or null if they aren't an image. */
expect fun decodeImage(bytes: ByteArray): ImageBitmap?
