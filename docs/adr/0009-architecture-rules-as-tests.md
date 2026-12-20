# 9. Architecture rules as tests

- Status: accepted
- Date: 2026-12-19

## Context

The Gradle modules ([ADR 1](0001-hexagonal-modules.md)) stop a module from compiling against one it does not declare,
but they cannot say which JDK packages the domain may use, that view models stay free of the UI framework, or that
every use case is audited. A review found no violation, but a rule that only lives in a reviewer's head is not a rule.

## Decision

A separate module, `architecture-tests`, checks the sources of every module with [Konsist](https://docs.konsist.lemonappdev.com/)
and runs with `./gradlew check`. It depends on no other module: it reads the code as written.

Dependency rules (`LayersTest`):

- Dependencies point inwards: domain depends on nothing; application on the domain; each adapter on the application
  and the domain; the app on all of them.
- The domain imports only its own packages, the Kotlin standard library, `java.math`, `java.time`, `java.util.UUID`
  and `java.util.Currency`.
- The application imports only the domain, itself, the standard library, `java.math`, `java.time`, `java.nio.file`,
  `UUID` and `Currency`: no framework, no JDBC, no XML.
- The adapters do not import each other, nor the app.
- Only the composition root (`app.wiring`) imports adapter classes.

Conventions (`ConventionsTest`):

- A `*UseCase` lives in `application`, takes a `CommandExecutor` (so it is transactional and audited) and has one
  public function, `execute`.
- A `*Query` lives in `application`, takes a `TransactionRunner`, no `CommandExecutor`, and has one public `execute`.
- Ports (repositories and the other driven ports) are in `application.port`; the only classes there are data and enum
  classes that travel through them.
- SQLite adapters are called `Sqlite<Port>` and implement that port.
- Business rule errors are sealed interfaces named `*Error`.
- View models live in `app.ui`, and import neither Compose nor an adapter.
- No property anywhere is a `Double` or a `Float` (money is never floating point, [ADR 2](0002-money-as-bigdecimal.md)).

Each rule was checked to fail on a planted violation before being committed. The first rule was not, and did not
work: Konsist's `dependsOn` only declares which layers a layer may use, it does not forbid the others, so an import of
the MCP server in the persistence adapter passed. The rule now lists every other layer with `doesNotDependOn`, and
the same planted import fails it.

## Consequences

- The architecture is documented in executable form; breaking it fails the build with the rule's name.
- Konsist parses source files, so the tests are fast and need no compiled classes, but they see imports, not calls
  through fully qualified names; the module boundaries of Gradle remain the first line of defence.
