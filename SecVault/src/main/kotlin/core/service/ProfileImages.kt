package core.service

import org.jetbrains.skia.*
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Prepares pictures for the profile: decodes PNG, JPEG, WebP, GIF or BMP and shrinks them so the vault file
 * stays small. Profile pictures become a 256 px square PNG (center-cropped), backgrounds a JPEG no wider or
 * taller than 2560 px.
 */
object ProfileImages {

    const val MAX_FILE_BYTES = 30L * 1024 * 1024
    private const val AVATAR_SIZE = 256
    private const val BACKGROUND_MAX = 2560

    fun avatar(bytes: ByteArray): ByteArray {
        val image = decode(bytes)
        val side = min(image.width, image.height)
        val src = Rect.makeXYWH(((image.width - side) / 2).toFloat(), ((image.height - side) / 2).toFloat(), side.toFloat(), side.toFloat())
        return draw(image, src, AVATAR_SIZE, AVATAR_SIZE, EncodedImageFormat.PNG, 100)
    }

    fun background(bytes: ByteArray): ByteArray {
        val image = decode(bytes)
        val scale = min(1f, BACKGROUND_MAX.toFloat() / max(image.width, image.height))
        val w = (image.width * scale).roundToInt().coerceAtLeast(1)
        val h = (image.height * scale).roundToInt().coerceAtLeast(1)
        return draw(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), w, h, EncodedImageFormat.JPEG, 88)
    }

    private fun decode(bytes: ByteArray): Image {
        require(bytes.size <= MAX_FILE_BYTES) { "That image is larger than 30 MB." }
        return runCatching { Image.makeFromEncoded(bytes) }.getOrNull()?.takeIf { it.width > 0 && it.height > 0 }
            ?: throw IllegalArgumentException("That file isn't an image SecVault can read (PNG, JPEG, WebP, GIF or BMP).")
    }

    private fun draw(image: Image, src: Rect, width: Int, height: Int, format: EncodedImageFormat, quality: Int): ByteArray {
        val surface = Surface.makeRasterN32Premul(width, height)
        surface.canvas.drawImageRect(
            image, src, Rect.makeWH(width.toFloat(), height.toFloat()),
            SamplingMode.MITCHELL, Paint().apply { isAntiAlias = true }, true
        )
        return surface.makeImageSnapshot().encodeToData(format, quality)?.bytes
            ?: throw IllegalStateException("Couldn't save the image.")
    }
}
