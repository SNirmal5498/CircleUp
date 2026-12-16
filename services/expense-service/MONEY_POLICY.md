# CircleUp Expense Service – Money Calculation & Rounding Policy

## Core Rules

1. **Exact Decimal Arithmetic:** All monetary values use `java.math.BigDecimal` in Java and `NUMERIC(14, 2)` in PostgreSQL. Floating-point types (`float`, `double`) are strictly forbidden for money.
2. **Currency Precision:** Every monetary amount is stored and returned with **2 decimal places** (`scale = 2`).
3. **Standard Rounding:** General monetary rounding (e.g., normalizing inputs or percentage calculations) uses `RoundingMode.HALF_UP` (5 rounds up: `10.125 -> 10.13`).
4. **Zero Money Loss or Creation on Splits:** For every expense, the sum of all `ExpenseSplit.shareAmount` values **must equal** `Expense.totalAmount` down to the exact cent/paisa (`0.01`).

## Equal Split Remainder Distribution

When an expense total is not evenly divisible by the number of participants:

1. Compute the base share rounded **down** to 2 decimal places (`RoundingMode.DOWN`).
2. Compute `remainder = totalAmount - (baseShare * participantCount)`.
3. Convert `remainder` into integer cents (`0.01` units) and add `0.01` to the first `remainderCents` participants in deterministic order.

### Worked Example: Splitting ₹100.00 among 3 Members

- `totalAmount = 100.00`, `participantCount = 3`
- Base share: `100.00 / 3 = 33.33` (`RoundingMode.DOWN`)
- Base total: `33.33 * 3 = 99.99`
- Remainder: `100.00 - 99.99 = 0.01` (`1` cent/paisa)
- Final shares:
  - Member 1: **₹33.34** (`33.33 + 0.01`)
  - Member 2: **₹33.33**
  - Member 3: **₹33.33**
- Verification: `33.34 + 33.33 + 33.33 = 100.00` (exact match).
