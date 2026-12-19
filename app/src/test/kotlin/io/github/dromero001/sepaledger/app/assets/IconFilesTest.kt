package io.github.dromero001.sepaledger.app.assets

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class IconFilesTest {
    private val small = byteArrayOf(1, 2, 3)
    private val large = byteArrayOf(4, 5, 6, 7)

    @Test
    fun `writes an ico directory that points at each png`() {
        val ico = ByteBuffer.wrap(IconFiles.ico(mapOf(256 to large, 16 to small))).order(ByteOrder.LITTLE_ENDIAN)

        ico.getShort(0) shouldBe 0
        ico.getShort(2) shouldBe 1
        ico.getShort(4) shouldBe 2
        ico.get(6) shouldBe 16.toByte()
        ico.getInt(6 + 8) shouldBe 3
        ico.getInt(6 + 12) shouldBe 38
        ico.get(22) shouldBe 0.toByte()
        ico.getInt(22 + 12) shouldBe 41
        ico.get(38) shouldBe 1.toByte()
        ico.get(41) shouldBe 4.toByte()
    }

    @Test
    fun `writes icns entries with their type and length`() {
        val icns = IconFiles.icns(mapOf("ic07" to small))
        val buffer = ByteBuffer.wrap(icns)

        String(icns, 0, 4) shouldBe "icns"
        buffer.getInt(4) shouldBe icns.size
        String(icns, 8, 4) shouldBe "ic07"
        buffer.getInt(12) shouldBe 11
        icns.size shouldBe 19
    }
}
