package io.github.dromero001.sepaledger.app.ui.common

import java.util.concurrent.Executors

/** Where the view models run the use cases: one background thread in the application, the caller's in tests. */
fun interface Worker {
    fun run(task: () -> Unit)

    companion object {
        /** Runs each task at once on the calling thread, for tests and screenshots. */
        val Immediate = Worker { task -> task() }
    }
}

/**
 * A single background thread: the window never waits for the database, and the commands run in the order the user
 * gave them, so a list refreshed after a command always shows its result.
 */
class BackgroundWorker : Worker {
    private val executor =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "sepa-ledger-worker").apply { isDaemon = true }
        }

    override fun run(task: () -> Unit) = executor.execute(task)
}
