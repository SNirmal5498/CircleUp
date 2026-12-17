# CircleUp Media Service (`media-service`)

Foundational Spring Boot skeleton for CircleUp Media Service (`server.port=8087`, proposed), using Java 21 and Spring Boot `4.2.0`.

## Current Scope (Step 1)
- Maven project and wrapper (`pom.xml`, `mvnw`, `mvnw.cmd`)
- Spring Boot WebMVC and Actuator (`/actuator/health`, `/actuator/info`)
- Application entrypoint (`MediaServiceApplication`) and context-load test (`MediaServiceApplicationTests`)

## Build & Test

From the `services/media-service` directory:

```powershell
.\mvnw.cmd test
```
