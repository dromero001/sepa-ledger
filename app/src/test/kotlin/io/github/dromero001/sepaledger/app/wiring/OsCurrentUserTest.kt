package io.github.dromero001.sepaledger.app.wiring

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class OsCurrentUserTest {
    @Test
    fun `is the user logged in to the operating system`() {
        OsCurrentUser { "ana" }.name() shouldBe "ana"
    }

    @Test
    fun `says unknown when the operating system does not tell`() {
        OsCurrentUser { null }.name() shouldBe "unknown"
        OsCurrentUser { " " }.name() shouldBe "unknown"
    }
}
