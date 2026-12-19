-- Amounts are integers in minor units (cents), never floating point.
-- Instants are ISO-8601 text in UTC; dates are ISO-8601 text.

CREATE TABLE own_account
(
    id              TEXT NOT NULL PRIMARY KEY,
    name            TEXT NOT NULL,
    iban            TEXT NOT NULL UNIQUE,
    bic             TEXT NOT NULL,
    -- Structured postal address, optional: town and country together or neither.
    street_name     TEXT,
    building_number TEXT,
    post_code       TEXT,
    town_name       TEXT,
    country         TEXT,
    CHECK ((town_name IS NULL) = (country IS NULL))
) STRICT;

CREATE TABLE counterparty
(
    id              TEXT NOT NULL PRIMARY KEY,
    name            TEXT NOT NULL,
    iban            TEXT NOT NULL UNIQUE,
    bic             TEXT,
    -- Structured postal address, optional: town and country together or neither.
    street_name     TEXT,
    building_number TEXT,
    post_code       TEXT,
    town_name       TEXT,
    country         TEXT,
    CHECK ((town_name IS NULL) = (country IS NULL))
) STRICT;

CREATE TABLE transfer
(
    id                       TEXT    NOT NULL PRIMARY KEY,
    -- Repeating a request with the same key must find this row instead of creating another one.
    idempotency_key          TEXT    NOT NULL UNIQUE,
    debtor_account_id        TEXT    NOT NULL REFERENCES own_account (id),
    counterparty_id          TEXT    NOT NULL REFERENCES counterparty (id),
    amount_minor             INTEGER NOT NULL CHECK (amount_minor > 0),
    currency                 TEXT    NOT NULL CHECK (currency = 'EUR'),
    end_to_end_id            TEXT    NOT NULL,
    remittance_information   TEXT,
    requested_execution_date TEXT    NOT NULL,
    created_at               TEXT    NOT NULL,
    status                   TEXT    NOT NULL CHECK (status IN ('DRAFT', 'SUBMITTED', 'SENT', 'SETTLED', 'REJECTED')),
    message_id               TEXT,
    reject_reason            TEXT,
    CHECK ((status = 'REJECTED') = (reject_reason IS NOT NULL)),
    CHECK (status NOT IN ('SENT', 'SETTLED') OR message_id IS NOT NULL)
) STRICT;

CREATE INDEX transfer_by_status ON transfer (status);

CREATE TABLE journal_entry
(
    id          TEXT NOT NULL PRIMARY KEY,
    booked_at   TEXT NOT NULL,
    description TEXT NOT NULL,
    transfer_id TEXT REFERENCES transfer (id),
    reverses    TEXT REFERENCES journal_entry (id)
) STRICT;

CREATE INDEX journal_entry_by_transfer ON journal_entry (transfer_id);

-- The postings of an entry are inserted before its header (the foreign key is checked at commit), so that the trigger
-- on the header can check that the entry balances.
CREATE TABLE posting
(
    entry_id       TEXT    NOT NULL REFERENCES journal_entry (id) DEFERRABLE INITIALLY DEFERRED,
    line           INTEGER NOT NULL,
    -- 'OWN:<account id>' or the name of an internal account, such as 'SEPA_CLEARING'.
    ledger_account TEXT    NOT NULL,
    amount_minor   INTEGER NOT NULL CHECK (amount_minor <> 0),
    currency       TEXT    NOT NULL CHECK (currency = 'EUR'),
    PRIMARY KEY (entry_id, line)
) STRICT;

-- Balances are always computed from the postings; this index keeps that cheap.
CREATE INDEX posting_by_account ON posting (ledger_account, currency);

-- Exported pain.001 messages: the document is stored in the transaction that marks its transfers SENT and delivered
-- as a file afterwards, always with the same content and message id.
CREATE TABLE payment_message
(
    message_id             TEXT    NOT NULL PRIMARY KEY,
    debtor_account_id      TEXT    NOT NULL REFERENCES own_account (id),
    created_at             TEXT    NOT NULL,
    number_of_transactions INTEGER NOT NULL CHECK (number_of_transactions > 0),
    control_sum_minor      INTEGER NOT NULL CHECK (control_sum_minor > 0),
    currency               TEXT    NOT NULL CHECK (currency = 'EUR'),
    document               BLOB    NOT NULL,
    delivered_to           TEXT,
    delivered_at           TEXT,
    CHECK ((delivered_to IS NULL) = (delivered_at IS NULL))
) STRICT;

CREATE TABLE audit_record
(
    sequence    INTEGER NOT NULL PRIMARY KEY,
    occurred_at TEXT    NOT NULL,
    user_name   TEXT    NOT NULL,
    command     TEXT    NOT NULL,
    details     TEXT    NOT NULL,
    result      TEXT    NOT NULL CHECK (result IN ('SUCCEEDED', 'REJECTED', 'FAILED')),
    message     TEXT    NOT NULL
) STRICT;

