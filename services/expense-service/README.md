# CircleUp Expense Service

Independent Spring Boot microservice (`port 8084`, PostgreSQL schema `expense_service`) responsible for group expenses, exact split calculations (`EQUAL`, `FIXED`, `PERCENTAGE`, `CUSTOM`), group and participant balances, debt simplification, and concurrency-safe settlement records.

---

## 1. Core Capabilities

1. **Expense Management:** Create, retrieve, list by group, update, and delete expenses with atomic split replacement.
2. **Exact Split Strategies:**
   - `EQUAL`: Base share rounded `DOWN` to 2 decimals with deterministic `+0.01` remainder distribution.
   - `FIXED`: Explicit fixed participant amounts summing exactly to `totalAmount`.
   - `PERCENTAGE`: Participant percentages summing to `100.00%` with deterministic `±0.01` rounding adjustment onto non-zero percentage participants.
   - `CUSTOM`: Manually assigned participant amounts summing exactly to `totalAmount`.
3. **Group & Participant Balances:** Aggregates `totalPaid`, `totalShare`, `totalSettlementsPaid`, `totalSettlementsReceived`, and `netBalance` (`CREDITOR` / `DEBTOR` / `SETTLED`), enforcing `sum(netBalance) == 0.00`.
4. **Debt Simplification:** Deterministically matches debtors and creditors (exact-amount pair cancellation followed by largest-debtor to largest-creditor matching) without modifying expense/split records or creating/losing money.
5. **Settlement Management:** Persists immutable partial and full (`PARTIAL` / `COMPLETED`) settlement records with per-group locking (`ReentrantLock` + PostgreSQL `SELECT ... FOR UPDATE`), idempotency key deduplication, and service-boundary actor validation (`X-User-Id` seam).

---

## 2. Financial Calculation & Rounding Policy

Defined in [MONEY_POLICY.md](./MONEY_POLICY.md):
- Exclusively `java.math.BigDecimal` in Java and `NUMERIC(14, 2)` in PostgreSQL (`float`/`double` forbidden).
- Scale `2` on all stored and returned monetary amounts.
- `RoundingMode.HALF_UP` for standard rounding; `RoundingMode.DOWN` for equal-split base shares.
- Every expense's split shares sum exactly to `totalAmount`.
- Every group's net balances sum exactly to `0.00`.
- Settlements cannot be zero/negative or exceed `min(debtorOwed, creditorOwedTo)`.

---

## 3. Balance Calculation & Debt Simplification

### Balance Formula per Participant
For every user in group $G$:
- `totalPaid` = sum of `expense.totalAmount` where `expense.paidByUserId == userId`
- `totalShare` = sum of `split.shareAmount` where `split.userId == userId`
- `totalSettlementsPaid` = sum of `settlement.amount` where `settlement.fromUserId == userId`
- `totalSettlementsReceived` = sum of `settlement.amount` where `settlement.toUserId == userId`
- `netBalance = (totalPaid - totalShare) + totalSettlementsPaid - totalSettlementsReceived`
  - `netBalance > 0.00` → `CREDITOR` (owed money)
  - `netBalance < 0.00` → `DEBTOR` (owes money)
  - `netBalance == 0.00` → `SETTLED`

### Debt Simplification Algorithm (`DebtSimplifier`)
1. Verify `sum(netBalance) == 0.00` and filter out `0.00` balances.
2. Partition into debtors (`|netBalance|`) and creditors (`netBalance`), sorted deterministically by `(amount DESC, userId ASC)`.
3. **Pass 1 (Exact-pair cancellation):** Match any debtor and creditor with identical amounts directly in a single transfer.
4. **Pass 2 (Greedy largest-first):** Pair the largest remaining debtor with the largest remaining creditor for `min(debt, credit)` until all balances reach `0.00`.
5. Verify `sum(transfers) == sum(debtors) == sum(creditors)`.

---

## 4. Settlement Workflow

1. Optional `X-User-Id` header is parsed (if provided) and checked by `ExpenseAccessPolicy`: an acting user must be either `fromUserId` or `toUserId` (otherwise `403 FORBIDDEN`).
2. `SettlementService` acquires an in-JVM per-group `ReentrantLock`, ensures a row exists in `expense_service.group_balance_locks`, and opens a database transaction.
3. Inside the transaction, `SELECT ... FOR UPDATE` locks the group's row in `group_balance_locks`.
4. Rejects duplicate `idempotencyKey` (`409 CONFLICT`), self-settlements (`400`), non-participants (`400`), non-debtor payers / non-creditor recipients (`409`), and amounts exceeding `min(debtorOwes, creditorOwed)` (`409`).
5. Marks status `COMPLETED` when the settlement equals `min(debtorOwes, creditorOwed)` and `PARTIAL` otherwise.
6. Historical settlement records are immutable and preserved when future expenses are added or modified.

