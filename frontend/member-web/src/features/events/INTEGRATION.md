# Events Feature — Integration Handoff (Agent 3 → Agent 1 & Agent 2)

## Export

- Page component: `EventsPage`
- Location: `frontend/member-web/src/features/events/index.ts` (`pages/EventsPage.tsx`)
- Props (all optional):
  - `groupId?: string` — group UUID; if omitted, `EventsPage` checks `:groupId` route param and `?groupId=` query param, and attempts to load the signed-in user's groups via `GET /api/groups?memberUserId={user.id}` (falling back cleanly to manual Group UUID entry if Group Service is unavailable).
  - `members?: readonly EventMemberOption[]` — if omitted, `EventsPage` fetches `GET /api/groups/{groupId}` silently and maps members (`{ userId, role }`) to `EventMemberOption[]`.
  - `currentUserId?: string` — defaults to `useAuth().user?.id`.

## Requested Route & Navigation Registration (Agent 1)

1. **`frontend/member-web/src/app/routes.tsx` (inside `ProtectedRoute`):**
   - Import `EventsPage` from `'../features/events'`
   - Add routes:
     - `/events` → `<EventsPage />`
     - `/groups/:groupId/events` → `<EventsPage />`
2. **`frontend/member-web/src/app/layout/navItems.ts`:**
   - Move `Events` from `UPCOMING_NAV_GROUPS` to `REGISTERED_NAV_ITEMS`:
     `{ label: 'Events', to: '/events', icon: 'events' }`

## Requested Group Navigation Handoff (Agent 2)

- In `frontend/member-web/src/features/groups/components/GroupDetailsPanel.tsx`:
  - Add a navigation link using `Link` from `react-router-dom`:
    `<Link to={`/groups/${details.groupId}/events`} className="cu-btn cu-btn--sm">Open Events</Link>`
    (or `/events?groupId=${details.groupId}`).

## Requested API Gateway & Vite Dev Proxy Configuration (Agent 1)

In `gateway/nginx/conf.d/default.conf.template`, add an upstream route for Event Service (`8085`) alongside Expense Service (`8084`):

```nginx
# Event Service routes (Agent 3)
location ^~ /api/events {
    set $event_upstream "http://${EVENT_UPSTREAM_HOST}:8085";
    proxy_pass $event_upstream;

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

## Backend Endpoints Used (`services/event-service`, port 8085)

- `POST /api/events`
- `GET /api/events/group/{groupId}`
- `GET /api/events/{eventId}`
- `PUT /api/events/{eventId}`
- `DELETE /api/events/{eventId}` (cancels the event and returns `EventResponse` with `status: 'CANCELLED'`)
- `POST /api/events/{eventId}/rsvps`
- `GET /api/events/{eventId}/rsvps`
- `GET /api/events/{eventId}/rsvps/me` (`404` treated gracefully as no RSVP submitted yet)

## Auth & JWT Notes

- All requests use the shared `httpClient` (`frontend/member-web/src/shared/api/httpClient.ts`), which attaches `Authorization: Bearer <accessToken>` from `tokenStorage` and handles 401 refresh.
- Actor identity is derived exclusively from the verified JWT by `event-service` (`AuthenticatedUserSupport.requireUserId(authentication)`).
