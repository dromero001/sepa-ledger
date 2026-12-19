# SEPA Ledger

[![Build](https://github.com/dromero001/sepa-ledger/actions/workflows/build.yml/badge.svg)](https://github.com/dromero001/sepa-ledger/actions/workflows/build.yml)

A desktop application to manage bank accounts with a **double-entry ledger** and **SEPA credit transfers**, written in
Kotlin with Compose Multiplatform. It shows the things banks care about: money that never goes out of balance, real
industry standards (IBAN, BIC, ISO 20022 pain.001), idempotent operations, a complete audit log, and well-tested,
cleanly separated code.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/transfers-dark.png">
  <img alt="The transfers screen: transfers in every status, with their actions, and the exported payment files" src="docs/screenshots/transfers-light.png">
</picture>

## Try it

- **Install it**: download the installer for your system (Windows `.msi`, macOS `.dmg`, Linux `.deb`) from the
  [releases](https://github.com/dromero001/sepa-ledger/releases). It brings its own Java runtime. The installers are
  not signed yet, so Windows SmartScreen and macOS Gatekeeper ask for confirmation the first time.
- **Or run it from the sources** with JDK 25: `./gradlew run` (`gradlew.bat run` on Windows).
- On the empty accounts screen, click **Load demo data**: two accounts, four counterparties (one in Switzerland,
  outside the EEA) and transfers in every status, created through the ordinary, audited commands.

The ledger is a SQLite file in your application data folder: `%APPDATA%\SEPA Ledger` on Windows,
`~/Library/Application Support/SEPA Ledger` on macOS and `~/.local/share/sepa-ledger` on Linux.

## Features

- **Accounts.** Own accounts (name, IBAN, BIC, opening balance) and counterparties (name, IBAN, optional BIC), with
  IBAN validation for every SEPA country (length table and ISO 7064 MOD 97-10 check digits) and ISO 9362 BIC
  validation, all with readable messages that appear as you type.
- **Double-entry ledger.** Every movement is a journal entry whose postings sum to zero; an unbalanced entry cannot
  even be constructed. Balances are always derived from the postings. The ledger is append-only, down to database
  triggers: mistakes are corrected with reversals. Each account has a statement with its running balance.
- **SEPA credit transfers.** `DRAFT → SUBMITTED → SENT → SETTLED`, or `REJECTED` with an ISO 20022 reason code.
  Submitting reserves the funds in a SEPA clearing account (and is refused when the balance does not cover them),
  settling moves them out of our books, and rejecting reverses the reservation.
- **Idempotency.** Creating a transfer carries an idempotency key, which the form keeps until the transfer exists:
  sending it twice, or retrying after a failure, never creates a second transfer.
- **pain.001.001.09 export.** Submitted transfers of one account are exported in one batch, validated against the
  official XSD and stored in the same transaction that marks them sent; the file is then delivered to the folder you
  choose, and can be delivered again with the same message id. An existing different file is never overwritten.
- **SEPA rules.** Names, references and remittance information use the SEPA character set and lengths; transfers that
  involve a bank outside the European Economic Area require the parties' structured postal addresses.
- **Audit log.** Every command is recorded with who, when, what and the result, including the ones refused by a
  business rule and the ones that crashed. It can be filtered and exported as CSV (safe to open in a spreadsheet).
- **Optional assistant, any provider.** A language model of your choice can explain a rejected transfer and read an
  invoice you paste to fill in the new transfer form. It only suggests: every field it returns is checked by the same
  domain rules as a typed one, and you review and create the draft yourself. No provider is configured by default,
  and the application works fully without one ([see below](#optional-assistant)).
- **Desktop UI.** Material 3 in light and dark; errors are shown as messages, never as stack traces; the database
  work runs on a background thread so the window never freezes.

| | |
|---|---|
| ![Accounts with their balances](docs/screenshots/accounts-light.png) | ![The statement of an account, with its running balance](docs/screenshots/account-statement-dark.png) |
| ![The new transfer form, validating as you type](docs/screenshots/new-transfer-light.png) | ![Counterparties, one of them outside the EEA](docs/screenshots/counterparties-dark.png) |
| ![The audit log](docs/screenshots/audit-log-light.png) | ![The transfers in the dark theme](docs/screenshots/transfers-dark.png) |
| ![The assistant explaining a rejected transfer](docs/screenshots/rejection-explanation-light.png) | ![The new transfer form filled in from a pasted invoice, with a name mismatch flagged](docs/screenshots/invoice-suggestion-dark.png) |

The screenshots are rendered from the real screens by a test (`./gradlew renderScreenshots`), so they always match the
code. Every one of them exists in [light and dark](docs/screenshots). The assistant's are rendered with a fake model.

## Optional assistant

Nothing is configured and nothing is sent anywhere until you choose a provider on the **Assistant** screen. Without
one, a rejected transfer still gets a built-in explanation of its reason code and a next step.

| Provider | Base URL | Model | API key |
|----------|----------|-------|---------|
| **Ollama** on your computer (`ollama pull llama3.2`) | `http://localhost:11434/v1` | `llama3.2`, or any model you pulled | none |
| **LM Studio** on your computer (start its local server) | `http://localhost:1234/v1` | the identifier LM Studio shows | none |
| OpenAI, Mistral, Groq, OpenRouter or any other Chat Completions API | e.g. `https://api.openai.com/v1`, `https://api.mistral.ai/v1`, `https://api.groq.com/openai/v1`, `https://openrouter.ai/api/v1` | the provider's model name | yours |
| Anthropic | `https://api.anthropic.com` | the model name from Anthropic's documentation | yours |

Choose **OpenAI-compatible** for every row but the last. With a local model, nothing leaves your computer.

- **Explain** (on a rejected transfer): the model receives the reason code, the amount, the execution date, the country
  of the counterparty's bank and which details were given; never names, IBANs or remittance information.
- **Fill in from an invoice** (on the new transfer form): the model receives the text you paste and returns the
  creditor, IBAN, BIC, amount, remittance information and end-to-end id. The answer is never trusted: each field goes
  through the domain's parsers, the IBAN must belong to one of your counterparties, and a name or BIC that differs from
  that counterparty's is flagged, which is how a redirected invoice looks.
- The assistant cannot create, submit or change anything. Requests are recorded in the audit log, without the text
  or the answer; a draft created from a suggestion says so.
- The settings live in `assistant.properties` beside the database, readable only by your user; the API key is never
  in the ledger, the audit log or the logs, and is sent only over https (or http to `localhost`).

Design, data sent and trade-offs: [ADR 11](docs/adr/0011-optional-provider-neutral-assistant.md).

## Architecture

Hexagonal, with one Gradle module per layer so that the build enforces the direction of the dependencies
([ADR 1](docs/adr/0001-hexagonal-modules.md)), and an architecture test that states the rules
([ADR 9](docs/adr/0009-architecture-rules-as-tests.md)):

```mermaid
flowchart TB
    app["<b>app</b><br/>Compose Desktop UI, view models,<br/>composition root (app.wiring)"]
    persistence["<b>infrastructure:persistence</b><br/>SQLite over JDBC, Flyway"]
    iso20022["<b>infrastructure:iso20022</b><br/>pain.001.001.09 renderer, XSD, file writer"]
    assistant["<b>infrastructure:assistant</b><br/>OpenAI-compatible and Anthropic<br/>adapters, settings file"]
    application["<b>application</b><br/>use cases, queries, ports, audited commands"]
    domain["<b>domain</b><br/>Money, IBAN, BIC, journal entries, transfers"]
    arch["<b>architecture-tests</b><br/>Konsist rules over the sources<br/>of every module"]

    app --> application
    app -- wires --> persistence
    app -- wires --> iso20022
    app -- wires --> assistant
    persistence --> application
    iso20022 --> application
    assistant --> application
    application --> domain
```

| Module                       | What is in it                                                                          |
|------------------------------|----------------------------------------------------------------------------------------|
| `domain`                     | `Money`, `Iban`, `Bic`, `JournalEntry`, `Transfer` and its state machine. Only the Kotlin standard library and `java.math`/`java.time`. |
| `application`                | The use cases (`OpenAccount`, `AddCounterparty`, `CreateTransfer`, `SubmitTransfer`, `ExportPain001Batch`, `DeliverPaymentFile`, `SettleTransfer`, `RejectTransfer`, `ExportAuditLog`, and the assistant's `ExplainRejection`, `SuggestTransfer` and `ConfigureAssistant`), the queries for the screens, the demo data, the ports, and the audited, transactional command executor. |
| `infrastructure:persistence` | SQLite adapters over plain JDBC, Flyway migrations, one transaction per use case.      |
| `infrastructure:iso20022`    | The pain.001.001.09 renderer, the official schema and the safe file writer.            |
| `infrastructure:assistant`   | The language model adapters (Chat Completions and Anthropic Messages over the JDK `HttpClient`) and the assistant settings file. |
| `app`                        | The Compose Desktop screens and their view models, and `app.wiring`, the only place that plugs the adapters into the use cases. |
| `architecture-tests`         | Konsist tests of the dependency rules and naming conventions.                          |

The view models are plain classes with a `StateFlow` of state: they call the use cases and hold no business rule
(form fields are checked by the domain's own parsers), and they import nothing from Compose, so they are tested as
ordinary objects ([ADR 8](docs/adr/0008-compose-desktop-ui-with-view-models.md)).

## Domain and SEPA notes

**Double entry.** Each own account has a ledger account; three internal ones give every movement its counterpart:
*opening balance equity*, *SEPA clearing* (funds of transfers in flight) and *external* (money that has left our
books). A posting is positive for a debit and negative for a credit, every entry sums to zero, and so does the whole
ledger, which a property-based test checks over random sequences of commands.

**The life of a transfer and its entries:**

```mermaid
stateDiagram-v2
    [*] --> DRAFT: create (idempotency key)
    DRAFT --> SUBMITTED: submit / debtor → SEPA clearing
    SUBMITTED --> SENT: export in a pain.001 batch
    SENT --> SETTLED: settle / SEPA clearing → external
    SUBMITTED --> REJECTED: reject / reversal of the reservation
    SENT --> REJECTED: reject / reversal of the reservation
```

**pain.001.001.09.** The current version of the ISO 20022 customer credit transfer initiation that the EPC rulebooks
use ([ADR 6](docs/adr/0006-pain001-version-09.md)). A batch holds the transfers of one debtor account, with one
payment instruction (`PmtInf`) per execution date, a control sum, and the parties' structured addresses when needed.
Every document is validated against the
[official schema](https://www.iso20022.org/sites/default/files/documents/messages/pain/schemas/pain.001.001.09.xsd),
bundled in `infrastructure/iso20022/src/main/resources/iso20022/`. To check a delivered file yourself:

```shell
xmllint --noout --schema infrastructure/iso20022/src/main/resources/iso20022/pain.001.001.09.xsd SL-20261219093015-3FA92C01B7DE.xml
```

**The EEA address rule.** Since November 2025 the EPC rulebooks, following EU Regulation 2023/1113 on information
accompanying transfers, require the structured postal addresses of the debtor and the creditor when a bank outside
the European Economic Area is involved (Switzerland, the United Kingdom, Monaco...). Creating such a transfer without
them is refused with a message that says which address is missing.

**Idempotency.** A retried request must never pay twice. The create-transfer command carries a client-chosen key
stored under a unique constraint: the same request returns the original transfer, a different request with a used
key is refused ([ADR 4](docs/adr/0004-idempotency-keys.md)).

**The payment message outbox.** Exporting and writing a file cannot share a transaction. The export stores the
rendered, schema-checked document in the `payment_message` table in the same transaction that marks the transfers
SENT; delivering it writes that stored document to a file, as often as needed, always with the same message id, and
never over a different file ([ADR 7](docs/adr/0007-store-then-deliver-payment-files.md)). No sequence of failures can
produce two different files for the same transfers.

The words used here (journal entry, posting, counterparty, settlement, delivery...) are defined in the
[glossary](docs/GLOSSARY.md), and the code uses them the same way.

## Build, test and package

Requirements: JDK 25 (Gradle provisions it through the Foojay toolchain resolver if it is missing). Everything else
comes through the Gradle wrapper; on Windows use `gradlew.bat`.

```shell
./gradlew run                              # start the application
./gradlew check                            # all tests, UI tests, detekt, ktlint, coverage rules, architecture tests
./gradlew koverHtmlReport                  # coverage report in build/reports/kover/html
./gradlew renderScreenshots                # render docs/screenshots from the real screens (light and dark)
./gradlew renderIcons                      # draw the application icon (png, ico, icns)
./gradlew packageDistributionForCurrentOS  # build the installer for this system (msi, dmg or deb)
```

`packageDistributionForCurrentOS` leaves the installer in `app/build/compose/binaries/main/`. The packaged
application can check itself without opening a window: `"SEPA Ledger" --self-check` runs the migrations, the demo
data, an export validated against the schema and a delivery on a throwaway database
([ADR 10](docs/adr/0010-installers-and-release-pipeline.md)).

**Continuous integration** (GitHub Actions): every push and pull request runs `check` on Linux
([build.yml](.github/workflows/build.yml)); pushing a tag `v*` builds the three installers on Windows, macOS and Linux,
self-checks each packaged application and attaches the installers to the release
([release.yml](.github/workflows/release.yml)).

## Quality

- **421 tests**, test-first, one behaviour at a time:
  - `domain` (114): unit and property-based tests (kotest-property) for money arithmetic, IBAN check digits (any
    single mistyped digit or swap of adjacent characters is caught) and the ledger invariant;
  - `application` (129): use-case and query tests on in-memory adapters and a fake language model, including a property-based test that runs
    random sequences of commands and checks that the ledger always balances, no account is overdrawn and idempotency
    keys are never used twice;
  - `infrastructure` (73): the same repository contract on a temporary SQLite file, the schema's own defences through
    raw SQL, the use cases end to end on SQLite, the file writer, pain.001 documents against the official XSD,
    including random batches, and the language model adapters against a local stub HTTP server (request shape,
    headers, timeouts, refused keys, rate limits, malformed answers), so no network or API key is needed;
  - `app` (91): view models, the wiring on a real SQLite file with a real pain.001 export, and Compose UI tests of the
    main flows (open an account, create and submit a transfer, export and deliver a batch, settle and reject, load the
    demo data, export the audit log, configure the assistant, explain a rejection, fill in a transfer from an
    invoice) run headless;
  - `architecture-tests` (14): the dependency rules and conventions, each one checked to fail on a planted violation.
- **Coverage** (Kover, enforced by `check`): 99% of the lines of `domain`, `application` and `infrastructure`
  together (the rule is 95%); 98% of the `app` module (its own rule is 90%, because composables have many small
  presentational branches; the entry point and the Swing file dialogs, which need a display and a person, are left
  out).
- **Static analysis**: detekt and ktlint (`ktlint_official`), with warnings as errors in the compiler.
- **Architecture test**: Konsist rules for the layers, the JDK packages the domain may use, the adapters, the
  composition root, the use case, query, port, adapter, error and view model conventions, and no floating-point
  properties anywhere.

## Architecture decision records

1. [Hexagonal architecture enforced by Gradle modules](docs/adr/0001-hexagonal-modules.md)
2. [Money as BigDecimal at the currency's scale, stored as minor units](docs/adr/0002-money-as-bigdecimal.md)
3. [Append-only double-entry ledger with derived balances](docs/adr/0003-append-only-ledger.md)
4. [Idempotency keys for creating transfers](docs/adr/0004-idempotency-keys.md)
5. [SQLite through plain JDBC, with Flyway migrations](docs/adr/0005-sqlite-with-plain-jdbc.md)
6. [pain.001.001.09 for SEPA credit transfer files](docs/adr/0006-pain001-version-09.md)
7. [Store payment messages in the transaction, deliver their files after commit](docs/adr/0007-store-then-deliver-payment-files.md)
8. [Compose Desktop UI with plain view models over the use cases](docs/adr/0008-compose-desktop-ui-with-view-models.md)
9. [Architecture rules as tests](docs/adr/0009-architecture-rules-as-tests.md)
10. [Installers with jpackage, released from version tags](docs/adr/0010-installers-and-release-pipeline.md)
11. [An optional, provider-neutral assistant that only suggests](docs/adr/0011-optional-provider-neutral-assistant.md)

See also the [design](docs/DESIGN.md), the [glossary](docs/GLOSSARY.md) and the [changelog](CHANGELOG.md).

## Roadmap

- **camt.053**: import bank statements and reconcile them, settling sent transfers automatically.
- **pain.002**: import payment status reports, rejecting transfers with the bank's reason code.
- **pain.008**: SEPA Direct Debit, the other side of SEPA payments.
- **Assistant**: keep the API key in the operating system's keychain; answer questions about the ledger through
  read-only queries.

## Licence

[MIT](LICENSE).
