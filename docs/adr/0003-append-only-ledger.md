# 3. Append-only double-entry ledger with derived balances

- Status: accepted
- Date: 2026-12-19

## Context

A bank must be able to explain every balance: which movements produced it, when and why. Mutable balances and edited
movements make that impossible.

## Decision

- Every movement of money is a `JournalEntry` of two or more postings whose amounts sum to zero (positive = debit,
  negative = credit). Its constructor is private: the only factories, `create` and `move`, return an error for an
  unbalanced entry, an entry with fewer than two postings, a zero posting or mixed currencies. An unbalanced entry
  cannot exist in memory.
- The ledger has three internal accounts so that every movement has a counterpart: *opening balance equity*,
  *SEPA clearing* (funds reserved for transfers in flight) and *external* (funds that have left our books).
- A transfer books: on submit, debtor account to SEPA clearing; on settlement, SEPA clearing to external; on
  rejection, a **reversal** of the reservation, which points back to it and restores the funds.
- Balances are never stored: they are the sum of the postings of an account, computed on demand (an index on
  `posting(ledger_account, currency)` keeps it cheap).
- The database enforces the same rules on its own, even against SQL that bypasses the application. The postings of an
  entry are inserted before its header (the foreign key from posting to entry is deferred to the commit), so a trigger
  on the header refuses an entry with fewer than two postings or whose postings do not sum to zero, and another
  refuses postings for an entry that is already booked. Triggers abort any `UPDATE` or `DELETE` on `journal_entry`,
  `posting` and `audit_record`.

## Consequences

- The sum of the balances of all ledger accounts is always zero; a property-based test runs random sequences of
  commands and checks this, together with "no account is overdrawn" and "SEPA clearing holds exactly the funds of the
  submitted and sent transfers".
- Corrections leave a trail: a rejected transfer has two entries that cancel out.
- Computing a balance is a `SUM` over the account's postings. For a desktop ledger this is fast; a high-volume system
  would add periodic balance snapshots, themselves derived from the postings.

## Note of 2026-12-28: rows cannot be replaced either

A review showed that `INSERT OR REPLACE` rewrote audit records, journal headers and transfers: SQLite removes the row in
the way without firing its delete trigger. Migration V4 adds a trigger before every insert into the append-only tables
that refuses a row whose key, any unique key, already exists.
