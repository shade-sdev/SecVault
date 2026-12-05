package tools

import org.jetbrains.skia.*
import org.jetbrains.skia.svg.SVGDOM
import org.jetbrains.skia.svg.SVGLength
import org.jetbrains.skia.svg.SVGLengthUnit
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Renders assets/icon.svg into the app icons: icon.png (512 px, window, tray and Linux), icon.ico (Windows
 * installer and exe) and the updater's icon.ico. Run with `gradlew generateIcons` after editing the SVG.
 *
 * Args: the SVG, then the output files (.png or .ico).
 */
fun main(args: Array<String>) {
    val svg = File(args[0]).readBytes()
    args.drop(1).map(::File).forEach { out ->
        out.parentFile.mkdirs()
        when (out.extension.lowercase()) {
            "png" -> out.writeBytes(render(svg, 512))
            "ico" -> out.writeBytes(ico(listOf(16, 20, 24, 32, 40, 48, 64, 96, 128, 256).map { it to render(svg, it) }))
            else -> error("Unsupported output: $out")
        }
        println("Wrote ${out.path}")
    }
}

/** Renders the SVG at [size] px. Small sizes are drawn large and scaled down for crisp edges. */
fun render(svg: ByteArray, size: Int): ByteArray {
    val big = maxOf(size, 1024)
    val surface = Surface.makeRasterN32Premul(big, big)
    val dom = SVGDOM(Data.makeFromBytes(svg))
    dom.root?.apply {
        width = SVGLength(big.toFloat(), SVGLengthUnit.PX)
        height = SVGLength(big.toFloat(), SVGLengthUnit.PX)
    }
    dom.setContainerSize(big.toFloat(), big.toFloat())
    dom.render(surface.canvas)
    val image = surface.makeImageSnapshot()
    if (size == big) return image.encodeToData(EncodedImageFormat.PNG)!!.bytes

    val small = Surface.makeRasterN32Premul(size, size)
    small.canvas.drawImageRect(
        image, Rect.makeWH(big.toFloat(), big.toFloat()), Rect.makeWH(size.toFloat(), size.toFloat()),
        SamplingMode.CATMULL_ROM, Paint().apply { isAntiAlias = true }, true
    )
    return small.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes
}

/** A Windows .ico holding PNG images (supported since Windows Vista). */
fun ico(images: List<Pair<Int, ByteArray>>): ByteArray {
    val header = ByteBuffer.allocate(6 + 16 * images.size).order(ByteOrder.LITTLE_ENDIAN)
    header.putShort(0).putShort(1).putShort(images.size.toShort())
    var offset = 6 + 16 * images.size
    images.forEach { (size, png) ->
        header.put((if (size >= 256) 0 else size).toByte()).put((if (size >= 256) 0 else size).toByte())
        header.put(0).put(0).putShort(1).putShort(32).putInt(png.size).putInt(offset)
        offset += png.size
    }
    return ByteArrayOutputStream().apply {
        write(header.array())
        images.forEach { write(it.second) }
    }.toByteArray()
}
