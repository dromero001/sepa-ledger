-- The bank entry a transfer was settled from, when a person settled it from an imported bank statement (ADR 13,
-- note of 2026-12-20). Reconciliation reads it: a settled transfer is "already settled" only for the entry that
-- settled it, so a second booking of it, or the booking of a twin transfer, is never hidden. One entry settles at
-- most one transfer, and a transfer is settled from at most one entry.

CREATE TABLE transfer_settlement
(
    transfer_id  TEXT    NOT NULL PRIMARY KEY REFERENCES transfer (id),
    account_id   TEXT    NOT NULL,
    statement_id TEXT    NOT NULL,
    entry_number INTEGER NOT NULL CHECK (entry_number >= 1),
    FOREIGN KEY (account_id, statement_id) REFERENCES bank_statement (account_id, statement_id),
    UNIQUE (account_id, statement_id, entry_number)
) STRICT;

CREATE TRIGGER transfer_settlement_is_append_only_on_update
    BEFORE UPDATE ON transfer_settlement
BEGIN
    SELECT RAISE(ABORT, 'settlements are append-only');
END;

CREATE TRIGGER transfer_settlement_is_append_only_on_delete
    BEFORE DELETE ON transfer_settlement
BEGIN
    SELECT RAISE(ABORT, 'settlements are append-only');
END;
