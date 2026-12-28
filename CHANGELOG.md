# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses [Semantic Versioning](https://semver.org/).

## [Unreleased]

## [1.4.0] - 2026-12-28

Two endings a transfer did not have ([ADR 14](docs/adr/0014-discarded-drafts-and-returns.md)). The ledger is updated the
first time it is opened, and earlier versions cannot read transfers with the new statuses.

### Added

- **Discard a draft** that will never be submitted, after confirming it. It stays on record and moves no money.
- **Record the return** of a settled transfer, with its ISO 20022 reason: the money goes back from the external account
  to the debtor's, and the settlement stays on record.
- Imported camt.053 statements recognise returns (`RtrInf`) and propose recording them, with the bank's reason already
  chosen; the command checks the entry again. The same return in another statement reads *already returned*.
- The demo data has a discarded draft and a returned transfer, and the MCP tools show both statuses, the return reason
  and the new proposals. No MCP tool discards or returns.

## [1.3.0] - 2026-12-28

The result of a review of the money, the files and the permissions. **Update if you use 1.2.0 or earlier: a rejected
transfer could still be delivered to the bank.**

### Fixed

- **A payment file with a rejected transfer is no longer delivered.** After rejecting a transfer whose file had not been
  delivered and paying it again, the first file could still be delivered, and the bank would pay both
  ([ADR 7](docs/adr/0007-store-then-deliver-payment-files.md)). Rejecting a sent transfer warns about files the bank
  already has.
- *Today* is the day where the user is, not in UTC: a transfer made in Madrid just after midnight asked for execution
  the day before, which banks refuse.
- Reconciliation no longer proposes a reversal, an entry whose amount is not the transfer's, an entry booked before the
  payment file was exported, or a booking that already settled a twin transfer in another statement
  ([ADR 13](docs/adr/0013-camt053-import-and-reconciliation.md)). `SettleTransfer` checks the match itself.
- One page of a longer bank statement is refused instead of being imported as if it were the whole.
- An MCP client that repeats a request without a date after midnight gets the transfer it created, instead of an error
  that invited it to create another. Repeating the key of a transfer that went on no longer calls it a draft.
- The window and the MCP server can start together on a new ledger.
- A damaged assistant settings file means no assistant; it stopped the new transfer form.
- A bank statement in an unknown encoding is refused with the reason, instead of failing.

### Security

- The audit log keeps the kind of a provider's error, never its words, which can repeat the invoice or the key.
- The provider's address cannot hold a user and a password, which let another computer pass for `localhost`.
- The database refuses `INSERT OR REPLACE` over its append-only tables (migration V4).
- On Linux and macOS the ledger's folder and file are created for their owner alone.
- The CSV of the audit log is safe also where spreadsheets split on semicolons.
- The workflows pin their actions by commit and Gradle by its checksum, and the release attaches `SHA256SUMS`.

## [1.2.0] - 2026-12-20

Phase 4: an MCP server, a second driving adapter beside the window ([ADR 12](docs/adr/0012-mcp-server-driving-adapter.md)).
Phase 5: camt.053 bank statement import and reconciliation, which only proposes
([ADR 13](docs/adr/0013-camt053-import-and-reconciliation.md)), built as a documented case study of working with an
AI agent ([docs/case-study](docs/case-study/camt053-with-agents.md)).

### Added

- *Bank statements* screen: import a camt.053.001.08 file, validated against the official ISO 20022 schema (bundled
  byte for byte) with any document type declaration refused; see each booked entry's proposal (to settle, already
  settled, mismatch with every difference named, unmatched with its reason) and settle a match after confirming it.
- `ImportBankStatement`: one audited command that stores the statement once, keyed by account and statement id; the
  same file again changes nothing, a different file with the same id is refused. The audit log records the file's
  name and size, never its content.
