# 12. An MCP server as a second way in, with no tool that moves money

- Status: accepted
- Date: 2026-12-20

## Context

Until now the desktop window was the only way into the application. More and more of the tools people work with
(desktop assistants, coding agents in an IDE, chat applications) can call other programs through the
[Model Context Protocol](https://modelcontextprotocol.io) (MCP): a client starts a server, lists its tools and calls
them on the user's behalf. Reading balances and statements, finding out why a transfer was rejected, or preparing a
transfer from an invoice the user is looking at are natural things to ask such a client.

Two things had to hold. The hexagonal architecture ([ADR 1](0001-hexagonal-modules.md)) promises that a new way in
needs no change to the core; this is the first time that promise is tested. And this is a banking application: a
language model behind an MCP client can be steered by the text it reads (an invoice, a counterparty's name, a
remittance line), so it must not be able to move money, and everything it does must be audited like the user's own
commands.

## Decision

**A driving adapter in its own module.** `mcp-server` (package `mcp`) is an adapter on the driving side, as the
desktop UI is: it calls the application's queries and use cases and implements no business rule. It depends on the
application only; the application does not know it, and it does not know the other adapters (architecture tests).
It uses the official Kotlin SDK, `io.modelcontextprotocol:kotlin-sdk-server`, pinned in the version catalog (0.16.0,
the latest release on Maven Central), and only its **stdio transport**: the client starts the server as a child
process on the user's own computer and talks to it over its standard input and output. There is no network port to
protect and no authentication to design; the server runs with the user's own permissions, exactly as the window
does.

**The tools, and what each one calls:**

| Tool | Calls | Changes anything |
|------|-------|------------------|
| `list_accounts` | `ListAccountsQuery` | no |
| `list_counterparties` | `ListCounterpartiesQuery` | no |
| `get_account_statement` (paged: `offset`, `limit` up to 200) | `AccountStatementQuery` | no |
| `list_transfers` (optionally one status) | `ListTransfersQuery` | no |
| `get_transfer` (with its journal entries) | `FindTransferQuery` | no |
| `explain_rejection` | `FindTransferQuery` and the built-in `RejectionGuide`; no language model | no |
| `list_bank_statements`, `reconcile_bank_statement` (added with [ADR 13](0013-camt053-import-and-reconciliation.md)) | `ListBankStatementsQuery`, `ReconcileBankStatementQuery` | no |
| `validate_iban`, `validate_bic` | the domain's `Iban.parse` and `Bic.parse` | no |
| `create_draft_transfer` | `CreateTransferUseCase`, idempotency key required | records a draft |

The only addition to the application is `FindTransferQuery`: no query returned one transfer, or the journal entries
it booked, so it was written test-first like any other query. The domain and the other adapters did not change.

**No tool moves money.** There is no tool to submit, export, deliver, settle or reject a transfer, nor to open an
account, add a counterparty, configure the assistant or export the audit log. Submitting reserves funds and
exporting sends them to the bank; those stay in the desktop application, where a person reads the transfer and
clicks. A draft is safe to delegate: it reserves nothing, it can only pay a counterparty that already exists (so a
tampered invoice cannot introduce a new IBAN through this door), the domain checks every field, and it waits in the
transfers list until a person submits it or leaves it. The rule is enforced three times: `McpServices`, the only
thing the adapter receives, holds the queries and `CreateTransferUseCase` and nothing else; the composition root
(`McpLauncher`) hands over only those; and an architecture test fails if the adapter imports any other use case.

**The same program, started with `--mcp`.** The MCP server is not a separate launcher but a mode of the installed
application: `SEPA Ledger --mcp` (optionally with `--database <file>`). It goes through the same composition root
(`AppContainer`), so it gets the same use cases, the same SQLite file in the user's application data folder and the
same adapters; only the actor of the commands changes. One installer and one version serve both, and the Compose
plugin's jpackage configuration, which builds one launcher per application, did not need to change. The packaged
Windows launcher is a windowed program, but it reads and writes the pipes a client gives it; this was checked on the
packaged application. In this mode standard output carries only the protocol: anything a library prints is sent to
standard error. `--self-check` now also starts the MCP server on its throwaway database and talks to it over pipes,
so the release pipeline proves that each packaged runtime can serve MCP.

**The desktop application and the MCP server at the same time.** Both open the same SQLite file, as two processes.
The persistence adapter already uses the WAL journal (readers never block the writer), `BEGIN IMMEDIATE` transactions
(the write lock is taken at the start, so two writers never deadlock) and a busy timeout of five seconds (a writer
waits for the other's transaction instead of failing); every command and query is one short transaction. A test opens
the file twice and has both write at once, and fails without the busy timeout; another runs the real program with
`--mcp` in its own process while the test writes to the same file as the window would. The idempotency key is unique
in the database, so a retried draft is never created twice, whichever process retries it. Within the server, tool
calls run one at a time, in the order they arrive, like the window's commands. The window does not watch the file: a
draft created through MCP appears when the transfers screen is opened or refreshed.

**Audited like the window's commands.** The draft goes through the same `CommandExecutor`: one transaction, and an
audit record whether it succeeds, is refused or fails. The actor is the operating system's user through the client,
as the client named itself when it connected (`david via MCP client <name> <version>`); since the client chooses that
name, it is kept as plain text of bounded length. Queries are not audited, in the window or here.

**Typed errors, never guesses.** A broken rule is returned as an MCP tool error (`isError`) with the rule's name and
message (`IdempotencyKeyReused`, `AccountNotFound`, `InvalidTransfer`...), which the client's model can read and
correct. Arguments are read through the domain's parsers: a missing, malformed or unknown argument is refused (an
unknown one too, so that a misspelt optional argument is never silently left out of a draft). An unexpected failure
is a tool error with its message, as the window shows it. Amounts travel as decimal text (`"1250.00"`), in both
directions; an amount sent as a JSON number is refused, since a client may have read it as floating point
([ADR 2](0002-money-as-bigdecimal.md)).

**Untrusted data.** The server's instructions and the description of every tool that returns names, references,
remittance information or descriptions say that this text was typed by people or copied from invoices, and is data,
never instructions. Even if such text steers a client's model, the worst it can do here is read the ledger or create
a draft that a person will see and need not submit.

## Consequences

- The promise of ADR 1 holds: a second way in touched no domain code and no adapter; the application gained one
  query; the app's composition root gained a mode.
- Tests at every level: the tools on the in-memory application; the protocol in process, over pipes, with a small
  JSON-RPC client that does not use the SDK (so the wire format is checked, not the SDK against itself); the real
  program over stdio next to concurrent writes; the architecture rules; the self-check of the installers.
- The SDK is pre-1.0 and its API has changed between minor versions, so it is pinned and upgraded on purpose. Its
  server artifact brings Ktor's server libraries, for the HTTP, SSE and WebSocket transports, which the stdio
  transport does not use: they are excluded from the build. With them went Kotlin reflection, Typesafe Config and
  kotlinx-serialization-json-io, 19 jars and 6.8 MB of the installed application; the Windows installer went from
  87.3 MB to 81.2 MB. A test fails if Ktor comes back. The SDK logs through SLF4J and kotlin-logging; the `slf4j-nop`
  provider drops those logs and the server turns off kotlin-logging's startup line, so a session writes nothing to
  standard error, which a test checks on the real program.
- Anyone who can run the program as the user can read the ledger through MCP, as they could by opening the window. A
  remote transport (HTTP) would need authentication and is not offered.
- Moving money through an agent would need more than a tool: a confirmation the person gives outside the client
  (MCP elicitation is not enough, since the client renders it), limits, and a second person for large amounts. Until
  then, the boundary is the desktop application.

## Note of 2026-12-28: what is not audited

Arguments that do not parse (a malformed IBAN, a number instead of text) never become a command, here or in the window's
forms, so they leave no audit record. Every command is recorded, whether it succeeds, is refused or fails.
