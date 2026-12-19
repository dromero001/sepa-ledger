# 2. Money as BigDecimal at the currency's scale, stored as minor units

- Status: accepted
- Date: 2026-12-19

## Context

Binary floating point cannot represent most decimal amounts (`0.1 + 0.2 != 0.3`), and a rounding error in a payment
amount is a defect, not a cosmetic issue.

## Decision

- `Money` holds a `BigDecimal` and a `java.util.Currency`. The amount is always at the currency's scale (two decimals
  for EUR); `Double` and `Float` appear nowhere in the code.
- Nothing is rounded: text or a `BigDecimal` with more decimals than the currency allows is rejected
  (`MoneyError.TooManyDecimals`). `12.500` is accepted because it is exactly `12.50`. If a later feature needs
  division (interest, fees), it will use `HALF_EVEN` explicitly, at that one place.
- Adding or subtracting amounts in different currencies is a typed error (`MoneyError.CurrencyMismatch`), not an
  exception. v1 only accepts euros at its boundaries (SEPA credit transfers are always in EUR), but `Money` itself is
  not limited to them.
- Parsing accepts only plain decimals (`1250.75`, `-3`); no exponents, grouping separators or decimal commas. The UI is
  responsible for locale-aware input.
- Persistence stores amounts as `INTEGER` minor units (cents) plus the currency code, so that SQLite sums them exactly
  (`SUM` over integers, which raises an error on overflow instead of wrapping).
- pain.001 amounts are written with `BigDecimal.toPlainString()`, never through a `double`.

## Consequences

- Arithmetic goes through `plus`/`minus`, which return an `Outcome`; code that has already checked the currencies
  uses an internal helper. It is more verbose than operators, in exchange for making the currency check visible.
- Property-based tests cover the arithmetic laws and the round trips through minor units and text.
