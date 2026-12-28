-- Two more endings for a transfer: a draft can be DISCARDED, and a settled transfer RETURNED by the creditor's bank with
-- the reason it gives.

ALTER TABLE transfer ADD COLUMN return_reason TEXT CHECK ((status = 'RETURNED') = (return_reason IS NOT NULL));

-- SQLite has no ALTER for a CHECK. Copying the table would mean dropping the original with its foreign keys and triggers;
-- the constraints only validate new rows and are not part of how rows are stored, so their text is replaced in the
-- schema, the procedure SQLite documents for this case (https://www.sqlite.org/lang_altertable.html#otheralter). It is
-- all one transaction, and the triggers created below make every open connection read the schema again.
PRAGMA writable_schema = ON;
UPDATE sqlite_schema
SET sql = replace(replace(sql,
    '(''DRAFT'', ''SUBMITTED'', ''SENT'', ''SETTLED'', ''REJECTED'')',
    '(''DRAFT'', ''SUBMITTED'', ''SENT'', ''SETTLED'', ''REJECTED'', ''DISCARDED'', ''RETURNED'')'),
    '(''SENT'', ''SETTLED'')',
    '(''SENT'', ''SETTLED'', ''RETURNED'')')
WHERE type = 'table' AND name = 'transfer';
PRAGMA writable_schema = OFF;

DROP TRIGGER transfer_follows_its_state_machine;

CREATE TRIGGER transfer_follows_its_state_machine
    BEFORE UPDATE OF status, message_id, reject_reason, return_reason ON transfer
    WHEN OLD.status || '>' || NEW.status NOT IN
        ('DRAFT>SUBMITTED', 'DRAFT>DISCARDED', 'SUBMITTED>SENT', 'SUBMITTED>REJECTED', 'SENT>SETTLED', 'SENT>REJECTED',
         'SETTLED>RETURNED')
BEGIN
    SELECT RAISE(ABORT, 'this transfer status change is not allowed');
END;

-- The bank entry a return was recorded from, with the same rules as transfer_settlement.

CREATE TABLE transfer_return
(
    transfer_id    TEXT    NOT NULL PRIMARY KEY REFERENCES transfer (id),
    account_id     TEXT    NOT NULL,
    statement_id   TEXT    NOT NULL,
    entry_number   INTEGER NOT NULL CHECK (entry_number >= 1),
    bank_reference TEXT,
    FOREIGN KEY (account_id, statement_id) REFERENCES bank_statement (account_id, statement_id),
    UNIQUE (account_id, statement_id, entry_number)
) STRICT;

CREATE TRIGGER transfer_return_is_append_only_on_update
    BEFORE UPDATE ON transfer_return
BEGIN
    SELECT RAISE(ABORT, 'returns are append-only');
END;

CREATE TRIGGER transfer_return_is_append_only_on_delete
    BEFORE DELETE ON transfer_return
BEGIN
    SELECT RAISE(ABORT, 'returns are append-only');
END;

CREATE TRIGGER transfer_return_is_never_replaced
    BEFORE INSERT ON transfer_return
    WHEN EXISTS (SELECT 1 FROM transfer_return
                 WHERE transfer_id = NEW.transfer_id
                    OR (account_id = NEW.account_id AND statement_id = NEW.statement_id
                        AND entry_number = NEW.entry_number)
                    OR rowid = NEW.rowid)
BEGIN
    SELECT RAISE(ABORT, 'this return already exists');
END;
