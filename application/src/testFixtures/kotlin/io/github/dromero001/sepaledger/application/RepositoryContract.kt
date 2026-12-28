package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.AuditLog
import io.github.dromero001.sepaledger.application.port.AuditRecord
import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.application.port.BankStatementRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.application.port.PaymentMessageRepository
import io.github.dromero001.sepaledger.application.port.ReturnRepository
import io.github.dromero001.sepaledger.application.port.SettlementRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import io.github.dromero001.sepaledger.domain.account.bic
import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.account.partyName
import io.github.dromero001.sepaledger.domain.ledger.JournalEntry
import io.github.dromero001.sepaledger.domain.ledger.JournalEntryId
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.EXTERNAL
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.OPENING_BALANCE_EQUITY
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.SEPA_CLEARING
import io.github.dromero001.sepaledger.domain.ledger.Posting
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferDetails
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * The behaviour every implementation of the repository ports must have. The in-memory adapters and the SQLite
 * adapters both run these tests, so the use-case tests that rely on the in-memory ones also hold for the real ones.
 */
abstract class RepositoryContract {
    protected abstract val transactions: TransactionRunner
    protected abstract val accounts: AccountRepository
    protected abstract val counterparties: CounterpartyRepository
    protected abstract val transfers: TransferRepository
    protected abstract val ledger: LedgerRepository
    protected abstract val auditLog: AuditLog
    protected abstract val paymentMessages: PaymentMessageRepository
    protected abstract val bankStatements: BankStatementRepository
    protected abstract val settlements: SettlementRepository
    protected abstract val returns: ReturnRepository

    private val at = Instant.parse("2026-12-19T10:15:30.123456Z")
    private val debtor =
        OwnAccount(
            id = AccountId(UUID(9, 1)),
            name = partyName("Acme Industrial SL"),
            iban = iban("ES9121000418450200051332"),
            bic = bic("CAIXESBBXXX"),
        )
    private val creditor =
        Counterparty(CounterpartyId(UUID(9, 2)), partyName("Northwind Traders"), iban("DE89370400440532013000"), null)

    private fun <T> tx(block: () -> T): T = transactions.inTransaction(block)

    private fun givenParties() =
        tx {
            accounts.add(debtor)
            counterparties.add(creditor)
        }

    private fun draft(
        n: Long,
        key: String = "key-$n",
        remittance: RemittanceInformation? = RemittanceInformation.parse("Invoice $n").shouldSucceed(),
    ): Transfer =
        Transfer
            .draft(
                id = TransferId(UUID(7, n)),
                idempotencyKey = IdempotencyKey.parse(key).shouldSucceed(),
                details =
                    TransferDetails(
                        debtorAccountId = debtor.id,
                        creditorId = creditor.id,
                        amount = eur("123.45"),
                        endToEndId = EndToEndId.parse("E2E-$n").shouldSucceed(),
                        remittanceInformation = remittance,
                        requestedExecutionDate = LocalDate.parse("2026-12-21"),
                    ),
                createdAt = at,
                today = LocalDate.parse("2026-12-19"),
            ).shouldSucceed()

    private fun move(
        n: Long,
        from: LedgerAccount,
        to: LedgerAccount,
        amount: Money,
        transferId: TransferId? = null,
    ) = JournalEntry.move(JournalEntryId(UUID(5, n)), at, "Entry $n", from, to, amount, transferId).shouldSucceed()

    private val fullAddress =
        PostalAddress
            .of(
                streetName = "Calle Mayor",
                buildingNumber = "1",
                postCode = "28013",
                townName = "Madrid",
                country = "ES",
            ).shouldSucceed()

    @Test
    fun `stores and finds own accounts by id and by IBAN, with or without an address`() {
        val other = debtor.copy(id = AccountId(UUID(9, 3)), iban = iban("NL91ABNA0417164300"), address = fullAddress)
        tx {
            accounts.add(debtor)
            accounts.add(other)
        }

        tx { accounts.findById(debtor.id) } shouldBe debtor
        tx { accounts.findByIban(other.iban) } shouldBe other
        tx { accounts.findAll() } shouldBe listOf(debtor, other)
        tx { accounts.findById(AccountId(UUID(9, 99))) }.shouldBeNull()
        tx { accounts.findByIban(iban("BE68539007547034")) }.shouldBeNull()
    }

