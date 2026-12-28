# Glossary

One agreed English word for each concept of the domain, used the same way in the code, the user interface, the
messages and the documentation. Each entry says what the word means here, what it does not mean, which words to avoid
for it, and where it lives in the code. Terms from the standards (ISO 20022, the EPC SEPA rulebooks) keep their
official meaning.

Packages are abbreviated: `domain.*` is `io.github.dromero001.sepaledger.domain.*`, and so on.

## The ledger

| Term | Means | Is not | Avoid | In the code |
|------|-------|--------|-------|-------------|
| **ledger** | The whole double-entry book: every ledger account and every journal entry. Append-only. | One account's movements (that is a *statement*). | book, general ledger | `domain.ledger`, `LedgerRepository` |
| **ledger account** | An account of the double-entry ledger: the ledger side of an own account, or an internal account (opening balance equity, SEPA clearing, external). | An own account, which is a real bank account with an IBAN. | GL account, bucket | `LedgerAccount`, `LedgerAccount.Own`, `LedgerAccount.Internal` |
| **journal entry** | A balanced set of postings booked together; the only way money moves. Never changed or deleted. | A database transaction, or a transaction inside a pain.001 message. | transaction, booking, movement | `JournalEntry`, `JournalEntryId` |
| **posting** | One line of a journal entry: an amount for one ledger account. Positive is a debit, negative a credit; the postings of an entry sum to zero. | A journal entry. | line, item, split | `Posting` |
| **book** (verb) | To append a journal entry to the ledger. | | post (as a verb), record | `LedgerRepository.append`, `JournalEntry.bookedAt` |
| **balance** | The sum of a ledger account's postings, derived every time and never stored. For an own account it already excludes the funds reserved for transfers in flight. | A stored number. | available balance, saldo | `balanceOf`, `AccountOverview.balance` |
| **reversal** | A journal entry with every posting of another one negated, which cancels it while keeping both on record. | Deleting or editing an entry. | cancellation, correction, storno | `JournalEntry.reversal`, `JournalEntry.reverses` |
| **opening balance** | The first journal entry of an own account, from opening balance equity. | | initial deposit | `OpenAccount.openingBalance`, `Internal.OPENING_BALANCE_EQUITY` |
| **statement** | The postings of one own account in booking order, each with the running balance. | The audit log; a *bank statement*, which comes from the bank. | history, extract | `AccountStatement`, `StatementLine`, `AccountStatementQuery` |
| **money**, **amount** | An amount in a currency at the currency's scale (`BigDecimal`, never floating point). | A `Double`. | value, sum | `Money` |

## Parties and accounts

| Term | Means | Is not | Avoid | In the code |
|------|-------|--------|-------|-------------|
| **own account** | One of our bank accounts: name, IBAN, BIC, optional address. It is the debtor of the transfers we send. | A ledger account; a counterparty. | my account, source account | `OwnAccount`, `AccountId` |
| **counterparty** | A party we pay: name, IBAN, optional BIC, optional address. | The creditor, which is the role a counterparty plays in one transfer. | beneficiary, payee, recipient | `Counterparty`, `AddCounterparty`, the *Counterparties* screen |
| **debtor** | The role of the own account that pays a transfer (ISO 20022 *Debtor*). | | payer, originator | `TransferDetails.debtorAccountId` |
| **creditor** | The role of the counterparty a transfer pays (ISO 20022 *Creditor*). | | payee | `TransferDetails.creditorId` |
| **IBAN** | International Bank Account Number (ISO 13616), validated by country length and MOD 97-10 check digits; shown in groups of four. | A domestic account number. | account number | `Iban` |
| **BIC** | Business Identifier Code of a bank (ISO 9362). Optional for counterparties: within SEPA the IBAN is enough. | | SWIFT code | `Bic` |
| **postal address** | A structured address (ISO 20022 *PostalAddress24*); required for both parties when a bank outside the EEA is involved. | | | `PostalAddress` |
| **EEA** | The European Economic Area. Transfers involving a bank outside it (such as in Switzerland) need the parties' postal addresses (EU Regulation 2023/1113). | SEPA, which is larger. | EU (when the EEA is meant) | `Iban.isInEea` |

