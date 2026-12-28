# 7. Store payment messages in the transaction, deliver their files after commit

- Status: accepted
- Date: 2026-12-19

## Context

Exporting a batch must do two things that cannot share a transaction: mark the transfers SENT in the database and
write a pain.001 file for the bank. The first version wrote the file inside the export transaction. If anything failed
after the file was written (recording the audit, the commit itself), the transaction rolled back and the transfers
stayed SUBMITTED while the file existed. Exporting them again produced a second file with a new message id, and a bank
that received both would pay twice. Writing the file after the commit has the opposite problem: a crash in between
leaves SENT transfers with no file.

## Decision

The transactional outbox pattern, applied to files:

1. **ExportPain001Batch**, in one transaction: marks the transfers SENT with a new message id, renders the pain.001
   document, validates it against the schema, and stores it in a `payment_message` table. It writes nothing to disk.
   Any failure rolls all of it back.
2. **DeliverPaymentFile**, afterwards and as often as needed: writes the stored document to a file and records where
   and when. Because the document is stored, every delivery produces the same bytes with the same message id; a
   duplicate delivery is a duplicate `MsgId`, which banks reject instead of paying.
3. The file writer writes to a temporary file in the destination folder, forces it to disk and renames it into place
   without ever replacing an existing file. Writing the same document to the same place again is accepted (so a
   retry after a crash between writing and recording is harmless); a different existing file is reported, never
   overwritten.
4. The database keeps an exported message immutable except for its delivery columns, and never deletes it.

## Consequences

- No sequence of failures can create two different files for the same transfers.
- A message whose delivery failed stays in the table, undelivered, ready to be delivered again; the UI can list them.
- The exported documents double as an archive of exactly what was sent to the bank.
- Delivery is a separate step for the user interface: export, then choose where to save the file.

## Note of 2026-12-28: a message with a rejected transfer is not delivered

Storing the message did leave a sequence that paid twice, found by a review: export, fail to deliver, reject the
transfer (its funds return to the account), pay it again in a new message, and then deliver the first one from *Payment
files*. The bank would receive two messages with different ids. Delivery is now refused when any transfer of the message
is rejected. The application cannot take back a file the bank already has, so rejecting a sent transfer says it.
