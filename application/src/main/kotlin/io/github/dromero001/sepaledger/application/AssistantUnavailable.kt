package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.ModelError

/** The assistant gave no usable answer; [cause] says why. For the user it is an ordinary error, never a crash. */
data class AssistantUnavailable(
    val cause: ModelError,
) : ExplainRejectionError,
    SuggestTransferError {
    override val message = cause.message
    override val auditMessage = cause.auditMessage
}
