package io.github.dromero001.sepaledger.app.wiring

import io.github.dromero001.sepaledger.application.port.CurrentUser

/** The user logged in to the operating system, who is the one the audit log records. */
class OsCurrentUser(
    private val userName: () -> String? = { System.getProperty("user.name") },
) : CurrentUser {
    override fun name(): String = userName()?.takeIf { it.isNotBlank() } ?: "unknown"
}
