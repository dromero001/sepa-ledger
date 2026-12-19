# 8. Compose Desktop UI with plain view models over the use cases

- Status: accepted
- Date: 2026-12-19

## Context

The desktop user interface must let a reviewer run every use case (open accounts, add counterparties, create, submit,
export, deliver, settle and reject transfers, read the audit log) without becoming a second home for the business
rules. It also has to be tested: the main flows through the real screens, and the logic behind each screen quickly.

## Decision

- **Compose Multiplatform Desktop 1.13 with Material 3**, light and dark. The `app` module is the only one that knows
  the adapters: `app.wiring.AppContainer` is the composition root (SQLite file in the user's app data folder, the
  pain.001 renderer and file writer, random ids, the system clock, the operating system's user name).
- **One view model per screen**, a plain Kotlin class with a `StateFlow` of immutable state. View models call the use
  cases and queries through `LedgerServices` and contain no business rule: form fields are validated by the domain's
  own parsers (`Iban.parse`, `Money.parse`, `Transfer.checkAmount`...), and commands report the use case's `Outcome`.
  They import nothing from Compose, so they are tested as ordinary objects (an architecture test enforces it).
- **Read side in the application layer**: queries (`ListAccountsQuery`, `AccountStatementQuery`, ...) run in a read
  transaction and are not audited; commands go through the audited `CommandExecutor`.
- **One background thread** (`BackgroundWorker`) runs every use case, so the window never waits for the database and
  commands run in the order the user gave them. Tests use `Worker.Immediate`, which makes them deterministic.
- **Errors are messages, never stack traces**: a broken rule shows its domain message; an unexpected exception shows
  "The operation could not be completed: ..." and is logged. The command has already been rolled back and audited.
- **File dialogs behind an interface** (`FileDialogs`): the screens ask where to deliver a file, the view models
  receive a path. Tests answer with a fake; the Swing implementation is the only untested UI class.
- **The new transfer form keeps its idempotency key** until the transfer is created, so sending the form twice (or
  retrying after a failure) can never create two transfers ([ADR 4](0004-idempotency-keys.md)).
- **Tests**: view model tests on the in-memory adapters; Compose UI tests (`runDesktopComposeUiTest`, headless) for
  the main flows; the README screenshots are rendered by the same test API from the real screens
  (`./gradlew renderScreenshots`), so they cannot drift from the application.

## Consequences

- The screens are thin: a reviewer reads a composable for layout and a view model for behaviour.
- A slow disk cannot freeze the window, and the single worker removes any question of concurrent commands from the UI.
- The UI module has its own coverage rule (90% of lines) instead of the core's 95%, because composables have many
  small presentational branches; the entry point and the Swing dialogs are excluded because they need a display and a
  person.
