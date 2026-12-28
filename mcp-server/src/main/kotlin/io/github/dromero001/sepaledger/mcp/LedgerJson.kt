package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.AccountOverview
import io.github.dromero001.sepaledger.application.AccountStatement
import io.github.dromero001.sepaledger.application.StatementLine
import io.github.dromero001.sepaledger.application.TransferOverview
import io.github.dromero001.sepaledger.application.TransferWithEntries
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import io.github.dromero001.sepaledger.domain.ledger.JournalEntry
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// How the ledger looks in the tools' answers. Amounts are decimal text with their currency, never JSON numbers, which
// many clients read as floating point; IBANs are in their electronic form, without spaces.

internal fun Money.toJson(): JsonObject =
    buildJsonObject {
        put("amount", amount.toPlainString())
        put("currency", currency.currencyCode)
    }

internal fun JsonObjectBuilder.putAddress(address: PostalAddress?) {
    if (address == null) return
    putJsonObject("address") {
        address.streetName?.let { put("street_name", it) }
        address.buildingNumber?.let { put("building_number", it) }
        address.postCode?.let { put("post_code", it) }
        put("town_name", address.townName)
        put("country", address.country)
    }
}

internal fun AccountOverview.toJson(): JsonObject =
    buildJsonObject {
        put("id", account.id.toString())
        put("name", account.name.value)
        put("iban", account.iban.value)
        put("bic", account.bic.value)
        putAddress(account.address)
        put("balance", balance.toJson())
    }

internal fun Counterparty.toJson(): JsonObject =
    buildJsonObject {
        put("id", id.toString())
        put("name", name.value)
        put("iban", iban.value)
        bic?.let { put("bic", it.value) }
        putAddress(address)
    }

/** One page of a statement: [limit] lines from [offset], and where the next page starts if there is one. */
internal fun AccountStatement.toJson(
    offset: Int,
    limit: Int,
): JsonObject =
    buildJsonObject {
        putJsonObject("account") {
            put("id", account.id.toString())
            put("name", account.name.value)
            put("iban", account.iban.value)
        }
        put("closing_balance", closingBalance.toJson())
        put("total_lines", lines.size)
        put("offset", offset)
        val page = lines.drop(offset).take(limit)
        putJsonArray("lines") { page.forEach { add(it.toJson()) } }
        if (offset + page.size < lines.size) put("next_offset", offset + page.size)
    }

private fun StatementLine.toJson(): JsonObject =
    buildJsonObject {
        put("entry_id", entryId.toString())
        put("booked_at", bookedAt.toString())
        put("description", description)
        put("amount", amount.toJson())
        put("running_balance", runningBalance.toJson())
        transferId?.let { put("transfer_id", it.toString()) }
    }

/** A transfer as the lists show it; [withKey] adds the idempotency key it was created with. */
internal fun TransferOverview.toJson(withKey: Boolean = false): JsonObject =
    buildJsonObject {
        val details = transfer.details
        put("id", transfer.id.toString())
        put("status", transfer.status.name)
        put("amount", details.amount.toJson())
        putJsonObject("debtor") {
            put("id", debtor.id.toString())
            put("name", debtor.name.value)
            put("iban", debtor.iban.value)
        }
        putJsonObject("creditor") {
            put("id", creditor.id.toString())
            put("name", creditor.name.value)
            put("iban", creditor.iban.value)
        }
        put("end_to_end_id", details.endToEndId.value)
        details.remittanceInformation?.let { put("remittance_information", it.value) }
        put("requested_execution_date", details.requestedExecutionDate.toString())
        put("created_at", transfer.createdAt.toString())
        transfer.messageId?.let { put("message_id", it.toString()) }
        transfer.rejectReason?.let { put("reject_reason", it.toJson()) }
        transfer.returnReason?.let { put("return_reason", it.toJson()) }
        if (withKey) put("idempotency_key", transfer.idempotencyKey.value)
    }

internal fun RejectReason.toJson(): JsonObject =
    buildJsonObject {
        put("code", code)
        put("description", description)
    }

internal fun TransferWithEntries.toJson(): JsonObject =
    buildJsonObject {
        put("transfer", overview.toJson(withKey = true))
        putJsonArray("journal_entries") { entries.forEach { add(it.toJson()) } }
    }

private fun JournalEntry.toJson(): JsonObject =
    buildJsonObject {
        put("id", id.toString())
        put("booked_at", bookedAt.toString())
        put("description", description)
        reverses?.let { put("reverses", it.toString()) }
        putJsonArray("postings") {
            postings.forEach { posting ->
                add(
                    buildJsonObject {
                        put("account", posting.account.label())
                        put("amount", posting.amount.toJson())
                    },
                )
            }
        }
    }

private fun LedgerAccount.label(): String =
    when (this) {
        is LedgerAccount.Own -> "own account $accountId"
        is LedgerAccount.Internal -> name
    }
