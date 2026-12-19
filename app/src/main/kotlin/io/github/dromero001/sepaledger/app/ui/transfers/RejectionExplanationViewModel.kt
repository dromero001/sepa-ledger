package io.github.dromero001.sepaledger.app.ui.transfers

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.app.ui.common.Notices
import io.github.dromero001.sepaledger.app.ui.common.ViewModel
import io.github.dromero001.sepaledger.app.ui.common.Worker
import io.github.dromero001.sepaledger.application.ExplainRejection
import io.github.dromero001.sepaledger.application.RejectionExplanation
import io.github.dromero001.sepaledger.application.RejectionGuide
import io.github.dromero001.sepaledger.application.TransferOverview
import io.github.dromero001.sepaledger.domain.Outcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The explanation of a rejected transfer: the built-in one, always there, and the assistant's, once asked for. The
 * assistant only explains; it changes nothing.
 */
data class RejectionExplanationState(
    val overview: TransferOverview,
    val guide: RejectionExplanation,
    /** Whether an assistant is configured, so that it can be asked. */
    val assistantAvailable: Boolean,
    val asking: Boolean = false,
    val assistantAnswer: String? = null,
    val assistantError: String? = null,
)

/** The explanation dialog of the transfers screen. */
class RejectionExplanationViewModel(
    private val services: LedgerServices,
    worker: Worker,
    notices: Notices,
) : ViewModel(worker, notices) {
    private val mutableState = MutableStateFlow<RejectionExplanationState?>(null)

    /** The explanation shown, or null when there is none. */
    val state: StateFlow<RejectionExplanationState?> = mutableState.asStateFlow()

    /** Shows the built-in explanation of a rejected transfer at once; the assistant is asked only on request. */
    fun explain(overview: TransferOverview) {
        val reason = overview.transfer.rejectReason ?: return
        perform {
            val available = services.assistantSettings.load().isConfigured
            mutableState.value = RejectionExplanationState(overview, RejectionGuide.explain(reason), available)
        }
    }

    /** Asks the assistant; its answer, or the reason it gave none, is shown in the explanation. */
    fun askAssistant() {
        val explanation = mutableState.value ?: return
        mutableState.update { it?.copy(asking = true, assistantAnswer = null, assistantError = null) }
        perform {
            val outcome = services.explainRejection.execute(ExplainRejection(explanation.overview.transfer.id))
            mutableState.update { shown ->
                when (outcome) {
                    is Outcome.Success -> shown?.copy(asking = false, assistantAnswer = outcome.value)
                    is Outcome.Failure -> shown?.copy(asking = false, assistantError = outcome.error.message)
                }
            }
        }
    }

    fun close() {
        mutableState.value = null
    }
}