---

## 5. Database Schema & Migrations (`expense_service`)

Managed by Flyway (`src/main/resources/db/migration/`):
- `V1__create_expense_tables.sql`: `expenses`, `expense_splits` (FK `ON DELETE CASCADE`, unique `(expense_id, user_id)`), and indexes.
- `V2__add_custom_split_type.sql`: Expands `chk_expenses_split_type` to allow `CUSTOM`.
- `V3__create_settlement_tables.sql`:
  - `group_balance_locks` (`group_id` PK, `updated_at`) for per-group pessimistic locking.
  - `settlements` (`id` PK, `group_id`, `from_user_id`, `to_user_id`, `amount NUMERIC(14,2) > 0`, `status IN ('PARTIAL', 'COMPLETED')`, `note`, `idempotency_key`, `recorded_by_user_id`, `settled_at`, `created_at`, unique `(group_id, idempotency_key)`, distinct user check, and indexes).

---

## 6. REST API Reference

All errors follow `ApiErrorResponse`:
```json
{
  "timestamp": "2026-12-20T10:30:00Z",
  "status": 400,
  "error": "Bad Request",
  "code": "VALIDATION_ERROR",
  "message": "Request validation failed.",
  "path": "/api/expenses/settlements",
  "details": [{ "field": "amount", "message": "Settlement amount must be at least 0.01" }],
  "correlationId": "req-123"
}
```

### Expense Endpoints
- `POST /api/expenses` → `201 Created` (`ExpenseResponse`)
- `GET /api/expenses/{id}` → `200 OK` (`ExpenseResponse`) | `404 RESOURCE_NOT_FOUND`
- `GET /api/expenses/group/{groupId}` → `200 OK` (`List<ExpenseResponse>`)
- `PUT /api/expenses/{id}` → `200 OK` (`ExpenseResponse`) | `400 VALIDATION_ERROR` | `404 RESOURCE_NOT_FOUND`
- `DELETE /api/expenses/{id}` → `204 No Content` | `404 RESOURCE_NOT_FOUND`

### Balance & Debt Simplification Endpoints

#### 1. Get Group Balances & Who Owes Whom
- **Method & URL:** `GET /api/expenses/group/{groupId}/balances`
- **Success:** `200 OK`
- **Errors:** `400 INVALID_PARAMETER` (invalid UUID)
- **Example Response:**
```json
{
  "groupId": "11111111-1111-4111-8111-111111111111",
  "totalExpenseAmount": 100.00,
  "totalSettledAmount": 0.00,
  "netBalanceSum": 0.00,
  "balances": [
    {
      "userId": "00000000-0000-0000-0000-000000000001",
      "totalPaid": 100.00,
      "totalShare": 33.34,
      "totalSettlementsPaid": 0.00,
      "totalSettlementsReceived": 0.00,
      "netBalance": 66.66,
      "status": "CREDITOR"
    },
    {
      "userId": "00000000-0000-0000-0000-000000000002",
      "totalPaid": 0.00,
      "totalShare": 33.33,
      "totalSettlementsPaid": 0.00,
      "totalSettlementsReceived": 0.00,
      "netBalance": -33.33,
      "status": "DEBTOR"
    }
  ],
  "whoOwesWhom": [
    {
      "fromUserId": "00000000-0000-0000-0000-000000000002",
      "toUserId": "00000000-0000-0000-0000-000000000001",
      "amount": 33.33
    }
  ]
}
```

#### 2. Get Individual Participant Balance in Group
- **Method & URL:** `GET /api/expenses/group/{groupId}/balances/{userId}`
- **Success:** `200 OK`
- **Errors:** `400 INVALID_PARAMETER`
- **Example Response:**
```json
{
  "groupId": "11111111-1111-4111-8111-111111111111",
  "userId": "00000000-0000-0000-0000-000000000002",
  "totalPaid": 0.00,
  "totalShare": 33.33,
  "totalSettlementsPaid": 0.00,
  "totalSettlementsReceived": 0.00,
  "netBalance": -33.33,
  "status": "DEBTOR",
  "owes": [
    {
      "fromUserId": "00000000-0000-0000-0000-000000000002",
      "toUserId": "00000000-0000-0000-0000-000000000001",
      "amount": 33.33
    }
  ],
  "owedBy": []
}
```