    @Test
    fun `stores and finds counterparties, with or without a BIC and an address`() {
        val withBic =
            creditor.copy(
                id = CounterpartyId(UUID(9, 4)),
                iban = iban("BE68539007547034"),
                bic = bic("GEBABEBB"),
                address = PostalAddress.of(townName = "Brussels", country = "BE").shouldSucceed(),
            )
        tx {
            counterparties.add(creditor)
            counterparties.add(withBic)
        }

        tx { counterparties.findById(creditor.id) } shouldBe creditor
        tx { counterparties.findByIban(withBic.iban) } shouldBe withBic
        tx { counterparties.findAll() } shouldBe listOf(creditor, withBic)
        tx { counterparties.findById(CounterpartyId(UUID(9, 99))) }.shouldBeNull()
    }

    @Test
    fun `stores transfers and finds them by id and by idempotency key`() {
        givenParties()
        val first = draft(1)
        val second = draft(2, remittance = null)
        tx {
            transfers.add(first)
            transfers.add(second)
        }

        tx { transfers.findById(first.id) } shouldBe first
        tx { transfers.findByIdempotencyKey(second.idempotencyKey) } shouldBe second
        tx { transfers.findAll() } shouldBe listOf(first, second)
        tx { transfers.findById(TransferId(UUID(7, 99))) }.shouldBeNull()
    }

    @Test
    fun `stores every change of status, with the message id and the reject reason`() {
        givenParties()
        val draft = draft(1)
        tx { transfers.add(draft) }
        val submitted = draft.submit().shouldSucceed()
        val sent = submitted.markSent(MessageId.parse("MSG-1").shouldSucceed()).shouldSucceed()
        val rejected = sent.reject(RejectReason.CLOSED_ACCOUNT_NUMBER).shouldSucceed()

        tx { transfers.update(submitted) }
        tx { transfers.findById(draft.id) } shouldBe submitted
        tx { transfers.update(sent) }
        tx { transfers.findById(draft.id) } shouldBe sent
        tx { transfers.update(rejected) }
        tx { transfers.findById(draft.id) } shouldBe rejected
    }

    @Test
    fun `refuses a second transfer with the same idempotency key`() {
        givenParties()
        tx { transfers.add(draft(1, key = "same")) }

        shouldThrowAny { tx { transfers.add(draft(2, key = "same")) } }
        tx { transfers.findAll() }.size shouldBe 1
    }

    @Test
    fun `appends journal entries and derives balances from their postings`() {
        tx { accounts.add(debtor) }
        val own = LedgerAccount.Own(debtor.id)
        tx {
            ledger.append(move(1, from = OPENING_BALANCE_EQUITY, to = own, eur("1000.00")))
            ledger.append(move(2, from = own, to = SEPA_CLEARING, eur("250.50")))
        }

        tx { ledger.balanceOf(own, EUR) } shouldBe eur("749.50")
        tx { ledger.balanceOf(SEPA_CLEARING, EUR) } shouldBe eur("250.50")
        tx { ledger.balanceOf(OPENING_BALANCE_EQUITY, EUR) } shouldBe eur("-1000.00")
        tx { ledger.balanceOf(EXTERNAL, EUR) } shouldBe Money.zero(EUR)
    }

    @Test
    fun `reads entries back exactly, in the order they were booked`() {
        givenParties()
        val transfer = draft(1)
        tx { transfers.add(transfer) }
        val own = LedgerAccount.Own(debtor.id)
        val opening = move(1, from = OPENING_BALANCE_EQUITY, to = own, eur("500.00"))
        val reservation = move(2, from = own, to = SEPA_CLEARING, eur("123.45"), transfer.id)
        val reversal = reservation.reversal(JournalEntryId(UUID(5, 3)), at.plusSeconds(1), "Rejected")
        tx {
            ledger.append(opening)
            ledger.append(reservation)
            ledger.append(reversal)
        }

        tx { ledger.allEntries() } shouldBe listOf(opening, reservation, reversal)
        tx { ledger.entriesFor(transfer.id) } shouldBe listOf(reservation, reversal)
        tx { ledger.entriesFor(SEPA_CLEARING) } shouldBe listOf(reservation, reversal)
        tx { ledger.entriesFor(own) } shouldBe listOf(opening, reservation, reversal)
    }

