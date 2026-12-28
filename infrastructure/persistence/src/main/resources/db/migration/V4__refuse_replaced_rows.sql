-- INSERT OR REPLACE deletes the row in its way without firing its delete trigger (SQLite does so only when recursive
-- triggers are on), so an append-only table could be rewritten by plain SQL. These triggers run before the conflict is
-- resolved and refuse the new row instead, on every unique key: a row that exists stays as it is.

CREATE TRIGGER journal_entry_is_never_replaced
    BEFORE INSERT ON journal_entry
    WHEN EXISTS (SELECT 1 FROM journal_entry WHERE id = NEW.id OR rowid = NEW.rowid)
BEGIN
    SELECT RAISE(ABORT, 'this journal entry already exists');
END;

CREATE TRIGGER posting_is_never_replaced
    BEFORE INSERT ON posting
    WHEN EXISTS (SELECT 1 FROM posting WHERE (entry_id = NEW.entry_id AND line = NEW.line) OR rowid = NEW.rowid)
BEGIN
    SELECT RAISE(ABORT, 'this posting already exists');
END;

CREATE TRIGGER audit_record_is_never_replaced
    BEFORE INSERT ON audit_record
    WHEN EXISTS (SELECT 1 FROM audit_record WHERE sequence = NEW.sequence)
BEGIN
    SELECT RAISE(ABORT, 'this audit record already exists');
END;

CREATE TRIGGER transfer_is_never_replaced
    BEFORE INSERT ON transfer
    WHEN EXISTS (SELECT 1 FROM transfer
                 WHERE id = NEW.id OR idempotency_key = NEW.idempotency_key OR rowid = NEW.rowid)
BEGIN
    SELECT RAISE(ABORT, 'this transfer or its idempotency key already exists');
END;

CREATE TRIGGER payment_message_is_never_replaced
    BEFORE INSERT ON payment_message
    WHEN EXISTS (SELECT 1 FROM payment_message WHERE message_id = NEW.message_id OR rowid = NEW.rowid)
BEGIN
    SELECT RAISE(ABORT, 'this payment message already exists');
END;

CREATE TRIGGER bank_statement_is_never_replaced
    BEFORE INSERT ON bank_statement
    WHEN EXISTS (SELECT 1 FROM bank_statement
                 WHERE (account_id = NEW.account_id AND statement_id = NEW.statement_id) OR sequence = NEW.sequence)
BEGIN
    SELECT RAISE(ABORT, 'this bank statement already exists');
END;

CREATE TRIGGER transfer_settlement_is_never_replaced
    BEFORE INSERT ON transfer_settlement
    WHEN EXISTS (SELECT 1 FROM transfer_settlement
                 WHERE transfer_id = NEW.transfer_id
                    OR (account_id = NEW.account_id AND statement_id = NEW.statement_id
                        AND entry_number = NEW.entry_number)
                    OR rowid = NEW.rowid)
BEGIN
    SELECT RAISE(ABORT, 'this settlement already exists');
END;

-- The bank's own reference (AcctSvcrRef) of the entry a transfer was settled from: another statement that repeats the
-- entry repeats it too, which tells the same booking from a second payment. Null for the settlements made before.
ALTER TABLE transfer_settlement ADD COLUMN bank_reference TEXT;
