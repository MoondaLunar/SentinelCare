# SentinelCare

A backend-first, privacy-focused healthcare platform prototype. SentinelCare aims to make patient authorization, accountability and clinical availability foundational rather than bolted-on features.

**Development prototype only. Not a deployed electronic health record, not a claim of HIPAA compliance, and not suitable for real patient information or clinical decisions. Use synthetic data only.** There is no frontend in this repository yet.

## Current implementation

- Spring Boot REST APIs for patients, consent records, consult notes and restricted audit queries.
- Server-side patient assignment checks and role-based HTTP authorization. Consult note authorship is derived from the authenticated staff identity, not from a submitted provider name.
- Short-lived JWT authentication: 15-minute absolute token lifetime, independent five-minute idle expiry, explicit activity endpoint and logout revocation.
- A single-process session registry with scheduled idle cleanup approximately once per minute; cleanup is not required for expired sessions to be denied. Wrong-user validation/activity cannot delete or renew another user's live session.
- PostgreSQL configuration, Flyway migration files and Hibernate Envers entity revision history. Audit history is not yet cryptographically protected or a comprehensive access-event audit trail.
- Isolated emergency-access policy helper, **not** wired into authentication or clinical endpoints.
- GitHub Actions builds and tests the Java 21 project. The current test profile uses H2 in PostgreSQL compatibility mode with Flyway disabled; passing those tests does not validate PostgreSQL migrations or production suitability.

## Stack

Java 21 · Spring Boot 3.5 · Spring Security · Spring Data JPA · PostgreSQL · Flyway · Hibernate Envers · JJWT · Maven

## Development setup

Requires Java 21 and Maven. For a local API instance, prepare an empty disposable PostgreSQL development database and set these environment variables:

| Variable | Development value |
| --- | --- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/sentinelcare` |
| `DB_USERNAME` | Local database user |
| `DB_PASSWORD` | Local database password |
| `JWT_SIGNING_KEY` | A randomly generated secret at least 32 bytes long |

Keep credentials out of source control. The PostgreSQL migration/startup path still needs independent integration validation.

Run locally on loopback only:

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local -Dspring-boot.run.arguments=--server.address=127.0.0.1
```

PowerShell:

```powershell
mvn spring-boot:run "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.arguments=--server.address=127.0.0.1"
```

The API defaults to port 8080. Local/test/demo profiles have deliberately insecure, hard-coded demonstration accounts (`admin` / `admin` and `clinician` / `clinician`). Do not expose these instances to other systems or networks. No production account directory or deployment configuration is provided.

### API overview

| Endpoint | Purpose |
| --- | --- |
| `GET /api/v1/health` | Public health check |
| `POST /api/v1/auth/login` | Authenticate and issue tracked JWT |
| `POST /api/v1/auth/activity` | Explicit user-activity notification |
| `POST /api/v1/auth/logout` | Revoke current session |
| `/api/v1/patients` | Patient records |
| `/api/v1/consents` | Consent management |
| `/api/v1/consult-notes` | Scoped clinical notes |
| `GET /api/v1/audit` | Administrator audit query |
| `GET /api/v1/audit/{entityType}/{entityId}` | Scoped entity audit query |

Clinical endpoints require authentication and relevant role/assignment checks. All examples and tests must use synthetic records.

### Running tests

```bash
mvn -B verify
```

The test database is in-memory H2. No external patient database is required for the test profile. CI runs this command on pushes and pull requests to main. Verify the current workflow result before merging; do not infer that tests pass simply because a workflow exists.

## Design and roadmap

1. Enforce review and passing CI; add PostgreSQL migration/integration tests.
2. Build persistent staff identity, department/role/permission assignments, MFA/identity-provider integration, login throttling and recoverable access.
3. Replace the prototype session registry with shared revocable storage; design safe token renewal without defeating idle expiry.
4. Build a durable, independently verifiable audit trail with protected keys, checkpoints, attributed reads and denial events.
5. Implement scoped, individually verified break-glass access and clinical downtime procedures; keep emergency access disabled until these prerequisites are proven.
6. Implement encrypted offline synchronization, conflict handling and reliable acknowledgement.
7. Deliver a complete clinical slice, with interoperability-oriented DTOs and accessible UI; build local-only opt-in privacy controls afterward.

Design documents:
- [Emergency access](docs/EMERGENCY_ACCESS_DESIGN.md)
- [Idle sessions and local camera privacy](docs/IDLE_AND_LOCAL_CAMERA_PRIVACY.md)

### Known limitations

The session registry is single-node and in-memory (restart revokes all sessions). The time-based cleanup does not impose a hard cap on concurrent sessions. Token expiry is not renewable yet; a 15-minute token expiry interrupts even active users. The server cannot independently prove that a browser activity event came from genuine human interaction. Audit entries and Envers revisions alone do not establish tamper evidence or full regulatory compliance. Clinical availability, backups, restore procedures, data retention and deletion, and production security need dedicated validation.
