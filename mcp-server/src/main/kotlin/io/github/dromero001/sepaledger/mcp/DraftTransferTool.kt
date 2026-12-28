package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.CreateTransfer
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The only tool that records anything: it creates a draft transfer through the same audited use case as the desktop
 * application's form. A draft reserves no funds; submitting it is left to a person in the desktop application.
 */
internal class DraftTransferTool(
    private val services: McpServices,
) {
    fun tool() =
        LedgerTool(
            name = "create_draft_transfer",
            title = "Create a draft transfer",
            description =
                "Creates a SEPA credit transfer in status DRAFT, from one of our own accounts to one of our " +
                    "counterparties. A draft moves no money: a person must review it and submit it in the SEPA " +
                    "Ledger desktop application, the only place where transfers are submitted, exported, settled or " +
                    "rejected. The idempotency key makes retrying safe: the same key with the same details returns " +
                    "the draft already created, and with different details is refused. The command is recorded in " +
                    "the audit log with this MCP client as the actor.",
            parameters = draftParameters,
            changesLedger = true,
        ) {
            val command =
                CreateTransfer(
                    idempotencyKey = parsed("idempotency_key", IdempotencyKey::parse),
                    debtorAccountId = parsed("debtor_account_id", ::accountId),
                    creditorId = parsed("creditor_id", ::counterpartyId),
                    amount = parsed("amount") { Money.parse(it, EUR) },
                    endToEndId = optionalParsed("end_to_end_id", EndToEndId::parse),
                    remittanceInformation = optionalParsed("remittance_information", RemittanceInformation::parse),
                    requestedExecutionDate = optionalParsed("requested_execution_date", ::isoDate),
                )
            draft(command)
        }

    private fun draft(command: CreateTransfer): Outcome<DomainError, JsonObject> {
        val transfer = services.createTransfer.execute(command).getOrElse { return failure(it) }
        val created = services.findTransfer.execute(transfer.id).getOrElse { return failure(it) }
        return success(
            buildJsonObject {
                put("transfer", created.overview.toJson(withKey = true))
                put("note", if (transfer.status == TransferStatus.DRAFT) DRAFT_NOTE else replayNote(transfer.status))
            },
        )
    }

    private fun replayNote(status: TransferStatus) =
        "This key had already created this transfer, which is now $status: nothing was created."

    private companion object {
        const val DRAFT_NOTE =
            "This is a DRAFT: no money has moved. A person must review and submit it in the SEPA Ledger desktop " +
                "application."

        val draftParameters =
            listOf(
                Parameter(
                    "idempotency_key",
                    ParameterType.TEXT,
                    "A key you choose for this request (visible ASCII, up to 100 characters); send the same key " +
                        "when you retry",
                    required = true,
                ),
                Parameter(
                    "debtor_account_id",
                    ParameterType.TEXT,
                    "The own account that pays, from list_accounts",
                    true,
                ),
                Parameter(
                    "creditor_id",
                    ParameterType.TEXT,
                    "The counterparty paid, from list_counterparties",
                    required = true,
                ),
                Parameter(
                    "amount",
                    ParameterType.TEXT,
                    "The amount in euros as decimal text with at most two decimals, such as \"1250.00\"; never a " +
                        "JSON number",
                    required = true,
                ),
                Parameter(
                    "end_to_end_id",
                    ParameterType.TEXT,
                    "The payer's reference passed to the creditor, up to 35 SEPA characters (default NOTPROVIDED)",
                ),
                Parameter(
                    "remittance_information",
                    ParameterType.TEXT,
                    "Free text for the creditor, such as an invoice number, up to 140 SEPA characters",
                ),
                Parameter(
                    "requested_execution_date",
                    ParameterType.TEXT,
                    "The date to execute the transfer, YYYY-MM-DD, today or later (default today)",
                ),
            )
    }
}
