# Groups Feature — Integration Handoff (Agent 2 → Agent 1)

## Export

- Page component: `GroupsPage`
- Location: `frontend/member-web/src/features/groups/GroupsPage.tsx`
- Props: `memberUserId: string` — the signed-in member's identifier used for
  listing (`GET /api/groups?memberUserId=`) and as `createdByUserId` when
  creating groups.

## Requested route registration

- Path: `/groups`
- Placement: inside the existing `ProtectedRoute` branch of
  `src/app/routes.tsx`.
- Suggested element wiring: `<GroupsPage memberUserId={user.id} />` once the
  Auth contract guarantees `AuthUser.id` is accepted by Group Service as the
  caller identity.
- Navigation: move "Groups" from `UPCOMING_NAV_GROUPS` to
  `REGISTERED_NAV_ITEMS` with `{ label: 'Groups', to: '/groups', icon: 'groups' }`
  in `src/app/layout/navItems.ts`.

## Backend endpoints used (Group Service)

- `GET /api/groups?memberUserId={id}` → 200 `[GroupSummaryDTO]`
- `GET /api/groups/{groupId}` → 200 `GroupResponseDTO` (includes members)
- `POST /api/groups` body `{name, description?, createdByUserId}` → 201

## Known backend gaps (Agent 2 backend follow-ups)

- No join/leave endpoints exist; membership changes flow through invitations
  only, so no join/leave UI was implemented.
- Caller identity is payload-supplied until JWT enforcement lands in Group
  Service; `memberUserId` is therefore a prop, not a derived session value.

## Feature internals (no shared-file changes)

- `api/groupsApi.ts` calls the shared `httpClient` (paths without `/api`).
- `components/GroupsList.tsx`, `components/GroupDetailsPanel.tsx` and
  `components/CreateGroupForm.tsx` render list, details-with-members and the
  validated create form using shared `cu-*` classes.
- `__tests__/GroupsPage.test.tsx` covers load, load-failure, empty state,
  create success with list refresh, and validation-blocked submit.