- `Reconciliation` in the domain: matches by end-to-end id, amount, currency, creditor account (when reported) and
  booking date; batch-booked entries are read one transaction at a time; a transfer is matched at most once.
- `ListBankStatementsQuery`, `ReconcileBankStatementQuery` (proposals are derived again every time, never stored) and
  the read-only MCP tools `list_bank_statements` and `reconcile_bank_statement`.
- `SettleTransfer` records the bank entry a settlement came from (statement and entry number), checks that it exists
  and has not settled another transfer, and keeps it in table `transfer_settlement` (migration V3); a settled transfer
  reads *already settled* only for that entry, and a second booking of it is a mismatch.
- Table `bank_statement` (migration V2), append-only by trigger.
- `--self-check` also imports a camt.053 statement and checks that it reconciles.
- Settling asks for confirmation, on the bank statements screen and on the transfers screen (*Mark settled*): the
  dialog names the transfer, its amount and creditor (and the bank entry), with Cancel as the default.

### Changed

- The assistant's suggestion no longer flags a creditor name that differs from the counterparty's only by case,
  punctuation or the legal form at its end ("Atelier Coquelicot" for "Atelier Coquelicot SARL").

- `SEPA Ledger --mcp`: the application serves the ledger to any Model Context Protocol client over stdio, through the
  official MCP Kotlin SDK (`kotlin-sdk-server` 0.16.0), on the same database as the window, which can be open at the
  same time. `--database <file>` serves another ledger file.
- Tools: `list_accounts`, `list_counterparties`, `get_account_statement` (paged), `list_transfers`, `get_transfer`
  (with its journal entries), `explain_rejection` (the built-in guide, no language model), `validate_iban`,
  `validate_bic` and `create_draft_transfer` (idempotency key required). No tool submits, exports, delivers, settles or
  rejects a transfer.
- Drafts created through MCP are audited like the window's commands, with the actor
  `<user> via MCP client <name> <version>`.
- Typed tool errors for broken rules and for missing, unknown or malformed arguments; amounts as decimal text, never
  JSON numbers; tool descriptions and server instructions that mark names and remittance information as untrusted data.
- `FindTransferQuery`: one transfer with its parties and the journal entries it booked.
- `mcp-server` module, with architecture tests: it sees the application but no other adapter, uses only the MCP SDK,
  kotlinx and the JDK, and imports no use case besides `CreateTransferUseCase`.
- Tests of the protocol over pipes and of the real program over stdio while the test writes to the same database;
  a test that two openers of one SQLite file wait for each other instead of failing.
- `--self-check` also starts the MCP server on its throwaway database and talks to it.

### Fixed

- The architecture rule "dependencies point inwards" did not fail on an outward import: Konsist's `dependsOn` only
  allows. Every other layer is now forbidden with `doesNotDependOn`, checked against a planted import.
- The MCP server wrote three SLF4J warnings to standard error at every start; the SDK's logs now go to `slf4j-nop`.
- Ktor, which the stdio transport does not use, is left out of the build: the Windows installer is 6.1 MB smaller.

## [1.1.0] - 2026-12-19

Phase 3: an optional, provider-neutral assistant that only suggests ([ADR 11](docs/adr/0011-optional-provider-neutral-assistant.md)).

### Added

- Built-in plain-language explanation and next step for every reject reason (`RejectionGuide`), shown by the new
  *Explain* button of a rejected transfer, with or without an assistant.
- Assistant settings screen: no provider (the default), any OpenAI-compatible Chat Completions server (OpenAI,
  Mistral, Groq, OpenRouter, Ollama, LM Studio) or the Anthropic Messages API, with the base URL, model and optional
  key the user types. Changes are audited without the key.
- *Ask the assistant* in the explanation of a rejected transfer: the model receives the reason code and the facts of
  the transfer, never names, IBANs or remittance information.
- *Fill in from an invoice* on the new transfer form: the assistant's fields are checked by the domain's parsers, the
  IBAN must belong to a known counterparty, a different name or BIC is flagged, and the user creates the draft as
  usual. The audit log records the request without the text, and that a draft came from a suggestion.
