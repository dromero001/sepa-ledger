-- Bank statements (camt.053) imported from the bank, kept exactly as received (ADR 13). Their reconciliation is
-- derived every time it is shown, so only the document and what identifies it are stored. A statement is identified
-- by the bank per account, so the same account and statement id can be imported only once.

CREATE TABLE bank_statement
(
    sequence          INTEGER NOT NULL PRIMARY KEY,
    account_id        TEXT    NOT NULL REFERENCES own_account (id),
    statement_id      TEXT    NOT NULL CHECK (length(statement_id) BETWEEN 1 AND 35),
    message_id        TEXT    NOT NULL,
    created_at        TEXT    NOT NULL,
    imported_at       TEXT    NOT NULL,
    file_name         TEXT    NOT NULL,
    number_of_entries INTEGER NOT NULL CHECK (number_of_entries >= 0),
    document          BLOB    NOT NULL,
    UNIQUE (account_id, statement_id)
) STRICT;

CREATE TRIGGER bank_statement_is_append_only_on_update
    BEFORE UPDATE ON bank_statement
BEGIN
    SELECT RAISE(ABORT, 'bank statements are append-only');
END;

CREATE TRIGGER bank_statement_is_append_only_on_delete
    BEFORE DELETE ON bank_statement
BEGIN
    SELECT RAISE(ABORT, 'bank statements are append-only');
END;
