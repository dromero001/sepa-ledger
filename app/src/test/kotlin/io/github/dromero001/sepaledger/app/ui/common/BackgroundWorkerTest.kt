package io.github.dromero001.sepaledger.app.ui.common

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class BackgroundWorkerTest {
    @Test
    fun `runs the tasks off the calling thread, one after the other in order`() {
        val worker = BackgroundWorker()
        val done = CountDownLatch(3)
        val order = mutableListOf<Int>()
        val threads = mutableSetOf<Thread>()

        (1..3).forEach { n ->
            worker.run {
                synchronized(order) {
                    order += n
                    threads += Thread.currentThread()
                }
                done.countDown()
            }
        }

        done.await(5, TimeUnit.SECONDS) shouldBe true
        order shouldBe listOf(1, 2, 3)
        threads.single() shouldNotBe Thread.currentThread()
        threads.single().name shouldBe "sepa-ledger-worker"
    }
}
