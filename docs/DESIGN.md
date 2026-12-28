# SEPA Ledger — design

Desktop application to manage bank accounts with a **double-entry ledger** and **SEPA credit transfers**, built as a
portfolio project to show the things banks care about: money that never goes out of balance, real industry standards
(IBAN, BIC, ISO 20022), idempotent operations, a complete audit log and well-tested, cleanly separated code.

Owner decisions (19/12/2026): Kotlin + Compose Multiplatform Desktop; code, README and UI in English, with a Spanish
`LEEME.md`; first a solid core (v1), then more SEPA messages.

## v1 scope

1. **Accounts**
   - Own accounts: name, IBAN, BIC, currency (EUR only in v1), opening balance.
   - Counterparties (the parties we pay): name, IBAN, optional BIC.
   - IBAN validation (ISO 13616: country length table, mod-97 check digits) and BIC validation (ISO 9362 format),
     with readable error messages; IBANs shown in groups of four.
2. **Double-entry ledger**
   - Every money movement is a **journal entry** with two or more postings whose amounts sum to zero; an entry that does
     not balance cannot be created.
   - Balances are derived from postings, never stored as a mutable number. The ledger is **append-only**: a mistake is
     fixed with a reversing entry, never by editing or deleting.
   - Internal accounts the ledger needs: a "SEPA clearing" account for outgoing transfers in flight, and an opening
     balance equity account.
3. **SEPA credit transfers (SCT)**
   - Create a transfer: debtor (own account), creditor (counterparty), amount, remittance information (140 chars,
     SEPA character set), end-to-end id, requested execution date.
   - **Idempotency**: each request carries an idempotency key; repeating it returns the original transfer and never
     posts twice.
   - **State machine**: `DRAFT → SUBMITTED → SENT → SETTLED`, or `→ REJECTED` (with an ISO reason code) from `SUBMITTED`
     or `SENT`; since 1.4.0 also `DRAFT → DISCARDED` and `SETTLED → RETURNED` ([ADR 14](adr/0014-discarded-drafts-and-returns.md)).
     Illegal transitions are rejected.
     - SUBMITTED: funds reserved — entry debtor → SEPA clearing (rejected if the available balance is insufficient).
     - SETTLED: entry SEPA clearing → external (out of our books).
     - REJECTED after funds were reserved: reversing entry back to the debtor.
     - RETURNED: entry external → debtor.
   - **pain.001.001.09 export**: the selected SUBMITTED transfers of one debtor account in one batch file (Group
     Header, Payment Information, Credit Transfer Transaction Information), validated against the official XSD
     before writing; exporting marks them SENT.
   - Settling or rejecting a SENT transfer is done by the user in v1; since phase 5 an imported camt.053 statement
     proposes which ones to settle (pain.002 import comes later).
4. **Audit log**
   - Every command (who, when, what, result) is recorded in an append-only audit log, viewable and exportable to CSV.
5. **Desktop UI** (Compose Desktop, Material 3, light/dark)
   - Accounts list with balances; account detail with its postings (running balance).
   - Counterparties; new transfer form with live IBAN/BIC/amount validation; transfers list with state filters and
     actions (submit, export batch, mark settled, reject).
   - Audit log view.
   - Demo data generator (invented names; valid test IBANs) so a reviewer can try it in one click.
6. **Delivery**
   - Installers built by `jpackage` (Windows .msi, macOS .dmg, Linux .deb) attached to GitHub Releases by CI.
   - GitHub Actions: build, tests and coverage on every push; release on tags.

## Phase 3: optional assistant

Owner decision (19/12/2026): AI help without forcing any particular AI. The assistant is optional (the application
works fully without it), provider-neutral (any OpenAI-compatible server, local or cloud, or the Anthropic API, behind
the `LanguageModel` port) and read-only: it explains rejected transfers and suggests a transfer from a pasted invoice,
whose fields the domain checks before they fill in the form; the user always reviews and confirms. Details, data sent
and the handling of the API key in [ADR 11](adr/0011-optional-provider-neutral-assistant.md).

## Phase 4: MCP server

