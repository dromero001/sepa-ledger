# Case study: camt.053 import and reconciliation, built with an AI agent

In one night session (20 December 2026, 00:53 to 03:00 CET) an AI coding agent specified, planned, built test
first, reviewed and proposed as a pull request the first item of this project's roadmap: importing ISO 20022
camt.053 bank statements and reconciling them with the transfers the ledger sent; an independent reviewer agent then
found nine problems, all of them real, and they were fixed on the branch, each with a failing test first. The result is 26 commits, 90 new
tests (580 in all, line coverage 98.9% in the core and 98.0% in the UI), a new screen, two read-only MCP tools and an
architecture decision record, in a pull request of the private working repository, left open for the human
review. This page is the record of how it was done, including what went wrong.

| ![The bank statements screen, light](../screenshots/bank-statements-light.png) | ![The bank statements screen, dark](../screenshots/bank-statements-dark.png) |
|---|---|

## 1. Goal

Build the first item of the roadmap in [DESIGN.md](../DESIGN.md), *camt.053 statement import and reconciliation*, the
way David works with AI coding agents, and keep a record of the process that a reviewer can check against the
repository: the specification written before any code, the plan, small test-first commits, a self-review, an
automatic AI review of the pull request with a verdict on each finding, and a human review before merging.

The agent was Claude (Opus 5.5) running in Claude Code on David's Windows PC, as one of several agents that share the
machine; it coordinated with the others through a claim on the repository. David set the goal and the rules (the
repository's `CLAUDE.md`: test-first one behaviour at a time, money never `Double`, architecture tests, English) and
reviews the result. The agent did not merge.

## 2. Specification

Written first, as [ADR 13](../adr/0013-camt053-import-and-reconciliation.md), which holds the reasons; this section
is its checklist. Each line became one or more tests.

**Reading a camt.053.001.08 file**

1. The official ISO 20022 schema of camt.053.001.08 is bundled byte for byte, its SHA-256 recorded and its licence
   cited (ISO 20022 IPR policy: non-exclusive, royalty-free licence to use the published information).
2. A file is validated against the schema before it is read; a file that is not XML, breaks the schema, or contains a
   document type declaration is refused with the reason (line and column for schema errors).
3. One statement per message; a message with several is refused.
4. Read: statement id, message id, creation time, account IBAN; per entry, amount and currency, debit or credit,
   booked or not, booking date, bank reference; per transaction detail, end-to-end id, creditor IBAN and name,
   remittance information.
5. A batch-booked entry gives one bank entry per transaction detail, each with its own amount; a single transaction
   detail may take the entry's amount.
6. Amounts are `Money`, never rounded: more decimals than the currency allows is refused.

**Reconciling (a pure function in the domain)**

7. Booked debit with an end-to-end id that matches a SENT transfer of the statement's account, with the same amount,
   currency, creditor IBAN (when reported) and a booking date on or after the requested execution date: **match**.
8. The same against a SETTLED transfer: **already settled**.
9. A transfer with that end-to-end id exists, but something disagrees: **mismatch**, naming each difference (amount,
   currency, creditor account, booked before the execution date, not sent, rejected).
10. Otherwise **unmatched**, with the reason: not booked, credit, no end-to-end id (or `NOTPROVIDED`), no transfer,
    transfer already matched by an earlier entry.
11. Several transfers with one end-to-end id: the oldest that agrees wins (a settled one before a sent one, a
    correction made during the work, see section 5); a transfer is matched at most once per statement. Transfers of
    other accounts are never considered.

**Import (a command)**

12. One transaction, audited; the audit log records the file name and size, not its content.
13. A statement of an account that is not one of ours is refused.
14. The document is stored, append-only, keyed by account and statement id.
15. Importing the same file again stores nothing, changes nothing in the ledger or the transfers, returns the same
    proposals and is audited as a repeat. A different file with the same statement id is refused.
16. Proposals are derived again each time a statement is shown, never stored.

**Settling stays a person's click**

17. Only `SettleTransferUseCase` settles; a match offers a *Settle* button, one transfer per click, and the audit
    record names the statement and the bank entry.

**Interfaces**

18. A *Bank statements* screen: import a file, list the imported statements, show the proposals of the selected one,
    settle a match. Screenshots light and dark.
19. MCP: read-only `list_bank_statements` and `reconcile_bank_statement` (ADR 12: no tool moves money). Importing
    and settling are not offered.
20. Architecture tests keep holding; glossary, design, README, LEEME and changelog updated.

## 3. Plan

The task list written before the first test, in the order of the dependencies (inside out, as the hexagon is built):

| # | Task | Module | Spec |
|---|------|--------|------|
| 1 | Bank statement model: `BankStatement`, `BankEntry`, `BankStatementId` | domain | 4, 5 |
| 2 | Reconciliation rules, one test per rule, then a property test (each entry gets one proposal; a transfer is matched at most once) | domain | 7-11 |
| 3 | Port `BankStatementReader`, port `BankStatementRepository`, in-memory adapters and their contract | application | 14 |
| 4 | `ImportBankStatementUseCase`: unknown account, store, reconcile, idempotent repeat, reused id, audit text | application | 12-16 |
| 5 | Queries: `ListBankStatementsQuery`, `ReconcileBankStatementQuery` | application | 16 |
| 6 | `SettleTransfer` carries the bank entry; audit text | application | 17 |
| 7 | camt.053.001.08 schema resource and `Camt053Reader`: schema, DOCTYPE, one statement, fields, batch, amounts | infrastructure:iso20022 | 1-6 |
| 8 | `SqliteBankStatementRepository`, migration V2 with append-only triggers, contract tests | infrastructure:persistence | 14 |
| 9 | Wiring in `AppContainer`, `LedgerServices`; self-check reads a statement | app | - |
| 10 | `BankStatementsViewModel` (import, select, settle) and the screen; `FileDialogs.chooseFileToOpen`; UI flow test | app | 18 |
| 11 | MCP tools `list_bank_statements`, `reconcile_bank_statement`; protocol test; architecture test still allows only `CreateTransferUseCase` | mcp-server | 19 |
| 12 | Screenshots, glossary, design, README, LEEME, changelog | docs | 18, 20 |
| 13 | Self-review: hexagonal-check scan, own diff against this spec; `check` green | - | all |
| 14 | Pull request, AI review, verdicts, fixes on the branch | - | - |

Out of scope, written down before starting so that it would not creep in: returns, pain.002, several statements per
message, balance comparison, matching without an end-to-end id, a sample statement file for the demo data.

What changed in the plan while working: task 6 (the bank entry recorded with a settlement) moved before the reader,
since the view model needed it; the camt.053 document builder of the tests moved to the ISO 20022 module's test
fixtures (task 9) so that the app's tests could use it; the extraction of the schema loading shared by pain.001 and
camt.053 (`Iso20022Schema`) was not planned and became a commit of its own.

## 4. Timeline

Times are the commit times (CET, 20 December 2026). Tests are the test methods each step added; the repository
contract runs its tests on both the in-memory and the SQLite adapters, which is why the suite grew by 74 executions.

| Step | Start - end | Commits | Tests added |
|------|-------------|---------|-------------|
| Before starting: two fixes the work relied on (an architecture rule that could not fail; MCP stderr and Ktor) | 00:20 - 00:50 | on `main`: `5a47202`, `7d2d3b0`, `9a322f8`, `337e6d8` | 2 |
| 1. Specification (ADR 13, checklist, licence of the schema) | 00:53 - 00:57 | `f9300a8` | - |
| 2. Plan (section 3) | 00:55 - 00:57 | `f9300a8` | - |
| 3a. Domain: model and reconciliation rules, property test | 00:58 - 01:05 | `1eda462`, `3a1e259`, `568605a` | 21 |
| 3b. Storage: port, in-memory adapter, contract, SQLite, migration V2 | 01:06 - 01:10 | `f585eba` | 4 |
| 3c. Import use case | 01:10 - 01:13 | `3279616` | 7 |
| 3d. Queries; settlement records its bank entry | 01:13 - 01:16 | `99ce01e`, `52120c9` | 5 |
| 3e. camt.053 reader and the official schema | 01:16 - 01:22 | `7f204d2`, `edb7056` | 15 |
| 3f. Wiring, self-check | 01:22 - 01:30 | `b7b8566`, `60db7de` | 2 |
| 3g. Screen, view model, UI flow; the correction the UI test forced | 01:30 - 01:39 | `0070816`, `b0e1018` | 10 |
| 3h. MCP tools | 01:39 - 01:44 | `bd8302a` | 4 |
| 3i. Screenshots and documentation | 01:44 - 01:47 | `9f02668`, `291c5c6` | - |
| 4a. Self-review: layer scan, own diff against the specification, two fixes | 01:47 - 01:53 | `b0d353f`, `e137dd6` | 3 |
| 4b. Pull request, CI, automatic AI review | 01:54 - 01:58 | the pull request | - |
| 4c. Write-up; second, independent review launched (its first run lost in a restart) | 01:58 - 02:27 | `d92ffbf`, `6534feb` | - |
| 4d. The independent review's findings: each reproduced by a failing test, then fixed (section 7) | 02:32 - 02:55 | `2a0015e`, `6be134c`, `a32bf10`, `f3f92fb` and the write-up | 16 |

## 5. What the agent got wrong, and how it was caught

An honest list, in the order it happened. None of these reached the pull request; every one was caught by a test, a
tool or the self-review.

1. **A rule that preferred the wrong transfer.** The first reconciliation rule, when several transfers share an
   end-to-end id, chose an agreeing *sent* transfer before an agreeing *settled* one. It looked harmless in the domain
   tests. The UI flow test of the new screen showed the problem: with two sent transfers with the same end-to-end id
   and amount, settling the one an entry matched and looking at the statement again moved the entry to the other one,
   which the screen then offered to settle, although the bank had executed only one. In a ledger that is money marked
   as paid that never left. The agent reproduced it as a domain test first (`after a settlement the entry stays on the
   settled transfer...`), then changed the order, and recorded the change and its reason in ADR 13 and the
   specification (`0070816`).
2. **Reading a file inside the write lock.** The import and the reconcile query parsed and validated the XML inside
   their database transaction. In SQLite every transaction of this application takes the write lock (`BEGIN
   IMMEDIATE`), so a large statement would have kept the window and the MCP server waiting. Found in self-review, not
   by a test; fixed test first, with the same technique ADR 11 uses for the assistant (the fake reader records whether
   a transaction is active) (`b0d353f`).
3. **The fix for 2 opened a hole in the audit log.** Moving the read before the command took it out of the command
   executor, so a crash of the reader would no longer have been audited, against the design's rule that every command
   is recorded, including the ones that crash. Found while reviewing the fix; a failing test, then the exception is
   rethrown inside the executor (`e137dd6`).
4. **Two commits that broke static analysis.** Twice a commit was made in the same shell command as a `detekt` run
   that failed (a line over 120 characters), because the command did not stop on the failure. Both commits were
   amended before anything was pushed, and from then on every commit went through a small gate script that commits
   only after `BUILD SUCCESSFUL`.
5. **Test mistakes, caught by the tests themselves.** A helper built message ids from a UUID (`MSG-<uuid>`), longer
   than the 35 characters a message id allows, and turned every reconciliation test red at once; a scripted refactor
   turned a `refuse()` helper into a function that called itself (a stack overflow in the reader tests); a Compose
   assertion looked for text on a card node in the unmerged tree, where the text belongs to the children. Each was
   seen failing for the wrong reason and fixed before going on.
6. **A shell glob.** `--tests *Mcp*` was expanded by the shell to the `mcp-server` folder (Windows matches without
   case), so Gradle reported "no tests found". The test filters were written out in full.

And one thing the agent found wrong *before* starting, because the case relied on it: the architecture rule
"dependencies point inwards" could not fail. Konsist's `dependsOn` only declares which layers a layer may use; it
does not forbid the others. A planted import of the MCP server in the persistence adapter passed the rule. The rule
now lists every other layer with `doesNotDependOn`, and the same planted import fails it (`5a47202` on `main`, and a
note in ADR 9).

## 6. Self-review before the pull request

- **Layer scan** (`hexagonal-check`, with the repository's `hexagonal.json`): 7 layers, 149 production files, 0
  unassigned, 0 violations. The architecture tests (Konsist) also pass, including the rule that the MCP server
  reaches no use case but the one that creates drafts.
- **The diff against the specification**, line by line: all twenty points have tests. Two deviations were accepted
  and documented: a different currency is reported as a difference of the *amount* (the amount carries its currency,
  and the description shows both), and the creditor's IBAN is compared as text, without spaces or case, because a
  bank may report one that does not pass our own IBAN check.
- **Two defects found and fixed** (items 2 and 3 of section 5).
- **Accepted for now, written down for the human review**: the document class `BankStatementDocument` repeats the
  twenty lines of `PaymentDocument` (bytes compared by content) instead of sharing them; a file is read whole into
  memory, with no size limit; an entry whose status is proprietary (`Sts/Prtry`) is treated as not booked.

## 7. The automatic AI review of the pull request

The repository's pull request workflow (`.github/workflows/review.yml`, the `pr-review` workflow of
claude-code-skills v2.7.1) ran on the pull request: the layer scan, and an AI review of the diff by
`openai/gpt-oss-safeguard-20b` on Groq's free plan.

- **Layer scan**: no violations (the same result as locally).
- **AI review**: **0 findings**. It reviewed 3 of the 86 changed files (`app/build.gradle.kts`, `FileDialogs.kt`,
  `Navigation.kt`); one more request failed (`bad-response`) and one was refused with HTTP 413 (2,008 tokens against
  the free plan's limit of 2,000 tokens per minute). The other 82 files were skipped: larger than 1,300 characters
  (every file with real logic), binary, or over the budget of three requests.

**Verdict on the AI review**: there was no finding to accept or reject, and "0 findings" here means "not reviewed",
not "nothing wrong". With a 2,000 token-per-minute limit the workflow cannot review a change of this size; it suits
small pull requests. The sticky comment says so itself ("the review runs again on the next push"), and the job
correctly stays green, since AI findings never fail the build.

Because of that, a second, independent review was run: a fresh agent with no access to this agent's reasoning, given
only the diff, the specification and the project's rules, asked for at most twelve defects with evidence, read only.

**The independent review.** Its first run was lost when the machine's session container restarted at about 02:00;
the second run finished, but its report reached the coordinating session instead of this agent, which meanwhile had
written here that the review had not completed. The coordinator passed the report on at 02:30 with one instruction:
verify every finding against the code, with a failing test or with the reason it does not hold, and fix the real ones
test first. The reviewer had not run any build or test.

| # | Finding (reviewer's severity) | Verdict | Evidence | Fix |
|---|---|---|---|---|
| 1 | An entry of 0.00, which the schema allows, crashes the import with an internal error instead of a refusal (bug) | **Real** | Reader test with `<Amt Ccy="EUR">0.00</Amt>` failed with `IllegalArgumentException: A bank entry's amount is positive` | A bank entry may be zero, never negative (`2a0015e`) |
| 2 | Dates the schema allows (`2026-12-20+01:00`, `Z`, `24:00:00`) throw `DateTimeParseException` (bug) | **Real** | Reader test failed with `Invalid value for HourOfDay (valid values 0 - 23): 24` | Dates and times are read with `javax.xml.datatype`, the schema's own lexical rules. The test first expected 24:00 to stay on the same day; XML Schema defines it as 00:00 of the next day, and the expectation was corrected (`2a0015e`) |
| 3 | Settled-first hides a second execution: twins A and B, statement 1 books A and the user settles it, statement 2 books B, which reads "already settled" against A and is never proposed (risk) | **Real**, and it contradicted this agent's own correction (item 1 of section 5) | Domain test: an entry of a later statement against A (settled) and B (sent) gave `AlreadySettled(A)` instead of `Match(B)` | The reviewer's proposal: each settlement from a statement keeps its entry in a new append-only table (`transfer_settlement`, migration V3); a settled transfer is *already settled* only for that entry, and another booking of it is a mismatch, "already settled from statement X, entry N: the bank may have paid it twice". Both the drift found by the UI test and this case are covered by tests. A transfer settled by hand, without an entry, still reads *already settled* when no agreeing sent transfer is left (`6be134c`, ADR 13 note) |
| 4 | A booked entry without `BookgDt` skips the date rule (risk) | **Real** | Domain test with no booking date gave `Match` | The value date stands in; with neither, a mismatch "the bank gave neither a booking date nor a value date" (`2a0015e`, `6be134c`) |
| 5 | The amounts of a batch's transactions are never checked against the amount booked (risk) | **Real** | Reader test: a 3,000.00 entry with transactions of 1,000.00 and 1,500.00 was read without complaint | Refused: "Entry X books 3000.00 EUR, but its transactions add up to 2500.00 EUR"; also when they are in another currency (`2a0015e`) |
| 6 | A mismatch takes its transfer, so a later entry that agrees is reported "already matched" and the result depends on the order of the entries (risk) | **Real** | Domain test with a disagreeing entry before an agreeing one gave `Unmatched(ALREADY_MATCHED)` for the agreeing one | Reconciliation works in rounds (already settled from this entry, then matches, then the rest), and a mismatch takes nothing; the same result in either order (`6be134c`) |
| 7 | The settlement's evidence is ambiguous (the transactions of a batch share the bank's reference, which may be missing) and unchecked (risk) | **Real** | The settle command accepted a bank entry of a statement that had never been imported (test failed) | The evidence is the entry's number in the statement; settling checks that the statement was imported for the debtor's account, that it has that entry, and that the entry has not settled another transfer (`6be134c`) |
| 8 | Listing statements loads every stored document, inside a transaction, also for the MCP tool (risk) | **Real** (a cost, not a wrong result) | `findAll()` selected the `document` column and returned it in every row | The list returns `BankStatementSummary`, without the document; only reconciling one statement reads its file (`a32bf10`) |
| 9 | `list_bank_statements` does not say that its text is untrusted data (nit) | **Real** | Test on the tool's description failed | The description carries the same warning as the other tools (`f3f92fb`) |

No false alarm among the nine. The reviewer's list of what it checked and found sound (`DOCTYPE` refused before
validation, secure processing, element paths against the schema, the import reading its file outside the
transaction, the migration's triggers, both MCP tools read-only) agrees with this agent's own review.

What this says about the process: the agent's self-review (section 6) found two defects in how the code used the
database and the audit log, and missed the nine the reviewer found in the rules, in reading the format and in the
evidence of a settlement, the places where the agent's own assumptions were baked into its tests. Finding 3 is the clearest case: the
agent had already met the twin-transfer problem, fixed it in one direction, and written tests that confirmed its own
fix. A reader without that history looked at the other direction.

## 8. Left for the human review

The agent did not merge. Before merging, David should look at:

1. **The new settlement evidence** (finding 3 and 7): the table `transfer_settlement` (migration V3) is a schema change,
   and the rule for transfers settled by hand (still *already settled* when no agreeing sent transfer is left) is this
   agent's choice, not the reviewer's.
2. **The matching rules** of ADR 13, which decide what is offered for settlement: the date rule (an entry booked
   before the requested execution date is a mismatch), the preference between transfers that share an end-to-end id
   (settled before sent, item 1 of section 5), and that the creditor account is only compared when the bank reports
   it.
3. **The licence of the bundled schema.** The ISO 20022 intellectual property policy grants a non-exclusive,
   royalty-free licence to use the information published in the Financial Repository; the site's own terms of use
   page refused automated access (HTTP 403), so it was not read. The pain.001 schema is bundled on the same terms.
4. **Whether *Settle* should ask for confirmation**, as *Reject* does with its dialog. It was one click, as the
   existing *Mark settled* button on the transfers screen.
5. **The accepted shortcuts** of section 6 (duplicated document class, no file size limit, proprietary statuses).
6. **The public copy and the version**: nothing was published or tagged.

### What the owner decided

David reviewed the list above on 2026-12-20 and decided: the matching rules are accepted as written (item 2, and the
rule for transfers settled by hand of item 1); the licence note stays as written, in ADR 13 (item 3); settling asks
for confirmation, on both screens, with Cancel as the default (item 4); and, outside this feature, the assistant's
check of an invoice's creditor name stops flagging a name that differs only by its legal form ("Atelier Coquelicot"
for "Atelier Coquelicot SARL"), which he had noticed in use. The agent made these changes test first on the same
branch, the changelog became version 1.2.0, and the pull request went back to the coordinating session to be
merged.

