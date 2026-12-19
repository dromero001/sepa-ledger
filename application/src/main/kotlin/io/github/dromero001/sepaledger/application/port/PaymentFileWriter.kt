package io.github.dromero001.sepaledger.application.port

import io.github.dromero001.sepaledger.application.PaymentDocument
import java.nio.file.Path

/**
 * Writes payment files for the bank. Implementations never overwrite a different file and never leave a partial file
 * behind; writing the same document to the same place again is harmless.
 */
interface PaymentFileWriter {
    fun write(
        document: PaymentDocument,
        destination: Path,
    ): Result

    enum class Result {
        WRITTEN,

        /** The destination already holds exactly this document. */
        ALREADY_WRITTEN,

        /** The destination holds a different file, which was left untouched. */
        DESTINATION_TAKEN,
    }
}