-- The ledger and the audit log are append-only: the database itself refuses to change or delete their rows.

CREATE TRIGGER journal_entry_is_append_only_on_update
    BEFORE UPDATE ON journal_entry
BEGIN
    SELECT RAISE(ABORT, 'journal entries are append-only');
END;

CREATE TRIGGER journal_entry_is_append_only_on_delete
    BEFORE DELETE ON journal_entry
BEGIN
    SELECT RAISE(ABORT, 'journal entries are append-only');
END;

CREATE TRIGGER posting_is_append_only_on_update
    BEFORE UPDATE ON posting
BEGIN
    SELECT RAISE(ABORT, 'postings are append-only');
END;

CREATE TRIGGER posting_is_append_only_on_delete
    BEFORE DELETE ON posting
BEGIN
    SELECT RAISE(ABORT, 'postings are append-only');
END;

CREATE TRIGGER audit_record_is_append_only_on_update
    BEFORE UPDATE ON audit_record
BEGIN
    SELECT RAISE(ABORT, 'audit records are append-only');
END;

CREATE TRIGGER audit_record_is_append_only_on_delete
    BEFORE DELETE ON audit_record
BEGIN
    SELECT RAISE(ABORT, 'audit records are append-only');
END;

-- Double entry: an entry is booked only if it has two or more postings that sum to zero, and nothing can be added to
-- it afterwards.

CREATE TRIGGER journal_entry_must_balance
    AFTER INSERT ON journal_entry
    WHEN (SELECT COUNT(*) FROM posting WHERE entry_id = NEW.id) < 2
        OR (SELECT SUM(amount_minor) FROM posting WHERE entry_id = NEW.id) <> 0
BEGIN
    SELECT RAISE(ABORT, 'journal entries must balance: two or more postings that sum to zero');
END;

CREATE TRIGGER posting_only_for_an_entry_being_booked
    BEFORE INSERT ON posting
    WHEN EXISTS (SELECT 1 FROM journal_entry WHERE id = NEW.entry_id)
BEGIN
    SELECT RAISE(ABORT, 'postings cannot be added to an entry that is already booked');
END;

-- A transfer keeps what the payer asked for, changes status only along its state machine and is never deleted.

CREATE TRIGGER transfer_details_are_immutable
    BEFORE UPDATE ON transfer
    WHEN NEW.id IS NOT OLD.id
        OR NEW.idempotency_key IS NOT OLD.idempotency_key
        OR NEW.debtor_account_id IS NOT OLD.debtor_account_id
        OR NEW.counterparty_id IS NOT OLD.counterparty_id
        OR NEW.amount_minor IS NOT OLD.amount_minor
        OR NEW.currency IS NOT OLD.currency
        OR NEW.end_to_end_id IS NOT OLD.end_to_end_id
        OR NEW.remittance_information IS NOT OLD.remittance_information
        OR NEW.requested_execution_date IS NOT OLD.requested_execution_date
        OR NEW.created_at IS NOT OLD.created_at
BEGIN
    SELECT RAISE(ABORT, 'the details of a transfer cannot change');
END;

CREATE TRIGGER transfer_follows_its_state_machine
    BEFORE UPDATE OF status, message_id, reject_reason ON transfer
    WHEN OLD.status || '>' || NEW.status NOT IN
        ('DRAFT>SUBMITTED', 'SUBMITTED>SENT', 'SUBMITTED>REJECTED', 'SENT>SETTLED', 'SENT>REJECTED')
BEGIN
    SELECT RAISE(ABORT, 'this transfer status change is not allowed');
END;

CREATE TRIGGER transfer_is_never_deleted
    BEFORE DELETE ON transfer
BEGIN
    SELECT RAISE(ABORT, 'transfers cannot be deleted');
END;

-- An exported message is a record of what was sent to the bank: only its delivery can be updated.

CREATE TRIGGER payment_message_content_is_immutable
    BEFORE UPDATE ON payment_message
    WHEN NEW.message_id IS NOT OLD.message_id
        OR NEW.debtor_account_id IS NOT OLD.debtor_account_id
        OR NEW.created_at IS NOT OLD.created_at
        OR NEW.number_of_transactions IS NOT OLD.number_of_transactions
        OR NEW.control_sum_minor IS NOT OLD.control_sum_minor
        OR NEW.currency IS NOT OLD.currency
        OR NEW.document IS NOT OLD.document
BEGIN
    SELECT RAISE(ABORT, 'an exported payment message cannot change');
END;

CREATE TRIGGER payment_message_is_never_deleted
    BEFORE DELETE ON payment_message
BEGIN
    SELECT RAISE(ABORT, 'payment messages cannot be deleted');
END;
