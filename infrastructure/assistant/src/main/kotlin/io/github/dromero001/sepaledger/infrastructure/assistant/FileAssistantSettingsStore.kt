package io.github.dromero001.sepaledger.infrastructure.assistant

import io.github.dromero001.sepaledger.application.port.AssistantProvider
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.github.dromero001.sepaledger.application.port.AssistantSettingsStore
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.AclEntry
import java.nio.file.attribute.AclEntryPermission
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission.OWNER_READ
import java.nio.file.attribute.PosixFilePermission.OWNER_WRITE
import java.util.Properties
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.writer

/**
 * Keeps the assistant settings in a properties file in the user's application data folder, outside the ledger, so the
 * API key is never in the database, its backups or the audit log. The file can be read only by the user who saved it
 * (POSIX permissions `rw-------`, or on Windows an access list with only its owner). The key is stored as plain text:
 * the operating system's account protection is what guards it, as for the configuration files of most developer tools.
 */
class FileAssistantSettingsStore(
    private val file: Path,
) : AssistantSettingsStore {
    override fun load(): AssistantSettings {
        if (!file.exists()) return AssistantSettings.NONE
        val properties = readable() ?: return AssistantSettings.NONE
        val provider =
            AssistantProvider.entries.firstOrNull { it.name == properties.getProperty(PROVIDER) }
                ?: return AssistantSettings.NONE
        return AssistantSettings(
            provider = provider,
            baseUrl = properties.getProperty(BASE_URL, ""),
            model = properties.getProperty(MODEL, ""),
            apiKey = properties.getProperty(API_KEY, ""),
        )
    }

    /** The file's properties, or null if it is damaged: the assistant is optional, and the application is not. */
    private fun readable(): Properties? =
        try {
            Properties().apply { load(StringReader(decoder().decode(ByteBuffer.wrap(file.readBytes())).toString())) }
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: CharacterCodingException) {
            null
        }

    private fun decoder() = Charsets.UTF_8.newDecoder()

    override fun save(settings: AssistantSettings) {
        val folder = file.toAbsolutePath().parent.createDirectories()
        val properties =
            Properties().apply {
                setProperty(PROVIDER, settings.provider.name)
                setProperty(BASE_URL, settings.baseUrl)
                setProperty(MODEL, settings.model)
                setProperty(API_KEY, settings.apiKey)
            }
        // Written to a private file first, then moved into place, so that the key is never readable by others.
        val draft = Files.createTempFile(folder, ".assistant", ".tmp")
        try {
            restrictToOwner(draft)
            draft.writer(Charsets.UTF_8).use { properties.store(it, COMMENT) }
            Files.move(draft, file, REPLACE_EXISTING, ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(draft)
        }
    }

    private fun restrictToOwner(path: Path) {
        val posix = Files.getFileAttributeView(path, PosixFileAttributeView::class.java)
        if (posix != null) {
            posix.setPermissions(setOf(OWNER_READ, OWNER_WRITE))
            return
        }
        val acl = Files.getFileAttributeView(path, AclFileAttributeView::class.java) ?: return
        acl.acl =
            listOf(
                AclEntry
                    .newBuilder()
                    .setType(AclEntryType.ALLOW)
                    .setPrincipal(acl.owner)
                    .setPermissions(AclEntryPermission.entries.toSet())
                    .build(),
            )
    }

    private companion object {
        const val PROVIDER = "provider"
        const val BASE_URL = "baseUrl"
        const val MODEL = "model"
        const val API_KEY = "apiKey"
        const val COMMENT = "SEPA Ledger assistant settings. It may hold an API key: keep this file private."
    }
}
