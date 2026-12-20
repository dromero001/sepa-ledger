package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.domain.map
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.mcp.LedgerTools.Companion.UNTRUSTED
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonArray

/** The tools that read our own accounts, their statements and the counterparties. */
internal class AccountTools(
    private val services: McpServices,
) {
    val all: List<LedgerTool> = listOf(listAccounts(), listCounterparties(), accountStatement())

    private fun listAccounts() =
        LedgerTool(
            name = "list_accounts",
            title = "List own accounts",
            description =
                "Lists our own bank accounts (the debtors of our transfers) with their balances, in the order they " +
                    "were opened. A balance already excludes the funds reserved for transfers in flight. $UNTRUSTED",
            parameters = emptyList(),
        ) {
            success(
                buildJsonObject {
                    putJsonArray("accounts") { services.listAccounts.execute().forEach { add(it.toJson()) } }
                },
            )
        }

    private fun listCounterparties() =
        LedgerTool(
            name = "list_counterparties",
            title = "List counterparties",
            description =
                "Lists the counterparties, the parties our transfers can pay (as their creditor), in the order " +
                    "they were added. A draft transfer can only pay one of them. $UNTRUSTED",
            parameters = emptyList(),
        ) {
            success(
                buildJsonObject {
                    putJsonArray("counterparties") {
                        services.listCounterparties.execute().forEach { add(it.toJson()) }
                    }
                },
            )
        }

    private fun accountStatement() =
        LedgerTool(
            name = "get_account_statement",
            title = "Account statement",
            description =
                "The statement of one own account: the journal entries that moved its money, oldest first, each " +
                    "with the amount (positive in, negative out) and the running balance after it. Paged: pass " +
                    "next_offset as offset to read the following page. $UNTRUSTED",
            parameters =
                listOf(
                    Parameter("account_id", ParameterType.TEXT, "The id of an own account, from list_accounts", true),
                    Parameter("offset", ParameterType.INTEGER, "The first line to return, from 0 (default 0)"),
                    Parameter("limit", ParameterType.INTEGER, "How many lines to return, 1 to 200 (default 50)"),
                ),
        ) {
            val accountId = parsed("account_id", ::accountId)
            val offset = integer("offset", default = 0, range = 0..Int.MAX_VALUE)
            val limit = integer("limit", default = DEFAULT_PAGE, range = 1..MAX_PAGE)
            services.accountStatement.execute(accountId).map { it.toJson(offset, limit) }
        }

    private companion object {
        const val DEFAULT_PAGE = 50
        const val MAX_PAGE = 200
    }
}
