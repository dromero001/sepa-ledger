package io.github.dromero001.sepaledger.app.wiring

import io.github.dromero001.sepaledger.application.port.IdGenerator
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import java.security.SecureRandom
import java.time.Clock
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.HexFormat
import java.util.UUID

/**
 * Random identifiers: UUIDs for the records, and pain.001 message ids made of the creation time (UTC) and 48 random
 * bits, such as `SL-20261219093015-3FA92C01B7DE`, which a person can read and which never repeat in practice.
 */
class RandomIdGenerator(
    private val clock: Clock,
) : IdGenerator {
    private val random = SecureRandom()
    private val timestamp = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC)

    override fun newId(): UUID = UUID.randomUUID()

    override fun newMessageId(): MessageId {
        val suffix = ByteArray(RANDOM_BYTES).also(random::nextBytes)
        val text = "SL-${timestamp.format(clock.instant())}-${HexFormat.of().withUpperCase().formatHex(suffix)}"
        return MessageId.parse(text).getOrElse { error("Generated an invalid message id $text: ${it.message}") }
    }

    private companion object {
        const val RANDOM_BYTES = 6
    }
}
