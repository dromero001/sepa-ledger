package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.FixedCurrentUser
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class McpClientUserTest {
    private val actor = McpClientUser(FixedCurrentUser("david"))

    @Test
    fun `is the operating system's user through the MCP client that introduced itself`() {
        actor.identifiedBy { "Claude Code 2.1.0" }

        actor.name() shouldBe "david via MCP client Claude Code 2.1.0"
    }

    @Test
    fun `says so when the client has not introduced itself`() {
        actor.name() shouldBe "david via MCP client (unidentified)"

        actor.identifiedBy { null }

        actor.name() shouldBe "david via MCP client (unidentified)"
    }

    @Test
    fun `keeps the client's name as plain text of a bounded length, since the client chooses it`() {
        actor.identifiedBy { "Evil\nclient‮\u0007 " + "x".repeat(200) }

        actor.name() shouldBe "david via MCP client Evil client " + "x".repeat(48)
    }
}