## Transfers

| Term | Means | Is not | Avoid | In the code |
|------|-------|--------|-------|-------------|
| **transfer** | An outgoing SEPA credit transfer, with its life cycle. | A payment message; a journal entry. | payment, order, transaction | `Transfer`, `TransferId` |
| **credit transfer** | The SEPA Credit Transfer scheme (SCT), which every transfer here follows. Inside a pain.001 message, one transfer is a *credit transfer transaction*. | A direct debit (pain.008). | wire, bank transfer | `CreditTransferTransaction` |
| **status** | Where a transfer is in its life cycle: DRAFT, SUBMITTED, SENT, SETTLED, REJECTED, DISCARDED or RETURNED. | | state (in the UI) | `TransferStatus` |
| **draft** | A created transfer that moves no money yet. The only thing an MCP client can create. | | pending | `TransferStatus.DRAFT`, `CreateTransfer` |
| **submit** | To approve a draft: its funds are reserved. Refused when the balance does not cover the amount. | Sending to the bank. | approve, confirm | `SubmitTransfer` |
| **reservation** | The journal entry that moves a submitted transfer's amount from the debtor's account to SEPA clearing. | A hold outside the ledger. | hold, block | `SubmitTransferUseCase` |
| **SEPA clearing** | The internal ledger account holding the funds of submitted and sent transfers until they settle or are rejected. | The interbank clearing process itself, which the ledger only reflects. | suspense, transit | `Internal.SEPA_CLEARING` |
| **settlement** | The bank's confirmation that a sent transfer was executed: its funds leave SEPA clearing for the external account. | | completion, payment | `SettleTransfer`, `TransferStatus.SETTLED` |
| **discard** | To give up a draft: nothing is booked, and it stays on record. | A rejection; deleting. | delete, cancel | `DiscardDraft`, `TransferStatus.DISCARDED` |
| **rejection** | A submitted or sent transfer refused, with a reject reason; its reservation is reversed. | A *return*, which happens after settlement. | cancel | `RejectTransfer`, `TransferStatus.REJECTED` |
| **return** | A settled transfer that the creditor's bank sends back, with a reason; a new entry brings the money from the external account into the debtor's. | A rejection; a *reversal* of an entry. | refund, chargeback | `ReturnTransfer`, `TransferStatus.RETURNED`, camt.053 `RtrInf` |
| **reject reason** | An ISO 20022 external status reason code, such as AC04 *Account closed*, for a rejection or a return. Its description is the standard's text. | | error code | `RejectReason` |
| **requested execution date** | The date the debtor wants the transfer executed; today or later. A date already passed at export is moved to the export day. | The settlement date. | value date, due date | `TransferDetails.requestedExecutionDate` |
| **end-to-end id** | The debtor's reference for a transfer, passed unchanged to the creditor; `NOTPROVIDED` when absent. Up to 35 characters. | The message id or the idempotency key. | reference, ref | `EndToEndId` |
| **remittance information** | Free text for the creditor, such as an invoice number; up to 140 SEPA characters. | The end-to-end id. | description, concept, memo | `RemittanceInformation` |
| **idempotency key** | The key the client sends with a request to create a transfer; repeating the request with the same key returns the original transfer. | The transfer id or the end-to-end id. | request id, nonce | `IdempotencyKey` |
| **SEPA character set** | The Latin characters every SEPA bank must accept (EPC217-08). | | | `SepaCharacterSet`, `sepaText` |

## Payment messages

