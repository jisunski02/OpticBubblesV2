package dev.jaysonguillen.opticbubbles.scan

import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.EncodedOrigin
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Surface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Moving grayscale pictures in and out of encoded images (JPEG, PNG...) on the desktop. */
object GrayPictures {
    /**
     * Decodes [bytes] as a grayscale picture no longer than [maxSide] pixels on its longest side, turned the right way up
     * (a phone photo carries its rotation as a note, which is applied here). Null if they aren't an image.
     */
    fun fromEncoded(bytes: ByteArray, maxSide: Int = 2800): GrayImage? = runCatching {
        val image = Image.makeFromEncoded(bytes)
        val origin = Codec.makeFromData(Data.makeFromBytes(bytes)).use { it.encodedOrigin }
        val sourceWidth = image.width
        val sourceHeight = image.height
        val turned = origin in TURNED
        val uprightWidth = if (turned) sourceHeight else sourceWidth
        val uprightHeight = if (turned) sourceWidth else sourceHeight
        val scale = min(1.0, maxSide.toDouble() / max(uprightWidth, uprightHeight))
        val width = max(1, (uprightWidth * scale).roundToInt())
        val height = max(1, (uprightHeight * scale).roundToInt())

        val surface = Surface.makeRasterN32Premul(width, height)
        surface.canvas.scale(width.toFloat() / uprightWidth, height.toFloat() / uprightHeight)
        surface.canvas.concat(uprightMatrix(origin, sourceWidth, sourceHeight))
        surface.canvas.drawImage(image, 0f, 0f)

        val argb = IntArray(width * height)
        surface.makeImageSnapshot().toComposeImageBitmap().readPixels(argb)
        val gray = ByteArray(width * height)
        for (pixel in argb.indices) {
            val colour = argb[pixel]
            val red = (colour shr 16) and 0xFF
            val green = (colour shr 8) and 0xFF
            val blue = colour and 0xFF
            gray[pixel] = ((red * 299 + green * 587 + blue * 114) / 1000).toByte()
        }
        GrayImage(width, height, gray)
    }.getOrNull()

    /** [gray] as a JPEG. */
    fun jpeg(gray: GrayImage, quality: Int): ByteArray? = runCatching {
        Image.makeRaster(ImageInfo(gray.width, gray.height, ColorType.GRAY_8, ColorAlphaType.OPAQUE), gray.pixels, gray.width)
            .encodeToData(EncodedImageFormat.JPEG, quality)?.bytes
    }.getOrNull()

    private val TURNED = setOf(EncodedOrigin.LEFT_TOP, EncodedOrigin.RIGHT_TOP, EncodedOrigin.RIGHT_BOTTOM, EncodedOrigin.LEFT_BOTTOM)

    /** Maps a pixel of the picture as stored to where it lands once the picture is the right way up. */
    private fun uprightMatrix(origin: EncodedOrigin, width: Int, height: Int): Matrix33 {
        val w = width.toFloat()
        val h = height.toFloat()
        return when (origin) {
            EncodedOrigin.TOP_RIGHT -> Matrix33(-1f, 0f, w, 0f, 1f, 0f, 0f, 0f, 1f)
            EncodedOrigin.BOTTOM_RIGHT -> Matrix33(-1f, 0f, w, 0f, -1f, h, 0f, 0f, 1f)
            EncodedOrigin.BOTTOM_LEFT -> Matrix33(1f, 0f, 0f, 0f, -1f, h, 0f, 0f, 1f)
            EncodedOrigin.LEFT_TOP -> Matrix33(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
            EncodedOrigin.RIGHT_TOP -> Matrix33(0f, -1f, h, 1f, 0f, 0f, 0f, 0f, 1f)
            EncodedOrigin.RIGHT_BOTTOM -> Matrix33(0f, -1f, h, -1f, 0f, w, 0f, 0f, 1f)
            EncodedOrigin.LEFT_BOTTOM -> Matrix33(0f, 1f, 0f, -1f, 0f, w, 0f, 0f, 1f)
            else -> Matrix33.IDENTITY
        }
    }
}
