# Profile Feature — Integration Handoff (Agent 2 → Agent 1)

## Export

- Page component: `ProfilePage`
- Location: `frontend/member-web/src/features/profile/ProfilePage.tsx`
- Props: `userId: string` — the User Service profile identifier to display.

## Requested route registration

- Path: `/profile`
- Placement: inside the existing `ProtectedRoute` branch of
  `src/app/routes.tsx` (profile access requires an authenticated session).
- Suggested element wiring: pass the authenticated user's identifier, e.g.
  `<ProfilePage userId={user.id} />` once the Auth contract guarantees that
  `AuthUser.id` is the User Service profile id.
- Navigation: enable the "Profile" slot in
  `src/app/layout/navItems.ts` (move it from PLANNED_FEATURE_SLOTS to
  REGISTERED_NAV_ITEMS with `{ label: 'Profile', to: '/profile' }`).

## Required backend APIs (User Service, Agent 2-owned)

- `GET /api/users/{userId}` → 200 `{ userId, fullName, email, bio, profileImage }`
- `PUT /api/users/{userId}` → 200 same shape; body
  `{ fullName?, bio?, profileImage? }` (omitted fields keep stored values;
  email is not updatable — owned by Auth Service).
- Errors use the shared envelope; the shared axios client normalizes them to
  `ApiClientError` with `message`/`details`.

## Dependencies on Agent 1 / shared contracts

1. Gateway routing of `/api/users/**` to user-service (port decision pending:
   user-service currently runs on 8081, conflicting with auth-service; ADR
   proposes 8082 and awaits team approval).
2. Authentication contract: bearer token issuance/validation plus the
   guarantee that the authenticated subject maps to the User Service
   `userId`. Until then the page receives `userId` as a prop, and profile
   creation after registration (POST /api/users) remains unimplemented by
   design rather than guessing an identity linkage.

## Feature internals (no shared-file changes made)

- `api/profileApi.ts` calls the shared `httpClient` (paths without `/api`,
  which the shared client prefixes).
- `components/ProfileView.tsx` renders read-only details using shared `cu-*`
  classes.
- `components/ProfileEditForm.tsx` performs client-side validation mirroring
  backend constraints and submits only changed fields.
- `__tests__/ProfilePage.test.tsx` covers load, load-failure, save success
  and validation-blocked submit paths with a mocked HTTP module.
