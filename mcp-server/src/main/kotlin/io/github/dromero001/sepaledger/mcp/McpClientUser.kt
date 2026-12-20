package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.port.CurrentUser

/**
 * Who runs the commands of an MCP session, as the audit log records it: the operating system's user, through the MCP
 * client they connected (for example "david via MCP client Claude Code 2.1.0"). The client's name and version are
 * what it said when it connected; since the client chooses them, they are kept as plain text of a bounded length.
 */
class McpClientUser(
    private val osUser: CurrentUser,
) : CurrentUser {
    @Volatile
    private var client: () -> String? = { null }

    /** Where the name and version of the connected client can be read, once it has introduced itself. */
    fun identifiedBy(client: () -> String?) {
        this.client = client
    }

    override fun name(): String = "${osUser.name()} via MCP client ${client()?.let(::plainText) ?: UNIDENTIFIED}"

    private fun plainText(text: String): String =
        text
            .filterNot { Character.getType(it) == Character.FORMAT.toInt() }
            .map { if (it.isISOControl()) ' ' else it }
            .joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(MAX_LENGTH)
            .ifEmpty { UNIDENTIFIED }

    private companion object {
        const val MAX_LENGTH = 60
        const val UNIDENTIFIED = "(unidentified)"
    }
}
