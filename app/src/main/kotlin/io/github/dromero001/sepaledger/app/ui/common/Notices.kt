package io.github.dromero001.sepaledger.app.ui.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/** A message for the user: what a command did, or why it could not. */
data class Notice(
    val text: String,
    val isError: Boolean,
    val id: Long,
)

/** The message bar shared by every screen; a new message replaces the previous one. */
class Notices {
    private val ids = AtomicLong()
    private val notice = MutableStateFlow<Notice?>(null)

    val current: StateFlow<Notice?> = notice.asStateFlow()

    fun info(text: String) {
        notice.value = Notice(text, isError = false, id = ids.incrementAndGet())
    }

    fun error(text: String) {
        notice.value = Notice(text, isError = true, id = ids.incrementAndGet())
    }

    fun dismiss() {
        notice.value = null
    }
}
