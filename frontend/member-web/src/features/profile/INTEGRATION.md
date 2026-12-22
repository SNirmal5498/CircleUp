# Profile Feature — Integration Notes (Agent 2)

## Route & Export

- Page component: `ProfilePage` (`frontend/member-web/src/features/profile/ProfilePage.tsx`)
- Already registered at `/profile` inside `ProtectedRoute` in `src/app/routes.tsx`.
- Props: `userId: string` (authenticated `AuthUser.id` / JWT `sub`), optional `fallbackEmail?: string`.

## Backend APIs Used (User Service, port 8081)

- `GET /api/users/me` → `200` `{ userId, fullName, email, bio, profileImage }` (uses verified JWT `sub`).
- `GET /api/users/{userId}` → `200` (exported as `fetchUserProfile` for reading another member's profile).
- `POST /api/users` → `201` (body `{ fullName, email, bio?, profileImage? }`; backend derives `userId` from JWT `sub`, `409` on duplicate).
- `PUT /api/users/{userId}` → `200` (partial update; owner or `ROLE_ADMIN`, `403` otherwise; email is read-only).

## Auth Service JWT Contract (Verified)

- Algorithm: `HS256` (raw UTF-8 `CIRCLEUP_JWT_SECRET`, min 32 bytes)
- Issuer: `circleup-auth-service`
- Token type claim: `tokenType` = `"ACCESS"`
- Roles claim: `roles` (`ROLE_USER` / `ROLE_ADMIN`)
- Token version claim: `ver` (read-only Redis `GET` on `${AUTH_REFRESH_TOKEN_KEY_PREFIX:-circleup:auth}:tv:<lowercase-uuid>`)

## Error Handling

- `401` → session-expired/invalid notice.
- `403` → permission-denied notice.
- `404` on initial load → initializes profile via `POST /api/users` when `fallbackEmail` is present (retries `GET /api/users/me` on `409`).
- `503` → temporary authentication-verification unavailability notice.
- Timeout / network failures → danger notice with a **Try again** button.
