package io.github.dromero001.sepaledger.app.wiring

import io.github.dromero001.sepaledger.application.MutableClock
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import org.junit.jupiter.api.Test
import java.time.Instant

class RandomIdGeneratorTest {
    private val clock = MutableClock(Instant.parse("2026-12-19T09:30:15Z"))
    private val ids = RandomIdGenerator(clock)

    @Test
    fun `makes random UUIDs`() {
        List(1000) { ids.newId() }.toSet() shouldHaveSize 1000
        ids.newId().version() shouldBe 4
    }

    @Test
    fun `makes message ids with the creation time and a random suffix, within the 35 characters of pain_001`() {
        val messageIds = List(1000) { ids.newMessageId().value }

        messageIds.toSet() shouldHaveSize 1000
        messageIds.first() shouldMatch Regex("SL-20261219093015-[0-9A-F]{12}")
    }
}
