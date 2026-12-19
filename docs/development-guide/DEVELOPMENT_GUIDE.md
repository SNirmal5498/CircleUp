# CircleUp – Development Guide

## 1. Development Principles

All team members must follow these common principles:

- Each microservice must be independently developed.
- Each service owns its business logic and database.
- Use Java 21 and Spring Boot for backend services.
- Follow REST API conventions.
- Use meaningful class, method, and variable names.
- Write maintainable, reusable, and testable code.
- Never commit passwords, API keys, JWT secrets, or database credentials.

## 2. Backend Technology Standards

- Language: Java 21
- Framework: Spring Boot
- Build Tool: Maven
- Security: Spring Security + JWT
- Database: MongoDB
- Validation: Jakarta Bean Validation
- Testing: JUnit 5 + Spring Boot Test

## 3. Standard Microservice Folder Structure

Every backend microservice should follow this structure:

```text
service-name/
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── com/circleup/servicename/
│   │   │       ├── controller/
│   │   │       ├── service/
│   │   │       ├── repository/
│   │   │       ├── model/
│   │   │       ├── dto/
│   │   │       ├── exception/
│   │   │       └── config/
│   │   └── resources/
│   │       └── application.yml/
│   └── test/
├── Dockerfile
├── pom.xml
└── README.md
```

## 4. Naming Conventions

| Component | Convention | Example |
|---|---|---|
| Class | PascalCase | UserController |
| Method | camelCase | createUser() |
| Variable | camelCase | userName |
| Constant | UPPER_SNAKE_CASE | MAX_GROUP_SIZE |
| Package | lowercase | com.circleup.userservice |
| Database | lowercase | circleup_users |

## 5. REST API Conventions

- Use GET to retrieve data.
- Use POST to create resources.
- Use PUT or PATCH to update resources.
- Use DELETE to remove resources.
- Use meaningful endpoint names.
- Return appropriate HTTP status codes.
- Validate incoming request data.

Example:

| Method | Endpoint | Purpose |
|---|---|---|
| POST | /api/v1/users | Create user |
| GET | /api/v1/users/{id} | Get user |
| PUT | /api/v1/users/{id} | Update user |
| DELETE | /api/v1/users/{id} | Delete user |

## 6. Git Workflow

- `main` – Stable branch.
- `develop` – Integration branch.
- `feature/*` – Individual development branches.

Rules:

1. Never push directly to main or develop.
2. Create a feature branch for each task.
3. Pull the latest develop changes before starting work.
4. Commit with meaningful messages.
5. Submit a Pull Request to develop.
6. Review and test changes before merging.

## 7. Commit Message Convention

Use the following format:

`type(scope): description`

Examples:

- `feat(auth): implement user login`
- `feat(group): add group creation`
- `fix(expense): correct expense calculation`
- `docs(project): update development guide`
- `test(user): add profile service tests`

## 8. Configuration and Security

- Store environment-specific configuration outside source code.
- Use environment variables for sensitive values.
- Never upload `.env` files or production credentials.
- Provide an `.env.example` file when configuration variables are needed.
- Hash passwords using BCrypt.
- Validate and authorize protected API requests.

## 9. Team Responsibilities

Each service owner is responsible for:

- Service implementation
- Database design
- API development
- Unit testing
- Service documentation

All members share responsibility for:

- Code reviews
- Integration testing
- Architecture decisions
- Maintaining project documentation

---

**CircleUp Development Standard – Build independently, integrate consistently.**