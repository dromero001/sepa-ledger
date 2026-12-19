package io.github.dromero001.sepaledger.application.port

/** Who is running the commands, as recorded in the audit log. */
fun interface CurrentUser {
    fun name(): String
}
