# 1. Hexagonal architecture enforced by Gradle modules

- Status: accepted
- Date: 2026-12-19

## Context

The application has rules that must hold whatever the user interface or the storage does: money never goes out of
balance, transfers only move along their state machine, every command is audited. Those rules have to be testable in
milliseconds, without a database or a window, and the code that holds them must not be able to reach for one by
accident.

## Decision

Ports and adapters (hexagonal architecture), with each layer in its own Gradle module so that the build, not a
convention, enforces the direction of the dependencies:

| Module                       | Contains                                                         | Depends on    |
|------------------------------|------------------------------------------------------------------|---------------|
| `domain`                     | Money, IBAN, BIC, journal entries, the transfer state machine    | nothing       |
| `application`                | use cases, ports (repositories, transactions, ids, audit, files) | `domain`      |
| `infrastructure:persistence` | SQLite adapters of the repository and transaction ports          | `application` |
| `infrastructure:iso20022`    | pain.001.001.09 writer, the adapter of the payment file port     | `application` |
| `app`                        | the Compose Desktop UI and the wiring (phase 2)                  | all of them   |

Business rules return a typed `Outcome` (success or a sealed error with a readable message) instead of throwing;
exceptions are kept for bugs and infrastructure failures. Commands are plain data classes with already-validated
domain types ("parse, don't validate"), so a use case only checks the rules that need state.

The test fixtures of `application` hold in-memory adapters and a repository contract: an abstract test that both the
in-memory and the SQLite repositories run, so the fast use-case tests and the real adapters cannot drift apart.

## Consequences

- `domain` compiles without any library besides the Kotlin standard library and the JDK; importing JDBC or an XML API
  there is a compile error.
- Every use case is tested with in-memory adapters, and the infrastructure only needs integration tests for its own
  concern.
- More modules and more types than a single-module app, which is the price of the boundaries being checked by the
  compiler.
