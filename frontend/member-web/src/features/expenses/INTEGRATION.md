# Expenses Feature — Integration Handoff (Agent 3 → Agent 1 & Agent 2)

## Export

- Page component: `ExpensesPage`
- Location: `frontend/member-web/src/features/expenses/index.ts` (`pages/ExpensesPage.tsx`)
- Props (all optional):
  - `groupId?: string` — group UUID; if omitted, `ExpensesPage` checks `:groupId` route param, `?groupId=` query param, and loads the signed-in user's groups via `GET /api/groups?memberUserId={user.id}` (with UUID input fallback).
  - `members?: readonly ExpenseMemberOption[]` — if omitted, `ExpensesPage` fetches `GET /api/groups/{groupId}` and maps `members` (`{ userId, role }`) to `ExpenseMemberOption[]`.
  - `currentUserId?: string` — defaults to `useAuth().user?.id`.

## Requested Route & Navigation Registration (Agent 1)

1. **`frontend/member-web/src/app/routes.tsx` (inside `ProtectedRoute`):**
   - `/expenses` → `<ExpensesPage />`
   - `/groups/:groupId/expenses` → `<ExpensesPage />`
2. **`frontend/member-web/src/app/layout/navItems.ts`:**
   - Move `Expenses` from `UPCOMING_NAV_GROUPS` to `REGISTERED_NAV_ITEMS`:
     `{ label: 'Expenses', to: '/expenses', icon: 'expenses' }`

## Requested Group Navigation Handoff (Agent 2)

- In `frontend/member-web/src/features/groups/components/GroupDetailsPanel.tsx`:
  - Add a link/button using `Link` from `react-router-dom`:
    `<Link to={`/expenses?groupId=${details.groupId}`} className="cu-btn cu-btn--primary cu-btn--sm">Open Expenses</Link>`
    (or `/groups/${details.groupId}/expenses`).

## Requested API Gateway Route Configuration (Agent 1)

In `gateway/nginx/conf.d/default.conf.template`, add an upstream route for Expense Service (`8084`) alongside Group Service (`8083`):

```nginx
# Expense Service routes (Agent 3)
location ^~ /api/expenses {
    set $expense_upstream "http://${EXPENSE_UPSTREAM_HOST}:8084";
    proxy_pass $expense_upstream;

    proxy_http_version 1.1;
    proxy_set_header Connection "";
    proxy_set_header Host $http_host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $remote_addr;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_set_header X-Request-Id $correlation_id;
    proxy_pass_request_headers on;
}
```

## Backend Endpoints Used

- **Expense Service (`8084`, `/api/expenses/**`):**
  - `GET /api/expenses/group/{groupId}`
  - `GET /api/expenses/{id}`
  - `POST /api/expenses`
  - `PUT /api/expenses/{id}`
  - `DELETE /api/expenses/{id}`
  - `GET /api/expenses/group/{groupId}/balances`
  - `GET /api/expenses/group/{groupId}/balances/{userId}`
  - `GET /api/expenses/group/{groupId}/simplified-debts`
  - `POST /api/expenses/settlements` (attaches `X-User-Id: user.id` when signed in)
  - `GET /api/expenses/settlements/{settlementId}`
  - `GET /api/expenses/group/{groupId}/settlements`
  - `GET /api/expenses/group/{groupId}/settlements/user/{userId}`
- **Group Service (`8083`, `/api/groups/**`, read-only):**
  - `GET /api/groups?memberUserId={userId}`
  - `GET /api/groups/{groupId}`

## Auth & JWT Notes

- Shared `httpClient` attaches `Authorization: Bearer <accessToken>` on all requests and manages 401 refresh via `/api/auth/refresh`.
- `expense-service` currently operates with `StandaloneExpenseAccessPolicy` (`X-User-Id` actor validation seam) until Agent 1 finalizes the cross-service JWT validation contract (`RS256` JWKS or shared `HS256` verification config across domain services).