    @Test
    fun `keeps the audit records in the order they happened`() {
        val first = AuditRecord(at, "david", "OpenAccount", "OpenAccount(...)", AuditResult.SUCCEEDED, "Opened")
        val second = first.copy(occurredAt = at.plusSeconds(1), result = AuditResult.REJECTED, message = "No")
        tx {
            auditLog.record(first)
            auditLog.record(second)
        }

        tx { auditLog.findAll() } shouldBe listOf(first, second)
    }

    @Test
    fun `stores payment messages with their document and records their delivery`() {
        tx { accounts.add(debtor) }
        val message =
            PaymentMessage(
                messageId = MessageId.parse("MSG-1").shouldSucceed(),
                debtorAccountId = debtor.id,
                createdAt = at,
                numberOfTransactions = 2,
                controlSum = eur("150.25"),
                document = PaymentDocument("<Document/>".toByteArray()),
            )
        tx { paymentMessages.add(message) }

        tx { paymentMessages.findById(message.messageId) } shouldBe message
        tx { paymentMessages.recordDelivery(message.messageId, "C:/payments/MSG-1.xml", at.plusSeconds(5)) }
        tx { paymentMessages.findById(message.messageId) } shouldBe
            message.copy(deliveredTo = "C:/payments/MSG-1.xml", deliveredAt = at.plusSeconds(5))
        tx { paymentMessages.findById(MessageId.parse("MSG-2").shouldSucceed()) }.shouldBeNull()
    }

    @Test
    fun `lists the payment messages in the order they were exported`() {
        tx { accounts.add(debtor) }
        val first =
            PaymentMessage(
                messageId = MessageId.parse("MSG-B").shouldSucceed(),
                debtorAccountId = debtor.id,
                createdAt = at,
                numberOfTransactions = 1,
                controlSum = eur("10.00"),
                document = PaymentDocument("<Document>1</Document>".toByteArray()),
            )
        val second =
            first.copy(
                messageId = MessageId.parse("MSG-A").shouldSucceed(),
                createdAt = at.plusSeconds(60),
                document = PaymentDocument("<Document>2</Document>".toByteArray()),
            )
        tx {
            paymentMessages.add(first)
            paymentMessages.add(second)
        }

        tx { paymentMessages.findAll() } shouldBe listOf(first, second)
    }

    private fun bankStatement(
        statementId: String,
        document: String = "<Document>$statementId</Document>",
        importedAt: Instant = at,
    ) = StoredBankStatement(
        accountId = debtor.id,
        statementId = BankStatementId.parse(statementId).shouldSucceed(),
        messageId = "MSG-$statementId",
        createdAt = at.minusSeconds(3600),
        importedAt = importedAt,
        fileName = "$statementId.xml",
        numberOfEntries = 3,
        document = BankStatementDocument(document.toByteArray()),
    )

    @Test
    fun `stores bank statements with their document and finds them by account and statement id`() {
        tx { accounts.add(debtor) }
        val statement = bankStatement("STMT-1")
        tx { bankStatements.add(statement) }

        tx { bankStatements.find(debtor.id, statement.statementId) } shouldBe statement
        tx { bankStatements.find(debtor.id, BankStatementId.parse("STMT-2").shouldSucceed()) }.shouldBeNull()
        tx { bankStatements.find(AccountId(UUID(9, 9)), statement.statementId) }.shouldBeNull()
    }

    @Test
    fun `lists the bank statements in the order they were imported, without their documents`() {
        tx { accounts.add(debtor) }
        val first = bankStatement("STMT-B")
        val second = bankStatement("STMT-A", importedAt = at.plusSeconds(60))
        tx {
            bankStatements.add(first)
            bankStatements.add(second)
        }

        tx { bankStatements.findAll() } shouldBe listOf(first.summary, second.summary)
    }

