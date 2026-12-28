package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.BankStatementOverview
import io.github.dromero001.sepaledger.application.BankStatementReconciliation
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.map
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntry
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.mcp.LedgerTools.Companion.UNTRUSTED
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The tools that read imported camt.053 bank statements and what reconciliation proposes for them. They only read:
 * importing is done, and every match is settled, by a person in the desktop application (ADR 13).
 */
internal class BankStatementTools(
    private val services: McpServices,
) {
    val all: List<LedgerTool> = listOf(listBankStatements(), reconcileBankStatement())

    private fun listBankStatements() =
        LedgerTool(
            name = "list_bank_statements",
            title = "List bank statements",
            description =
                "Lists the camt.053 bank statements imported in the desktop application, newest first, with the " +
                    "account each one reports on. $UNTRUSTED",
            parameters = emptyList(),
        ) {
            success(
                buildJsonObject {
                    putJsonArray("bank_statements") {
                        services.listBankStatements.execute().forEach { add(it.toJson()) }
                    }
                },
            )
        }

    private fun reconcileBankStatement() =
        LedgerTool(
            name = "reconcile_bank_statement",
            title = "Reconcile a bank statement",
            description =
                "Shows what reconciliation proposes for each entry of an imported bank statement: MATCH (it agrees " +
                    "with a sent transfer, which a person can settle in the desktop application), ALREADY_SETTLED, " +
                    "RETURN (the bank gives back a settled transfer, which a person can record), ALREADY_RETURNED, " +
                    "MISMATCH (a transfer has its end-to-end id but disagrees; each difference is named) or " +
                    "UNMATCHED (with the reason). It settles nothing and changes nothing. $UNTRUSTED",
            parameters =
                listOf(
                    Parameter("account_id", ParameterType.TEXT, "The id of the statement's account", true),
                    Parameter("statement_id", ParameterType.TEXT, "The statement id, from list_bank_statements", true),
                ),
        ) {
            services.reconcileBankStatement
                .execute(parsed("account_id", ::accountId), parsed("statement_id", BankStatementId::parse))
                .map { it.toJson() }
        }
}

private fun BankStatementOverview.toJson(): JsonObject =
    buildJsonObject {
        putAccount(account)
        put("statement_id", statement.statementId.value)
        put("message_id", statement.messageId)
        put("created_at", statement.createdAt.toString())
        put("imported_at", statement.importedAt.toString())
        put("file_name", statement.fileName)
        put("number_of_entries", statement.numberOfEntries)
    }

private fun BankStatementReconciliation.toJson(): JsonObject =
    buildJsonObject {
        put("statement_id", statement.statementId.value)
        putAccount(account)
        putJsonArray("proposals") { proposals.forEach { add(it.toJson()) } }
    }

private fun JsonObjectBuilder.putAccount(account: OwnAccount) {
    putJsonObject("account") {
        put("id", account.id.toString())
        put("name", account.name.value)
        put("iban", account.iban.value)
    }
}

private fun ReconciliationProposal.toJson(): JsonObject =
    buildJsonObject {
        when (val proposal = this@toJson) {
            is ReconciliationProposal.Match -> {
                put("proposal", "MATCH")
                put("transfer_id", proposal.transfer.id.toString())
                put("explanation", "A person can settle this transfer in the SEPA Ledger desktop application")
            }

            is ReconciliationProposal.AlreadySettled -> {
                put("proposal", "ALREADY_SETTLED")
                put("transfer_id", proposal.transfer.id.toString())
                put("explanation", "The transfer is already settled")
            }

            is ReconciliationProposal.ReturnToRecord -> {
                put("proposal", "RETURN")
                put("transfer_id", proposal.transfer.id.toString())
                proposal.reason?.let { put("reason", it.toJson()) }
                put("explanation", "A person can record this return in the SEPA Ledger desktop application")
            }

            is ReconciliationProposal.AlreadyReturned -> {
                put("proposal", "ALREADY_RETURNED")
                put("transfer_id", proposal.transfer.id.toString())
                put("explanation", "The return of the transfer is already recorded")
            }

            is ReconciliationProposal.Mismatch -> {
                put("proposal", "MISMATCH")
                put("transfer_id", proposal.transfer.id.toString())
                putJsonArray("differences") { proposal.differences.forEach { add(it.description) } }
                put("explanation", "A person must look at this entry: it disagrees with the transfer")
            }

            is ReconciliationProposal.Unmatched -> {
                put("proposal", "UNMATCHED")
                put("explanation", proposal.reason.description)
            }
        }
        put("entry", entry.toJson())
    }

private fun BankEntry.toJson(): JsonObject =
    buildJsonObject {
        reference?.let { put("reference", it) }
        put("direction", direction.name)
        put("amount", amount.toJson())
        put("booked", booked)
        if (reversal) put("reversal", true)
        bookingDate?.let { put("booking_date", it.toString()) }
        endToEndId?.let { put("end_to_end_id", it) }
        creditorAccount?.let { put("creditor_account", it) }
        creditorName?.let { put("creditor_name", it) }
        remittanceInformation?.let { put("remittance_information", it) }
    }