A second driving adapter beside the window, to show that the hexagonal architecture pays off: the same use cases,
a new way in, no change to the core. `SEPA Ledger --mcp` serves the ledger to any MCP client over stdio, on the same
SQLite file as the window (which can be open at the same time). Its tools read accounts, statements, counterparties
and transfers, explain rejections with the built-in guide, validate IBANs and BICs, and create draft transfers with
an idempotency key; none submits, exports, settles or rejects, so no money moves without a person in the desktop
application. Its commands are audited with the MCP client as the actor. Details in
[ADR 12](adr/0012-mcp-server-driving-adapter.md).

## Phase 5: camt.053 import and reconciliation

The first item of the roadmap, built as a documented case study of working with an AI agent
([docs/case-study](case-study/camt053-with-agents.md)). The bank's camt.053.001.08 statement of an own account is
validated against the official schema, stored once (importing the same file again changes nothing) and reconciled:
each booked entry is matched against the transfers of the account by end-to-end id, amount, currency, creditor
account and date. Reconciliation only proposes: a match is settled by the user's click through the existing settle
command, which now records the bank entry it came from; mismatches name each difference, and unmatched entries say
why. A *Bank statements* screen imports and shows the proposals; the MCP server reads them through two read-only
tools. Details in [ADR 13](adr/0013-camt053-import-and-reconciliation.md).

Out of v1 (roadmap): returns with a fee taken off, balance comparison and matching without an end-to-end id for bank statements, pain.002 status reports, SEPA Direct Debit
(pain.008), multi-currency, user accounts and roles, REST API.

## Architecture

Hexagonal, in Gradle modules so the boundaries are enforced by the build:

```
domain/        pure Kotlin: Money, Iban, Bic, Account, JournalEntry, Posting, Transfer (state machine),
               errors as sealed types. No framework, no I/O.
application/   use cases (CreateTransfer, SubmitTransfer, ExportBatch, SettleTransfer, RejectTransfer, …), queries
               for the screens, demo data, ports (repositories, clock, id generator, audit log, file writers).
               Transactions and idempotency here.
infrastructure/persistence: SQLite through Exposed (or plain JDBC), Flyway migrations; one transaction per use case.
infrastructure/iso20022:    pain.001.001.09 writer and camt.053.001.08 reader, each validated against its official
                            schema (in resources).
infrastructure/assistant:   optional language model adapters (OpenAI-compatible, Anthropic) over the JDK HttpClient,
                            and the assistant settings file (ADR 11).
mcp-server/    driving adapter: the MCP tools over the queries and the draft use case, served over stdio with the
               official MCP Kotlin SDK (ADR 12).
app/           Compose Desktop UI (view models + screens), the dependency wiring (app.wiring) and the launch modes
               (window, --self-check, --mcp).
architecture-tests/  Konsist tests of the dependency rules and conventions (ADR 9).
```

The words of the domain are defined in [GLOSSARY.md](GLOSSARY.md).

Key decisions (each one gets an ADR in `docs/adr/`):

- **Money**: `BigDecimal` with scale 2 for EUR, `HALF_EVEN` only where rounding is unavoidable; amounts are never
  `Double`. A `Money` type carries amount + currency; adding two currencies is a compile-time-visible error path.
- **Append-only ledger**: balances computed from postings (with an index), reversals instead of updates.
- **Idempotency** by key stored with a unique constraint and the original response.
- **SQLite file database** in the user's app data folder: a desktop app needs no server; migrations keep upgrades safe.
- **Time**: an injected `Clock`; timestamps in UTC, shown in local time; execution dates as `LocalDate`.

## Quality

- Test-first. Unit tests for the domain (including property-based tests for Money and the ledger invariant: every
  entry sums to zero and the sum of all balances is zero), use-case tests with in-memory adapters, integration tests
  for SQLite and for pain.001 against the XSD, and UI tests for the main flows (Compose UI test).
- Static analysis (detekt, ktlint) and coverage (Kover) in CI.
- README with screenshots, architecture diagram, how to run, how to verify a pain.001 file; ADRs; CHANGELOG.
