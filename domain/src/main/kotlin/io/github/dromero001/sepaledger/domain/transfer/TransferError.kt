package io.github.dromero001.sepaledger.domain.transfer

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.money.Money
import java.time.LocalDate
import java.util.Currency

sealed interface TransferError : DomainError {
    data object AmountNotPositive : TransferError {
        override val message = "The amount of a transfer must be greater than zero"
    }

    data class AmountAboveSepaMaximum(
        val maximum: Money,
    ) : TransferError {
        override val message = "A SEPA credit transfer cannot exceed $maximum"
    }

    data class CurrencyNotSupported(
        val currency: Currency,
    ) : TransferError {
        override val message = "SEPA credit transfers are in EUR, not ${currency.currencyCode}"
    }

    data class ExecutionDateInPast(
        val requested: LocalDate,
        val today: LocalDate,
    ) : TransferError {
        override val message = "The execution date $requested is in the past (today is $today)"
    }

    data class IllegalTransition(
        val from: TransferStatus,
        val to: TransferStatus,
    ) : TransferError {
        override val message = "A $from transfer cannot become $to"
    }
}
