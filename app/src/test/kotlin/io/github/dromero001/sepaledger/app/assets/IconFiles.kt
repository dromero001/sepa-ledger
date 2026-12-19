package io.github.dromero001.sepaledger.app.assets

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Packs PNG images into the icon containers the installers need: Windows .ico and macOS .icns. */
object IconFiles {
    private const val ICO_HEADER = 6
    private const val ICO_ENTRY = 16
    private const val ICNS_HEADER = 8
    private const val MAX_ICO_SIZE = 256

    /** An .ico file whose images are PNGs (supported since Windows Vista), one per size. */
    fun ico(pngsBySize: Map<Int, ByteArray>): ByteArray {
        val images = pngsBySize.toSortedMap()
        val header = ByteBuffer.allocate(ICO_HEADER + ICO_ENTRY * images.size).order(ByteOrder.LITTLE_ENDIAN)
        header.putShort(0).putShort(1).putShort(images.size.toShort())
        var offset = header.capacity()
        images.forEach { (size, png) ->
            require(size <= MAX_ICO_SIZE) { "An .ico image is at most $MAX_ICO_SIZE pixels, not $size" }
            val dimension = (size % MAX_ICO_SIZE).toByte() // 0 means 256
            header
                .put(dimension)
                .put(dimension)
                .put(0)
                .put(0)
            header
                .putShort(1)
                .putShort(32)
                .putInt(png.size)
                .putInt(offset)
            offset += png.size
        }
        return ByteArrayOutputStream()
            .apply {
                write(header.array())
                images.values.forEach(::write)
            }.toByteArray()
    }

    /** An .icns file with PNG images, keyed by their ICNS type, such as `ic10` for 1024 pixels. */
    fun icns(pngsByType: Map<String, ByteArray>): ByteArray {
        val body = ByteArrayOutputStream()
        pngsByType.forEach { (type, png) ->
            require(type.length == 4) { "An ICNS type has four characters, not '$type'" }
            body.write(type.toByteArray(Charsets.US_ASCII))
            body.write(ByteBuffer.allocate(4).putInt(ICNS_HEADER + png.size).array())
            body.write(png)
        }
        return ByteArrayOutputStream()
            .apply {
                write("icns".toByteArray(Charsets.US_ASCII))
                write(ByteBuffer.allocate(4).putInt(ICNS_HEADER + body.size()).array())
                write(body.toByteArray())
            }.toByteArray()
    }
}
