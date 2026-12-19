package io.github.dromero001.sepaledger.app.wiring

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createFile

class SelfCheckTest {
    @TempDir
    lateinit var folder: Path

    @Test
    fun `runs the whole stack on a throwaway database and finds nothing wrong`() {
        SelfCheck.run(folder).shouldBeEmpty()
    }

    @Test
    fun `reports what went wrong instead of throwing`() {
        val notAFolder = folder.resolve("file").createFile()

        SelfCheck.run(notAFolder).single() shouldStartWith "Failed: "
    }
}
