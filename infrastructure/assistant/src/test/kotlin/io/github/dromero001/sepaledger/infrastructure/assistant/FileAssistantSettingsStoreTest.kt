package io.github.dromero001.sepaledger.infrastructure.assistant

import io.github.dromero001.sepaledger.application.port.AssistantProvider
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.PosixFilePermission.OWNER_READ
import java.nio.file.attribute.PosixFilePermission.OWNER_WRITE
import kotlin.io.path.readText
import kotlin.io.path.writeText

class FileAssistantSettingsStoreTest {
    @TempDir
    lateinit var folder: Path

    private val file get() = folder.resolve("assistant.properties")
    private val store get() = FileAssistantSettingsStore(file)
    private val settings =
        AssistantSettings(AssistantProvider.ANTHROPIC, "https://api.anthropic.com", "a-model", "sk-ant-secret")

    @Test
    fun `has no assistant until one is configured`() {
        store.load() shouldBe AssistantSettings.NONE
    }

    @Test
    fun `keeps the settings for the next time the application starts`() {
        store.save(settings)

        FileAssistantSettingsStore(file).load() shouldBe settings
    }

    @Test
    fun `creates the folder it needs and replaces earlier settings`() {
        val nested = FileAssistantSettingsStore(folder.resolve("new/assistant.properties"))

        nested.save(settings)
        nested.save(settings.copy(model = "another-model"))

        nested.load().model shouldBe "another-model"
    }

    @Test
    fun `lets only the user who saved them read the file, since it holds the API key`() {
        store.save(settings)

        val posix = Files.getFileAttributeView(file, java.nio.file.attribute.PosixFileAttributeView::class.java)
        val acl = Files.getFileAttributeView(file, AclFileAttributeView::class.java)
        if (posix != null) {
            Files.getPosixFilePermissions(file) shouldContainExactly setOf(OWNER_READ, OWNER_WRITE)
        } else {
            acl.acl.map { it.principal() } shouldContainExactly listOf(Files.getOwner(file))
        }
    }

    @Test
    fun `falls back to no assistant when the file names a provider it does not know`() {
        file.writeText(
            """
            provider=SOMETHING_ELSE
            baseUrl=http://localhost
            model=m
            """.trimIndent(),
        )

        store.load() shouldBe AssistantSettings.NONE
    }

    @Test
    fun `writes a plain properties file a person can read`() {
        store.save(settings.copy(apiKey = ""))

        file
            .readText()
            .lines()
            .filter { !it.startsWith("#") && it.isNotBlank() }
            .sorted() shouldBe
            listOf("apiKey=", """baseUrl=https\://api.anthropic.com""", "model=a-model", "provider=ANTHROPIC")
    }

    @Test
    fun `a damaged file means no assistant, never an application that cannot work`() {
        val damaged = Files.createTempDirectory("sepa-ledger-settings").resolve("assistant.properties")
        listOf("apiKey=\\u00ZZ".toByteArray(), byteArrayOf(-1, -2, -3)).forEach { content ->
            Files.write(damaged, content)

            FileAssistantSettingsStore(damaged).load() shouldBe AssistantSettings.NONE
        }
    }
}