    @Test
    fun `refuses a second bank statement with the same account and statement id`() {
        tx { accounts.add(debtor) }
        tx { bankStatements.add(bankStatement("STMT-1")) }

        shouldThrowAny { tx { bankStatements.add(bankStatement("STMT-1", document = "<Document>other</Document>")) } }
        tx { bankStatements.findAll() }.size shouldBe 1
    }

    @Test
    fun `keeps the bank entry each settlement came from, one transfer per entry and one entry per transfer`() {
        givenParties()
        val statement = bankStatement("STMT-1")
        tx {
            bankStatements.add(statement)
            transfers.add(draft(1, key = "k1"))
            transfers.add(draft(2, key = "k2"))
        }
        val first = BankEntryReference(statement.statementId, 1)
        tx { settlements.add(TransferId(UUID(7, 1)), debtor.id, first) }

        tx { settlements.findAll() } shouldBe mapOf(TransferId(UUID(7, 1)) to first)
        tx { settlements.transferSettledFrom(debtor.id, first) } shouldBe TransferId(UUID(7, 1))
        tx { settlements.transferSettledFrom(debtor.id, BankEntryReference(statement.statementId, 2)) }.shouldBeNull()
        shouldThrowAny { tx { settlements.add(TransferId(UUID(7, 2)), debtor.id, first) } }
        shouldThrowAny {
            tx { settlements.add(TransferId(UUID(7, 1)), debtor.id, BankEntryReference(statement.statementId, 2)) }
        }
        tx { settlements.findAll() }.size shouldBe 1
        tx { settlements.findBankReferences() } shouldBe emptyMap()
        tx {
            settlements.add(TransferId(UUID(7, 2)), debtor.id, BankEntryReference(statement.statementId, 2), "REF-2")
        }
        tx { settlements.findBankReferences() } shouldBe mapOf(TransferId(UUID(7, 2)) to "REF-2")
    }

    @Test
    fun `keeps the bank entry each return came from, apart from the settlements`() {
        givenParties()
        val statement = bankStatement("STMT-1")
        val entry = BankEntryReference(statement.statementId, 2)
        tx {
            bankStatements.add(statement)
            transfers.add(draft(1, key = "k1"))
            transfers.add(draft(2, key = "k2"))
            returns.add(TransferId(UUID(7, 1)), debtor.id, entry, "REF-9")
        }

        tx { returns.findAll() } shouldBe mapOf(TransferId(UUID(7, 1)) to entry)
        tx { returns.findBankReferences() } shouldBe mapOf(TransferId(UUID(7, 1)) to "REF-9")
        tx { returns.transferReturnedFrom(debtor.id, entry) } shouldBe TransferId(UUID(7, 1))
        tx { settlements.findAll() } shouldBe emptyMap()
        shouldThrowAny { tx { returns.add(TransferId(UUID(7, 2)), debtor.id, entry) } }
    }

    @Test
    fun `stores a discarded draft, and a returned transfer with its reason`() {
        givenParties()
        val draft = draft(1, key = "k1")
        val sent = draft(2, key = "k2")
        val steps =
            listOf<(Transfer) -> Outcome<*, Transfer>>(
                Transfer::submit,
                { it.markSent(MessageId.parse("MSG-1").shouldSucceed()) },
                Transfer::settle,
                { it.returnFunds(RejectReason.CLOSED_ACCOUNT_NUMBER) },
            )
        tx {
            transfers.add(draft)
            transfers.add(sent)
        }
        val discarded = draft.discard().shouldSucceed()
        tx { transfers.update(discarded) }
        val returned =
            steps.fold(sent) { transfer, step ->
                step(transfer).shouldSucceed().also { next -> tx { transfers.update(next) } }
            }

        tx { transfers.findById(draft.id) } shouldBe discarded
        tx { transfers.findById(sent.id) } shouldBe returned
        returned.returnReason shouldBe RejectReason.CLOSED_ACCOUNT_NUMBER
    }
}
