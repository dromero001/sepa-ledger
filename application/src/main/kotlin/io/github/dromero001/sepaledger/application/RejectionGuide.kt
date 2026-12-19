package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.BANK_IDENTIFIER_INCORRECT
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.BLOCKED_ACCOUNT
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.CLOSED_ACCOUNT_NUMBER
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.CREDITOR_BANK_NOT_REGISTERED
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.DEBTOR_BANK_NOT_REGISTERED
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.DUPLICATION
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.END_CUSTOMER_DECEASED
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.INCORRECT_ACCOUNT_NUMBER
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.INSUFFICIENT_FUNDS
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.INVALID_BANK_OPERATION_CODE
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.INVALID_CUT_OFF_TIME
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.INVALID_FILE_FORMAT
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.MISSING_CREDITOR_ADDRESS
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.MISSING_CREDITOR_NAME_OR_ADDRESS
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.MISSING_DEBTOR_ACCOUNT_OR_IDENTIFICATION
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.MISSING_DEBTOR_NAME_OR_ADDRESS
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.NOT_SPECIFIED_REASON_AGENT_GENERATED
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.NOT_SPECIFIED_REASON_CUSTOMER_GENERATED
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.REGULATORY_REASON
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.TRANSACTION_FORBIDDEN

/** What a reject reason means for the user, in plain words, and what they can do about it. */
data class RejectionExplanation(
    val meaning: String,
    val nextStep: String,
)

/**
 * The built-in explanations of the reject reasons. They need no assistant, so the explanation of a rejection is
 * always available; the assistant, when one is configured, only adds an explanation tailored to the transfer.
 */
object RejectionGuide {
    fun explain(reason: RejectReason): RejectionExplanation = explanations.getValue(reason)

    private val explanations: Map<RejectReason, RejectionExplanation> =
        mapOf(
            INCORRECT_ACCOUNT_NUMBER to
                RejectionExplanation(
                    "The counterparty's bank does not recognise the IBAN: it is valid in form, but no account has it.",
                    "Check the IBAN with the counterparty, correct the counterparty and create a new transfer.",
                ),
            CLOSED_ACCOUNT_NUMBER to
                RejectionExplanation(
                    "The counterparty's bank says the account with this IBAN has been closed.",
                    "Ask the counterparty for their new account details, update the counterparty and create a new " +
                        "transfer.",
                ),
            BLOCKED_ACCOUNT to
                RejectionExplanation(
                    "The counterparty's account exists but is blocked, for example by a court order or by its bank.",
                    "Contact the counterparty and wait until they confirm the account can receive payments again.",
                ),
            TRANSACTION_FORBIDDEN to
                RejectionExplanation(
                    "The counterparty's account cannot receive this kind of payment, such as a savings account.",
                    "Ask the counterparty for an ordinary current account and pay to that one.",
                ),
            INVALID_BANK_OPERATION_CODE to
                RejectionExplanation(
                    "A bank found the operation code of the payment message incorrect.",
                    "Contact your bank with the message id: the payment file may need a different service level.",
                ),
            INSUFFICIENT_FUNDS to
                RejectionExplanation(
                    "Your bank found the debtor account short of funds when it executed the batch.",
                    "Check the account's balance with your bank, then create the transfer again.",
                ),
            DUPLICATION to
                RejectionExplanation(
                    "A bank considered the transfer a duplicate of one it had already received.",
                    "Check whether the counterparty was already paid before creating the transfer again.",
                ),
            MISSING_CREDITOR_ADDRESS to
                RejectionExplanation(
                    "The counterparty's postal address is missing or incomplete, and the payment needs it.",
                    "Add the counterparty's full postal address and create a new transfer.",
                ),
            CREDITOR_BANK_NOT_REGISTERED to
                RejectionExplanation(
                    "The counterparty's bank cannot be reached through the clearing system with this BIC.",
                    "Check the BIC with the counterparty; within SEPA you can leave the BIC out and rely on the IBAN.",
                ),
            DEBTOR_BANK_NOT_REGISTERED to
                RejectionExplanation(
                    "Your own bank's BIC is not registered in the clearing system used for the batch.",
                    "Check the BIC of the debtor account with your bank.",
                ),
            INVALID_FILE_FORMAT to
                RejectionExplanation(
                    "Your bank could not process the payment file.",
                    "Send your bank the message id; it can deliver the same stored message again once agreed.",
                ),
            END_CUSTOMER_DECEASED to
                RejectionExplanation(
                    "The counterparty's bank reports that the account holder has died.",
                    "Do not pay again until you know who is entitled to receive the money.",
                ),
            NOT_SPECIFIED_REASON_CUSTOMER_GENERATED to
                RejectionExplanation(
                    "The counterparty refused the payment without giving a reason.",
                    "Ask the counterparty why before paying again.",
                ),
            NOT_SPECIFIED_REASON_AGENT_GENERATED to
                RejectionExplanation(
                    "A bank refused the payment without giving a reason.",
                    "Ask your bank for the reason, quoting the end-to-end id.",
                ),
            BANK_IDENTIFIER_INCORRECT to
                RejectionExplanation(
                    "The BIC of the counterparty's bank is incorrect.",
                    "Correct or remove the counterparty's BIC (within SEPA the IBAN is enough) and pay again.",
                ),
            MISSING_DEBTOR_ACCOUNT_OR_IDENTIFICATION to
                RejectionExplanation(
                    "A regulatory check found the debtor's account or identification missing.",
                    "Check the debtor account's details with your bank.",
                ),
            MISSING_DEBTOR_NAME_OR_ADDRESS to
                RejectionExplanation(
                    "A regulatory check found the debtor's name or postal address missing.",
                    "Add the debtor account holder's postal address and create a new transfer.",
                ),
            MISSING_CREDITOR_NAME_OR_ADDRESS to
                RejectionExplanation(
                    "A regulatory check found the counterparty's name or postal address missing.",
                    "Complete the counterparty's name and postal address and create a new transfer.",
                ),
            REGULATORY_REASON to
                RejectionExplanation(
                    "The payment was stopped for a regulatory reason, such as a sanctions check.",
                    "Contact your bank's compliance team; do not try to pay again by another route.",
                ),
            INVALID_CUT_OFF_TIME to
                RejectionExplanation(
                    "The bank received the payment after its cut-off time for the requested date.",
                    "Create the transfer again with a later execution date.",
                ),
        )
}
