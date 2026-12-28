# 14. Two more endings: discarded drafts and returned transfers

- Status: accepted
- Date: 2026-12-28

## Context

A transfer ended as SETTLED or REJECTED. Two ordinary things had no place. A draft made by mistake, by a person or by
an MCP client, stayed on the list for ever, one click away from being submitted. And in SEPA a payment that was executed
can still come back: the creditor's bank cannot apply it (the account is closed, say) and sends a *return* within three
banking days, or later if the debtor's bank recalls it. The money was in the bank account and not in the ledger.

## Decision

**DRAFT → DISCARDED.** `DiscardDraft` books nothing, since nothing had moved. The transfer is kept, not deleted, and its
idempotency key stays used: a client that repeats its request gets the discarded transfer back instead of a new one.
Only a draft can be discarded: once funds are reserved, giving up a transfer is a rejection, with its reversal.

**SETTLED → RETURNED.** `ReturnTransfer` records the reason (the same ISO 20022 codes as a rejection) and books a new
entry from *external* to the debtor's account. It does not reverse the settlement: the settlement was true, the money
did leave, and the ledger says when each thing happened. SETTLED is therefore not final any more.

**From a bank statement.** A camt.053 entry is a return when it is a booked credit with return information (`RtrInf`).
It is matched in rounds of its own, with the rules of the payments ([ADR 13](0013-camt053-import-and-reconciliation.md)):
end-to-end id, amount and date, one transfer per entry, the same booking recognised in other statements by the bank's
reference. A statement can show both the payment and the return of a transfer, so each has its own evidence, in the new
table `transfer_return`. As with settlements, it is only a proposal: a person confirms it, with the bank's reason
already chosen, and the command checks the proposal again. A credit without return information is still left alone,
even with the end-to-end id of a transfer of ours: customers reuse references.

**A return of a transfer that is not settled here** (the statement that shows the payment has not been used yet) is a
mismatch that says so. Settling it first keeps one order of events in the books and on the list.

**No MCP tool for either.** A return moves money in the ledger, and discarding is a decision of the person who reviews
the drafts. The tools show both endings.

**The migration edits the schema text.** The statuses are in a CHECK, which SQLite cannot alter. The usual way, copying
the table, means dropping the original, with rows of four tables pointing at it and foreign keys that cannot be turned
off inside a transaction. V5 replaces the text of the constraint in `sqlite_schema` instead, which SQLite documents for
changes that do not affect how rows are stored, in one transaction with the rest. A test migrates a version 1.3 ledger
with data while another program has it open, and checks its integrity, its rules and the new endings.

## Consequences

- The invariants hold with the new commands in the property-based test: the ledger balances, *external* holds exactly
  what is settled and not returned, and a returned transfer has three entries.
- A return is always of the whole amount. A bank that keeps a fee from it shows up as a mismatch of amount, which the
  ledger cannot book yet.
- Recalls asked by us (camt.056) are not covered: only their result, when the money arrives.
