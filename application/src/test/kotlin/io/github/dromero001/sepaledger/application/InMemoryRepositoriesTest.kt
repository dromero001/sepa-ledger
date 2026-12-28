package io.github.dromero001.sepaledger.application

class InMemoryRepositoriesTest : RepositoryContract() {
    override val transactions = DirectTransactionRunner()
    override val accounts = InMemoryAccountRepository()
    override val counterparties = InMemoryCounterpartyRepository()
    override val transfers = InMemoryTransferRepository()
    override val ledger = InMemoryLedgerRepository()
    override val auditLog = InMemoryAuditLog()
    override val paymentMessages = InMemoryPaymentMessageRepository()
    override val bankStatements = InMemoryBankStatementRepository()
    override val settlements = InMemorySettlementRepository()
    override val returns = InMemoryReturnRepository()
}
