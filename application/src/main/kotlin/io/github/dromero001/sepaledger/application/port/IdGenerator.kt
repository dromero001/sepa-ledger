package io.github.dromero001.sepaledger.application.port

import io.github.dromero001.sepaledger.domain.transfer.MessageId
import java.util.UUID

/** Produces new identifiers; injected so that tests can predict them. */
interface IdGenerator {
    fun newId(): UUID

    /** A new pain.001 message id, unique across every file ever exported. */
    fun newMessageId(): MessageId
}