| Term | Means | Is not | Avoid | In the code |
|------|-------|--------|-------|-------------|
| **pain.001** | The ISO 20022 *Customer Credit Transfer Initiation* message, version `pain.001.001.09`. | camt.053 (statements) or pain.002 (status reports). | XML file, SEPA file | `infrastructure.iso20022` |
| **export** | To turn selected submitted transfers of one debtor account into a stored payment message, marking them SENT, in one transaction. Writes no file. | Delivery. | send, generate | `ExportPain001Batch` |
| **batch** | The transfers exported together in one payment message. | | bulk, lot | `PaymentBatch` |
| **payment instruction** | The transfers of one batch with the same execution date (a `PmtInf` block). | A transfer. | | `PaymentInstruction` |
| **payment message** | A rendered pain.001 document as stored at export, with its message id, number of transactions and control sum; never changed except for its delivery. | The file written from it. | outbox entry | `PaymentMessage`, table `payment_message` |
| **message id** | The identifier of a payment message (pain.001 `MsgId`), unique per message and the same on every delivery, so a bank recognises a duplicate. | The end-to-end id. | file id, batch id | `MessageId` |
| **deliver**, **delivery** | To write a stored payment message to a file for the bank; it can be repeated and never overwrites a different file. | Export; sending over a network. | save, upload, send | `DeliverPaymentFile`, the *Deliver file...* button |
| **payment file** | The file a delivery writes. | The payment message. | | `PaymentFileWriter` |
| **control sum** | The sum of the amounts in a payment message, which the bank checks. | | total | `PaymentBatch.controlSum` |

## Bank statements

| Term | Means | Is not | Avoid | In the code |
|------|-------|--------|-------|-------------|
| **camt.053** | The ISO 20022 *Bank to Customer Statement* message, version `camt.053.001.08`: what the bank booked on an account. | pain.001 (what we send); our own *statement*. | MT940, bank file | `Camt053Reader`, `Camt053Schema` |
| **bank statement** | One camt.053 statement of one own account, as the bank sent it, identified by the bank's statement id. | Our *statement* of an account, which the ledger derives. | extract, camt file | `BankStatement`, `StoredBankStatement`, `BankStatementId` |
| **bank entry** | One movement a bank statement reports: an entry (`Ntry`), or one transaction of an entry the bank booked for several transfers together. Debit or credit, booked or not. | A *journal entry* of our ledger. | line, movement, booking | `BankEntry`, `EntryDirection` |
| **import** | To read a bank statement file, store it once and reconcile it, in one audited command. Importing the same file again changes nothing. | Delivery (which writes our files for the bank). | upload, load | `ImportBankStatement`, the *Import camt.053...* button |
| **reconciliation** | Matching each bank entry of a statement against our transfers, derived again each time it is shown. It only proposes. | Settlement, which a person does. | matching (as a noun), clearing | `Reconciliation`, `ReconcileBankStatementQuery` |
| **proposal** | What reconciliation says about one bank entry: a *match* (a sent transfer that agrees in every respect, which can be settled), *already settled*, a *mismatch* (a transfer with the end-to-end id that disagrees) or *unmatched* (with the reason). | A command; a *suggestion* of the assistant. | result, hit | `ReconciliationProposal` |
| **difference** | One way a bank entry and its transfer disagree: amount or currency, creditor account, booked before the requested execution date, a transfer never sent, a rejected one. | | discrepancy (in the code) | `Difference` |
| **bank entry reference** | Which entry of which imported bank statement: the statement id and the entry's number in it, from 1. A settlement made from a statement keeps it, so the entry settles that transfer only. | The bank's own reference of the entry (`AcctSvcrRef`), which the transactions of a batch share. | | `BankEntryReference`, `SettleTransfer.bankEntry`, `SettlementRepository`, table `transfer_settlement` |

## Commands and records

