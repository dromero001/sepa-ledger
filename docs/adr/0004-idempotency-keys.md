# 4. Idempotency keys for creating transfers

- Status: accepted
- Date: 2026-12-19

## Context

A request to create a transfer can be sent twice: a double click, a retry after a timeout, a crash between sending
and receiving the answer. Creating two transfers means paying twice.

## Decision

- Every `CreateTransfer` command carries an `IdempotencyKey` chosen by the client (the UI generates one per form).
- The key is stored with the transfer, under a `UNIQUE` constraint.
- When a key has already been used:
  - with the same request (same debtor, creditor, amount, references and date), the original transfer is returned
    and nothing is created; the audit log records the replay;
  - with a different request, the command is refused with `IdempotencyKeyReused`, as silently returning a different
    transfer would hide a client bug.
- The transfer itself is the stored "original response": a replay returns it in its current state.

## Consequences

- Retrying is always safe for the client.
- If two requests with the same key ever raced, the unique constraint would make the second transaction fail and roll
  back, so there would still be a single transfer. The desktop application has a single writer, so this is a safety
  net rather than a normal path.
- Only creation needs a key: the other commands act on an existing transfer and are protected by the state machine
  (submitting twice is an illegal transition, so funds are never reserved twice).

## Note of 2026-12-28: a request without a date

An MCP client may leave the execution date out, which means today. The date used to be filled in before the use case,
so the same request repeated after midnight was a different one, and was refused; a client would then try a new key and
create the transfer twice. The command now carries the missing date as missing: the first request takes today's, and a
repetition means the date the first one took.