- `infrastructure:assistant`: the `LanguageModel` adapters over the JDK `HttpClient` and kotlinx.serialization's JSON
  tree (no vendor SDK), with typed errors for timeouts, refused keys, rate limits, HTTP errors and malformed answers,
  and the settings file, readable only by its owner; tested against a local stub HTTP server.
- Architecture tests for the new module: no access from the application, no other adapter, only the JDK and
  kotlinx.serialization, and every model class implements the port.
- Screenshots of the assistant, rendered with a fake model; dialogs are now captured in screenshots too.

### Changed

- `CreateTransfer` carries `suggestedByAssistant`, which the audit log records.

## [1.0.0] - 2026-12-19

The first complete version: the core (domain, use cases, SQLite, pain.001) and the desktop application, demo data,
installers and CI. Released under the MIT licence.

### Added

- Desktop application in Compose Multiplatform Desktop 1.13 with Material 3, light and dark: accounts with their
  balances, the statement of an account with its running balance, counterparties, the new transfer form with live
  validation by the domain's rules, the transfers list with status filters and its actions (submit, export a batch,
  deliver the file to a chosen folder, settle, reject with an ISO 20022 reason), and the audit log with a result
  filter and CSV export. Errors are shown as messages, never as stack traces.
- View models over the use cases, with no business rule, running the use cases on one background thread.
- Queries for the screens: accounts with balances, account statement, counterparties, transfers by status, payment
  messages and audit records.
- Audit log export to CSV (RFC 4180, protected against spreadsheet formula injection), itself an audited command.
- Demo data: invented companies, the IBAN registry's example IBANs (one Swiss counterparty outside the EEA, with its
  postal address) and transfers in every status, loaded into an empty ledger through the ordinary commands.
- `Transfer.checkAmount` and `Transfer.checkExecutionDate`, so a form applies the transfer's rules while the user types.
- The wiring of the real adapters: SQLite file in the user's application data folder, random ids and readable pain.001
  message ids, the operating system's user name in the audit log.
- Installers built with jpackage (MSI, DMG, DEB) with an original icon, and `--self-check`, which verifies an
  installation without opening a window.
- GitHub Actions: `check` on every push and pull request; on tags `v*`, installers built and self-checked on Windows,
  macOS and Linux and attached to the release.
- Architecture tests with Konsist (dependency rules and naming conventions), Compose UI tests of the main flows,
  screenshots rendered from the real screens, and a separate 90% coverage rule for the UI module.
- Domain glossary (`docs/GLOSSARY.md`), whose words the code, the UI and the documentation use.
- Gradle build with one module per layer (`domain`, `application`, `infrastructure:persistence`,
  `infrastructure:iso20022`, `app`), a version catalog, detekt, ktlint and Kover wired into `check`.
- Domain: `Money` (BigDecimal at the currency's scale, no rounding), IBAN validation for SEPA countries, BIC
  validation, SEPA text rules for names, remittance information and references, the double-entry ledger with balanced
  journal entries and reversals, and the `Transfer` state machine with ISO 20022 reject reasons.
- Use cases: open an account with an opening balance, add a counterparty, create a transfer with an idempotency key,
  submit it reserving funds, export a pain.001 batch, settle and reject; every command runs in one transaction and is
  recorded in the audit log.
- SQLite persistence over plain JDBC with Flyway migrations, constraints and append-only triggers.
- pain.001.001.09 export validated against the official ISO 20022 schema and stored with the export; files are
  delivered afterwards by a separate use case that never overwrites another file.
- Structured postal addresses, required for transfers involving a bank outside the European Economic Area.
- Database triggers that keep journal entries balanced and append-only, transfers immutable except for their status
  and exported messages immutable except for their delivery.
- Architecture decision records 1 to 10.