#### 3. Get Simplified Debts for Group
- **Method & URL:** `GET /api/expenses/group/{groupId}/simplified-debts`
- **Success:** `200 OK`
- **Errors:** `400 INVALID_PARAMETER`
- **Example Response:**
```json
{
  "groupId": "11111111-1111-4111-8111-111111111111",
  "transactionCount": 2,
  "totalDebtAmount": 66.66,
  "debts": [
    {
      "fromUserId": "00000000-0000-0000-0000-000000000002",
      "toUserId": "00000000-0000-0000-0000-000000000001",
      "amount": 33.33
    },
    {
      "fromUserId": "00000000-0000-0000-0000-000000000003",
      "toUserId": "00000000-0000-0000-0000-000000000001",
      "amount": 33.33
    }
  ]
}
```

### Settlement Endpoints

#### 4. Record Settlement (Partial or Full)
- **Method & URL:** `POST /api/expenses/settlements`
- **Optional Header:** `X-User-Id: <actor-uuid>` (if supplied, must match `fromUserId` or `toUserId`)
- **Request Body:**
```json
{
  "groupId": "11111111-1111-4111-8111-111111111111",
  "fromUserId": "00000000-0000-0000-0000-000000000002",
  "toUserId": "00000000-0000-0000-0000-000000000001",
  "amount": 13.33,
  "note": "UPI partial settlement",
  "idempotencyKey": "settle-2026-12-20-001"
}
```
- **Success:** `201 Created` with `Location` header
- **Errors:** `400 VALIDATION_ERROR` / `MALFORMED_REQUEST`, `403 FORBIDDEN`, `409 CONFLICT` (overpayment, non-debtor/creditor, or duplicate `idempotencyKey`)
- **Example Response:**
```json
{
  "id": "99999999-9999-4999-8999-999999999999",
  "groupId": "11111111-1111-4111-8111-111111111111",
  "fromUserId": "00000000-0000-0000-0000-000000000002",
  "toUserId": "00000000-0000-0000-0000-000000000001",
  "amount": 13.33,
  "status": "PARTIAL",
  "note": "UPI partial settlement",
  "idempotencyKey": "settle-2026-12-20-001",
  "recordedByUserId": "00000000-0000-0000-0000-000000000002",
  "settledAt": "2026-12-20T10:30:00Z",
  "createdAt": "2026-12-20T10:30:00Z"
}
```

#### 5. Get Settlement by ID
- **Method & URL:** `GET /api/expenses/settlements/{settlementId}`
- **Success:** `200 OK` (`SettlementResponse`)
- **Errors:** `404 RESOURCE_NOT_FOUND`, `400 INVALID_PARAMETER`

#### 6. Get Group Settlement History
- **Method & URL:** `GET /api/expenses/group/{groupId}/settlements`
- **Success:** `200 OK` (`List<SettlementResponse>`, newest first)

#### 7. Get Participant Settlement History in Group
- **Method & URL:** `GET /api/expenses/group/{groupId}/settlements/user/{userId}`
- **Success:** `200 OK` (`List<SettlementResponse>`, newest first)

---

## 7. Running & Testing Locally

### Automated Tests (H2 PostgreSQL Mode + Flyway)
```powershell
cd services/expense-service
.\mvnw.cmd test
```

### Run Service Against PostgreSQL
Ensure `.env` (or environment variables) defines `DB_HOST`, `DB_PORT`, `DB_NAME`, `EXPENSE_DB_USERNAME`, `EXPENSE_DB_PASSWORD`:
```powershell
cd services/expense-service
.\mvnw.cmd spring-boot:run
```
Verify health: `GET http://localhost:8084/actuator/health` → `{"status":"UP"}`.

### Docker Build
```powershell
cd services/expense-service
docker build -t circleup-expense-service .
```

### Postman Testing Flow
1. `POST http://localhost:8084/api/expenses` with `EQUAL`, `FIXED`, `PERCENTAGE`, or `CUSTOM` splits.
2. `GET http://localhost:8084/api/expenses/group/{groupId}/balances` to verify net balances sum to `0.00`.
3. `GET http://localhost:8084/api/expenses/group/{groupId}/simplified-debts` to inspect minimal transfers.
4. `POST http://localhost:8084/api/expenses/settlements` with a partial amount → verify `"status": "PARTIAL"` and reduced balance on step 2.
5. `POST http://localhost:8084/api/expenses/settlements` with the remaining amount → verify `"status": "COMPLETED"` and `0.00` balances.
6. `GET http://localhost:8084/api/expenses/group/{groupId}/settlements` to inspect immutable settlement history.
