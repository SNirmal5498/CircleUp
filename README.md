# CircleUp – A Group-First Social Platform

CircleUp is a group-first social networking platform designed to bring friends, their activities, and group interactions together in one place. Instead of switching between multiple applications, users can manage groups, share experiences, organize events, track expenses, and communicate through a unified platform.

## Project Vision

To create a centralized digital space where friends can connect, collaborate, plan activities, and manage their group life seamlessly.

## Core Features

### Initial MVP Features
- **User Authentication:** Secure registration, login, logout, and JWT-based authentication.
- **User Management:** User profiles, account settings, and privacy management.
- **Group Management:** Create groups, invite members, and manage group membership.
- **Expense Management:** Add shared expenses, split costs, track balances, and manage settlements.
- **Event Management:** Create group events, schedule activities, and manage RSVPs.

### Planned Advanced Features
- **Media Sharing:** Share photos and organize group albums.
- **Location Sharing:** Share live locations and temporary location pins.
- **Notifications:** Receive activity alerts, invitations, and event reminders.
- **Rules Management:** Configure group restrictions and platform-level rules.
- **Reports and Moderation:** Manage user reports and moderation activities.
- **Real-Time Communication:** Support group voice and video calls.

## Technology Stack

| Layer | Technology |
|---|---|
| Frontend | React + TypeScript |
| Backend | Java 21 + Spring Boot |
| API Gateway | Apache APISIX |
| Security | Spring Security + JWT |
| Password Encryption | BCrypt |
| Database | MongoDB |
| Inter-Service Communication | gRPC + Protocol Buffers |
| Asynchronous Messaging | RabbitMQ |
| Real-Time Communication | WebSocket |
| Voice/Video Calls | WebRTC + LiveKit |
| Caching | Redis |
| Object Storage | Object Storage Service |
| Containerization | Docker + Docker Compose |
| CI/CD | GitHub Actions |
| Code Quality | SonarQube |
| Security Scanning | Trivy |
| Monitoring | Prometheus + Grafana |
| Observability | OpenTelemetry |

## System Architecture

CircleUp follows a microservices architecture. Each service is responsible for a specific business capability and maintains its own logical database.

### Initial Microservices – MVP

| Service | Responsibility |
|---|---|
| Auth Service | Registration, login, JWT, refresh tokens, and authorization |
| User Service | User profiles and account management |
| Group Service | Group creation, invitations, and membership |
| Expense Service | Shared expenses, splitting, and settlements |
| Event Service | Event scheduling and RSVP management |

### Planned Microservices

| Service | Responsibility |
|---|---|
| Rule Service | Group rules and restrictions |
| Media Service | Photo uploads and albums |
| Location Service | Live and temporary location sharing |
| Notification Service | Notifications and reminders |
| Report Service | Reports and moderation |
| Call/Signaling Service | Real-time call signaling and LiveKit integration |

## Database Design

MongoDB is used as the primary database.

Each microservice owns its data and uses a separate logical database.

| Microservice | Database |
|---|---|
| Auth Service | `circleup_auth` |
| User Service | `circleup_users` |
| Group Service | `circleup_groups` |
| Expense Service | `circleup_expenses` |
| Event Service | `circleup_events` |

Additional databases will be introduced as new services are implemented.

## Repository Structure

```text
CircleUp/
│
├── frontend/
│   ├── member-web/
│   └── admin-portal/
│
├── services/
│   ├── auth-service/
│   ├── user-service/
│   ├── group-service/
│   ├── expense-service/
│   └── event-service/
│
├── gateway/
│
├── infrastructure/
│   ├── mongodb/
│   ├── redis/
│   └── rabbitmq/
│
├── docs/
│   ├── architecture/
│   ├── api-contracts/
│   ├── database-design/
│   └── development-guide/
│
└── README.md
```

## Development Roadmap

| Phase | Focus |
|---|---|
| Phase 1 | Repository foundation and core backend microservices |
| Phase 2 | React frontend, API Gateway, and MVP integration |
| Phase 3 | Media, Location, Notification, Rule, Report, and Call services |
| Phase 4 | Advanced infrastructure, CI/CD, monitoring, and deployment |

## Team Collaboration

CircleUp is developed collaboratively by a team of four members.

We follow a Git-based development workflow:

- `main` – Stable project branch.
- `develop` – Integration branch.
- `feature/*` – Individual feature development branches.

### Contribution Workflow

1. Pull the latest changes from `develop`.
2. Create a feature branch.
3. Implement and test the assigned functionality.
4. Commit and push changes.
5. Create a Pull Request targeting `develop`.
6. Review and merge after approval.

All team members contribute to integration, testing, documentation, and code reviews.

## Project Goals

- Build a scalable and modular microservices-based platform.
- Implement secure authentication and authorization.
- Enable seamless group activity management.
- Develop reliable inter-service communication.
- Apply industry-relevant software engineering practices.
- Gain practical experience with Java, Spring Boot, React, and distributed systems.

## Project Status

**Currently in Development**

Initial repository structure and development foundation are being established.

---

**CircleUp – Bring Your Circle Together.**
