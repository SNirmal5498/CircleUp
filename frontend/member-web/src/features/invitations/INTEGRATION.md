# Invitations Feature — Integration Handoff (Agent 2 → Agent 1)

## Export

- Page component: `InvitationsPage`
- Location: `frontend/member-web/src/features/invitations/InvitationsPage.tsx`
- Props:
  - `invitationIds: string[]` — invitation identifiers to display.
  - `actingUserId: string` — the responding member's identifier, sent as
    `{ actingUserId }` to accept/reject.

## Requested route registration

- Path: `/invitations`
- Placement: inside the existing `ProtectedRoute` branch of
  `src/app/routes.tsx`.
- Navigation: move "Invitations" from `UPCOMING_NAV_GROUPS` to
  `REGISTERED_NAV_ITEMS` with
  `{ label: 'Invitations', to: '/invitations', icon: 'invitations' }`.

## Backend endpoints used (Group Service)

- `GET /api/invitations/{invitationId}` → 200 `InvitationResponseDTO`
- `POST /api/invitations/{invitationId}/accept` body `{actingUserId}` → 200
- `POST /api/invitations/{invitationId}/reject` body `{actingUserId}` → 200

## Known backend gaps (Agent 2 backend follow-ups)

- There is no invitations-by-user listing endpoint, so the page cannot
  self-populate; it renders invitations whose ids are provided (route state,
  deep link, or a future listing endpoint). The empty state says this plainly
  instead of showing fabricated data.
- Caller identity is payload-supplied until Group Service enforces JWT
  subjects; `actingUserId` is therefore a prop.

## Feature internals (no shared-file changes)

- `api/invitationsApi.ts` wraps the three supported endpoints through the
  shared `httpClient`.
- `components/InvitationCard.tsx` renders status badge plus accept/decline
  actions with duplicate-submission protection.
- `__tests__/InvitationsPage.test.tsx` covers listing two invitations,
  accept flow with request payload/status update, declined-state action
  availability, per-entry load errors, and the honest empty state.
