package io.github.dromero001.sepaledger.app.assets

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import javax.imageio.ImageIO

/** Renders [content] off screen at [width] x [height] pixels and returns it as a PNG. */
@OptIn(ExperimentalTestApi::class)
fun renderPng(
    width: Int,
    height: Int,
    content: @Composable () -> Unit,
): ByteArray {
    var png = ByteArray(0)
    runDesktopComposeUiTest(width, height) {
        setContent(content)
        waitForIdle()
        png = onRoot().captureToImage().toAwtImage().toPng()
    }
    return png
}

fun java.awt.image.BufferedImage.toPng(): ByteArray =
    ByteArrayOutputStream()
        .also {
            ImageIO.write(this, "png", it)
        }.toByteArray()

/** The folder a rendering task writes to, given by Gradle as a system property. */
fun outputFolder(property: String): Path =
    Path.of(checkNotNull(System.getProperty(property)) { "Run this through its Gradle task, which sets $property" })