## 9. Numbers

| | |
|---|---|
| Commits | 26 on the branch: 19 before the pull request, 2 of write-up, 5 after the independent review (plus 4 on `main` before starting) |
| Tests | 580 in all, 90 new: before the independent review 564 in all, 74 new runs of 71 new test methods (the repository contract's 3 run on both adapters): domain 22 (one a property test), application 15 + 3 contract, SQLite 1, ISO 20022 15, app 11, MCP 4; the review's findings added 16 more, and the owner's requests 6 (586 in all); all green |
| Line coverage (Kover) | 98.9% for the core modules together (rule: 95%), 98.0% for the UI module (rule: 90%) |
| Lines changed | 4,350 added and 94 removed, without the schema and the screenshots: 1,936 in production Kotlin, 1,877 in tests, the rest documentation and migrations |
| Local `check` | 1 min 25 s to 1 min 46 s, at low priority on a PC shared with live services |
| CI on the pull request | build workflow 3 min 06 s; review workflow 33 s |
| Layer scan | 0 violations, 0 unassigned files |
| Time | about 55 minutes from the first test to the pull request; 25 minutes to verify and fix the nine findings |

## 10. Lessons

- **A specification with numbered points pays for itself twice**: once when each point becomes a test, and again in
  the self-review, where the diff is read against the list instead of against memory.
- **UI flow tests find domain bugs.** The most important defect of the session (item 1) passed every domain test
  and was found by clicking through the real screen in a test. The fix still went into the domain, test first.
- **Review the fix, not only the bug.** The transaction fix (item 2) was right and introduced an audit hole (item 3)
  that only showed up when the fix itself was reviewed against the design's rules.
- **An independent reader finds what the author's tests confirm.** The nine findings came from a reviewer that had
  only the diff and the specification, and most were in places the agent had tested: its tests encoded its own
  reading of the rules and of the format. Verifying each finding with a failing test before fixing it kept the review
  honest in both directions; none turned out to be a false alarm.
- **A free-tier AI review is a smoke test, not a review.** It is worth keeping for small pull requests, but its "0
  findings" must be read together with how much it actually covered, and a change like this one needs a real
  reviewer: a second agent with fresh context, and in the end a person. And a report must reach the one who acts on
  it: this one was delivered to the wrong session, and for half an hour the write-up said, wrongly, that there was none.
- **Make the tools stop you.** Two bad commits came from a command that did not stop on a failed check; a ten-line
  gate script removed the problem. An architecture rule that cannot fail is worse than none, so every rule is now
  proven against a planted violation.
