# 5. SQLite through plain JDBC, with Flyway migrations

- Status: accepted
- Date: 2026-12-19

## Context

A desktop application needs a database without a server, safe upgrades of its schema, and transactions that cover a
whole use case. The design left open Exposed or plain JDBC.

## Decision

- **SQLite** in a single file, through the `sqlite-jdbc` driver, with foreign keys on, WAL journal,
  `synchronous=FULL` (a committed transaction is on disk) and `BEGIN IMMEDIATE` transactions (the write lock is taken
  at the start, so two writers never deadlock).
- **Plain JDBC** rather than Exposed. The schema is small and stable, the SQL is the interesting part for a reviewer
  (constraints, triggers, the balance query), and the mapping is a handful of lines per table. Exposed would add a
  DSL to learn and a library whose API changed between major versions, for little gain here. A few helpers
  (`update`, `query`, `queryOne`) keep the repositories readable.
- **Flyway** applies versioned migrations (`db/migration/V1__create_schema.sql`) every time the database is opened, so
  upgrading the application upgrades the file.
- **One transaction per use case**: `JdbcTransactionRunner` opens a connection, binds it to the thread, commits when
  the use case returns and rolls back when it throws. Repositories refuse to work outside a transaction, and nested
  transactions are refused too.
- **One transaction per use case**, also when a business rule refuses the command: its transaction is rolled back and
  the refusal is recorded in the audit log in a new one. When a rollback or the audit of a crash fails too, that
  failure is attached to the original exception as suppressed, so the cause is never lost.
- The schema protects the data on its own: `STRICT` tables; `CHECK` constraints (positive amounts in euros, known
  statuses, a reject reason exactly when rejected, a message id once sent, town and country of an address together);
  `UNIQUE` IBANs and idempotency keys; foreign keys; and triggers that keep journal entries balanced and append-only
  (ADR 3), keep the details of a transfer immutable, allow only the transitions of its state machine, forbid deleting
  transfers, and keep exported payment messages immutable except for their delivery (ADR 7). Values are validated
  again when read, and a row that breaks a domain rule raises `CorruptDataException` instead of being loaded.

## Consequences

- The same repository contract tests run against the in-memory adapters and a temporary SQLite file.
- Moving to a server database (PostgreSQL) would mean new adapters and migrations, not changes to the domain or the
  use cases. The SQL is close to standard except for `STRICT` and the trigger syntax.
