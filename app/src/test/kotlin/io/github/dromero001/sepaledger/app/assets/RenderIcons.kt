package io.github.dromero001.sepaledger.app.assets

import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import kotlin.io.path.createDirectories
import kotlin.io.path.writeBytes

/** Draws the application icon in every size the window and the installers need. Run by `./gradlew renderIcons`. */
@Tag("icons")
class RenderIcons {
    @Test
    fun `renders the icon as png, ico and icns`() {
        val png =
            listOf(16, 24, 32, 48, 64, 128, 256, 512, 1024).associateWith { size ->
                renderPng(size, size) { AppIcon() }
            }
        val packaging = outputFolder("icons.dir").createDirectories()
        val resources = outputFolder("resources.dir").createDirectories()

        resources.resolve("icon.png").writeBytes(png.getValue(256))
        packaging.resolve("sepa-ledger.png").writeBytes(png.getValue(512))
        packaging.resolve("sepa-ledger.ico").writeBytes(IconFiles.ico(png.filterKeys { it <= 256 }))
        packaging.resolve("sepa-ledger.icns").writeBytes(
            IconFiles.icns(
                linkedMapOf(
                    "ic07" to png.getValue(128),
                    "ic08" to png.getValue(256),
                    "ic09" to png.getValue(512),
                    "ic10" to png.getValue(1024),
                    "ic11" to png.getValue(32),
                    "ic12" to png.getValue(64),
                    "ic13" to png.getValue(256),
                    "ic14" to png.getValue(512),
                ),
            ),
        )
    }
}
