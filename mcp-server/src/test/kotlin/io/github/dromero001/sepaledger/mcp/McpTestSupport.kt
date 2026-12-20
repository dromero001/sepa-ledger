package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** The services the MCP server gets, over the in-memory application of the tests. */
fun TestApplication.mcpServices() =
    McpServices(
        listAccounts = listAccounts,
        accountStatement = accountStatement,
        listCounterparties = listCounterparties,
        listTransfers = listTransfers,
        findTransfer = findTransfer,
        listBankStatements = listBankStatements,
        reconcileBankStatement = reconcileBankStatement,
        createTransfer = createTransfer,
        clock = clock,
    )

/** Calls the tool [name] of the server over [app] with arguments written as JSON. */
fun TestApplication.callTool(
    name: String,
    arguments: String = "{}",
): Outcome<DomainError, JsonObject> =
    LedgerTools(mcpServices())
        .all
        .single { it.name == name }
        .call(Json.parseToJsonElement(arguments).jsonObject)
