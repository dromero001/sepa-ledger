package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.RejectionGuide
import io.github.dromero001.sepaledger.application.TransferNotRejected
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.map
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.github.dromero001.sepaledger.mcp.LedgerTools.Companion.UNTRUSTED
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** The tools that read transfers and explain their rejections. */
internal class TransferTools(
    private val services: McpServices,
) {
    val all: List<LedgerTool> = listOf(listTransfers(), getTransfer(), explainRejection())

    private fun listTransfers() =
        LedgerTool(
            name = "list_transfers",
            title = "List transfers",
            description =
                "Lists the outgoing SEPA credit transfers, newest first, optionally only those in one status: " +
                    "DRAFT (created, no money moved), SUBMITTED (funds reserved), SENT (exported to the bank in a " +
                    "pain.001 message), SETTLED (executed), REJECTED (refused by a bank, funds back in the account), " +
                    "DISCARDED (a draft given up) or RETURNED (sent back by the bank after settling). $UNTRUSTED",
            parameters =
                listOf(
                    Parameter(
                        "status",
                        ParameterType.TEXT,
                        "Only the transfers in this status (default: all)",
                        choices = TransferStatus.entries.map { it.name },
                    ),
                ),
        ) {
            val statuses = optionalParsed("status", ::transferStatus)?.let(::setOf) ?: TransferStatus.entries.toSet()
            success(
                buildJsonObject {
                    putJsonArray("transfers") { services.listTransfers.execute(statuses).forEach { add(it.toJson()) } }
                },
            )
        }

    private fun getTransfer() =
        LedgerTool(
            name = "get_transfer",
            title = "Transfer details",
            description =
                "Shows one transfer: its status, parties, references, idempotency key, the message id it was sent " +
                    "in, its reject or return reason, and the journal entries it booked (the reservation, the " +
                    "settlement, the reversal of a rejection or the return). $UNTRUSTED",
            parameters = listOf(transferIdParameter),
        ) {
            services.findTransfer.execute(parsed("transfer_id", ::transferId)).map { it.toJson() }
        }

    private fun explainRejection() =
        LedgerTool(
            name = "explain_rejection",
            title = "Explain a rejection",
            description =
                "Explains why a bank rejected a transfer: what its ISO 20022 reason code means in plain words, and " +
                    "the next step the user can take. The explanation is the application's built-in guide; no " +
                    "language model is asked and nothing is changed.",
            parameters = listOf(transferIdParameter),
        ) {
            explanationOf(parsed("transfer_id", ::transferId))
        }

    private fun explanationOf(id: TransferId): Outcome<DomainError, JsonObject> {
        val transfer =
            services.findTransfer
                .execute(id)
                .getOrElse { return failure(it) }
                .overview.transfer
        val reason = transfer.rejectReason ?: return failure(TransferNotRejected(id, transfer.status))
        val explanation = RejectionGuide.explain(reason)
        return success(
            buildJsonObject {
                put("transfer_id", id.toString())
                put("reason", reason.toJson())
                put("meaning", explanation.meaning)
                put("next_step", explanation.nextStep)
            },
        )
    }

    private companion object {
        val transferIdParameter =
            Parameter("transfer_id", ParameterType.TEXT, "The id of a transfer, from list_transfers", true)
    }
}