| Term | Means | Is not | Avoid | In the code |
|------|-------|--------|-------|-------------|
| **command** | A request to change something (open an account, submit a transfer...), handled by one use case in one transaction and recorded in the audit log. | A query. | action, operation | `OpenAccount`, `SubmitTransfer`... |
| **use case** | The application service that handles one command. | | service, handler, interactor | `*UseCase` |
| **query** | A read of the ledger for the screens and the MCP server's tools; runs in a read transaction and is not audited. | | finder, report | `*Query` |
| **audit log** | The append-only record of every command: who, when, what and how it went (succeeded, rejected by a rule, failed). | The ledger or a statement. | audit trail, history, journal | `AuditLog`, the *Audit log* screen |
| **audit record** | One entry of the audit log. | A journal entry. | log line, event | `AuditRecord` |
| **outcome** | The result of an operation that can break a business rule: a success with a value, or a failure with a typed error. | An exception, which is kept for bugs and infrastructure failures. | result (for this) | `Outcome` |
| **domain error** | A broken business rule, with a message that can be shown to the user as it is. | | exception | `DomainError`, the sealed `*Error` types |
| **demo data** | Invented companies, the IBAN registry's example IBANs and transfers in every status, loaded into an empty ledger through the ordinary commands. | Test fixtures. | sample data, seed | `DemoDataLoader` |

## The assistant

| Term | Means | Is not | Avoid | In the code |
|------|-------|--------|-------|-------------|
| **assistant** | The optional help of a language model: it explains rejections and suggests transfers, and never changes anything (ADR 11). | A user; an automatic process; an MCP client. | AI, bot, copilot, agent | `ExplainRejectionUseCase`, `SuggestTransferUseCase`, the *Assistant* screen |
| **language model** | The model behind the assistant, in the cloud or on the user's computer, reached through a provider's API. | The assistant itself, which is what the application does with it. | LLM (in the UI), AI | `LanguageModel`, `ModelError` |
| **provider** | The kind of API the assistant talks to: none, OpenAI-compatible (Chat Completions) or Anthropic (Messages). | A particular company: one provider type covers many. | vendor | `AssistantProvider`, `AssistantSettings` |
| **assistant settings** | Provider, base URL, model and API key, kept outside the ledger in a file only the user can read. | Part of the ledger or the audit log. | config, preferences | `AssistantSettingsStore`, `ConfigureAssistant` |
| **rejection explanation** | What a reject reason means in plain words and what the user can do next; built in for every reason, so it needs no assistant. | The reject reason's standard description. | help text | `RejectionGuide`, `RejectionExplanation` |
| **suggestion** | Fields the assistant read out of a pasted text, checked by the domain's rules, that fill in the new transfer form for the user to review. Never trusted, never executed. | A draft transfer, which only the user creates. | draft (for this), autofill | `TransferSuggestion`, `SuggestionProblem` |

## The MCP server

| Term | Means | Is not | Avoid | In the code |
|------|-------|--------|-------|-------------|
| **MCP** | The Model Context Protocol: the open protocol through which an AI application calls the tools of another program (ADR 12). | A product or a vendor. | plugin | `mcp` package |
| **MCP server** | SEPA Ledger started with `--mcp`: it offers tools to one MCP client over its standard input and output, on the same ledger as the window. | A network server; the assistant. | API, bot, agent | `LedgerMcpServer`, `McpLauncher` |
| **MCP client** | The application that starts the MCP server and calls its tools for a person, such as a desktop assistant or a coding agent. It names itself when it connects. | The user; the assistant of ADR 11, which is inside the application. | bot, AI | `McpClientUser` |
| **tool** | One operation the MCP server offers: it reads its arguments through the domain's parsers and calls one query or the use case that creates drafts. | A use case. | function, endpoint | `LedgerTool`, `LedgerTools` |
| **actor** | Who the audit log records as running a command: the operating system's user, or that user through an MCP client. | The debtor of a transfer. | author, principal | `CurrentUser`, `AuditRecord.user`, `McpClientUser` |

## How the code was checked against this glossary

- The user interface and the messages said *beneficiary* for a counterparty, and *save* for delivering a payment
  file; both now use the glossary's words. The transfers list said *Ref* for the end-to-end id; it now says
  *End-to-end id*.
- The documentation said *audit trail* in places; it now says *audit log*.
- Kept on purpose: the reject reason MD07 is described as *Beneficiary deceased*, which is the standard's own text,
  and *transaction* appears only for database transactions and for the credit transfer transactions of pain.001.
