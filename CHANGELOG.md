# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses [Semantic Versioning](https://semver.org/).

## [Unreleased]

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
