# Secure Spring Boot REST API

A task API secured with JWT access tokens, rotating refresh tokens and role based access control, with a
React console on top of it.

## Architecture

```mermaid
flowchart TD
    B["Browser<br/>React console :8081"]

    subgraph api ["Spring Boot API :8080"]
        direction TB
        JF["JwtAuthenticationFilter<br/>verify signature, issuer, expiry<br/>claims &rarr; GrantedAuthority"]
        FC["Filter chain rules<br/>/api/admin/** &rarr; hasRole('ADMIN')<br/>/api/auth/** &rarr; permitAll"]
        MS["@PreAuthorize on methods<br/>hasAnyRole('MANAGER','ADMIN')"]
        SV["Service layer<br/>owner check &rarr; 404, not 403"]
        EH["GlobalExceptionHandler<br/>generic bodies, detail logged server side"]
    end

    DB[("PostgreSQL<br/>schema owned by Flyway<br/>Hibernate set to validate")]

    B -->|"Authorization: Bearer &lt;jwt&gt;"| JF
    JF --> FC --> MS --> SV --> DB
    SV -.-> EH
    B -->|"POST /api/auth/login"| FC
    B -->|"POST /api/auth/refresh<br/>old token revoked, new pair issued"| FC
```

The access token is never stored server side. The only thing in the database is a **SHA-256 hash** of
each refresh token, so a database dump yields nothing usable.

## Run it

```bash
docker compose up --build
```

| What | Where |
| --- | --- |
| UI | http://localhost:8081 |
| API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI document | http://localhost:8080/v3/api-docs |
| Health | http://localhost:8080/actuator/health |

Three accounts are seeded on first start. The password for all of them is `Password123!`.

| Email | Roles | Sees |
| --- | --- | --- |
| `admin@example.com` | ADMIN, USER | Everything, including user and role management |
| `manager@example.com` | MANAGER, USER | Every task, but not the admin area |
| `user@example.com` | USER | Only their own tasks |

## Running it without Docker

```bash
# A PostgreSQL instance is expected on localhost:5432
cd backend  && mvn spring-boot:run
cd frontend && npm install && npm run dev   # http://localhost:5173
```

## The UI

Four screens, each there to make one thing visible:

- **Sign in** switches between login and registration, with one click buttons for the seeded accounts.
- **Tasks** lists what the presented token is allowed to see. A manager or admin gets an extra
  "Everyone" toggle that a plain user does not.
- **Token inspector** decodes the access token, counts down its expiry, and lets you rotate the pair and
  watch the refresh token change.
- **Admin** grants and revokes roles. It is only reachable with the ADMIN role, and the same endpoints
  return 403 to anyone else.

## Endpoints

| Method | Path | Who |
| --- | --- | --- |
| POST | `/api/auth/register` | Anyone |
| POST | `/api/auth/login` | Anyone |
| POST | `/api/auth/refresh` | Anyone holding a valid refresh token |
| POST | `/api/auth/logout` | Authenticated. Revokes every refresh token for the caller. |
| GET | `/api/auth/me` | Authenticated |
| GET, POST | `/api/tasks` | Authenticated. Scoped to the caller. |
| GET | `/api/tasks/all` | MANAGER or ADMIN |
| GET, PUT, DELETE | `/api/tasks/{id}` | The owner, or a MANAGER or ADMIN |
| GET | `/api/admin/users` | ADMIN |
| PUT | `/api/admin/users/{id}/roles` | ADMIN |
| GET | `/api/admin/stats` | ADMIN |

## Trying it from the command line

```bash
# Log in and keep the access token
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"user@example.com","password":"Password123!"}' | jq -r .accessToken)

# Use it
curl -s http://localhost:8080/api/tasks -H "Authorization: Bearer $TOKEN" | jq

# A plain user is refused the admin area
curl -s -o /dev/null -w '%{http_code}\n' http://localhost:8080/api/admin/users \
  -H "Authorization: Bearer $TOKEN"     # 403

# And refused without a token at all
curl -s -o /dev/null -w '%{http_code}\n' http://localhost:8080/api/tasks   # 401
```

## How the security is put together

**Stateless authentication.** No sessions, no server side token store for access tokens. A filter reads
the `Authorization` header, verifies the signature, issuer and expiry, and populates the security
context from the token's claims. A token that fails any check is treated as no token at all rather than
as an error, so anonymous access rules still apply.

**Two layers of authorization.** Coarse rules live in the filter chain, so `/api/admin/**` is closed to
non-admins before a controller is ever reached. Finer rules live on the methods with `@PreAuthorize`,
and ownership checks live in the service layer where the data is.

**Refresh tokens are hashed and single use.** Stored as a SHA-256 hash so a database dump does not yield
working tokens. Refreshing revokes the presented token in the same transaction and issues a new pair, so
a stolen token stops working the moment either party uses it.

**Password hashing** is BCrypt, and a registration requires at least 10 characters.

**Flyway owns the schema.** Hibernate is set to `validate`, so a mismatch between the entities and the
migrations fails startup instead of silently altering tables in production.

## Tests

```bash
cd backend && mvn verify
```

16 tests across three classes:

- `JwtServiceTest` rejects tokens signed with the wrong key, from the wrong issuer, expired, and
  tampered with.
- `AuthFlowIntegrationTest` walks register, use, refresh, and asserts the old refresh token is dead. It
  also asserts that a wrong password and an unknown account produce an identical response, so the API
  cannot be used to enumerate registered emails.
- `AccessControlTest` asserts the role boundaries and that one user gets a 404, not a 403, for another
  user's task.

Tests run against in-memory H2 in PostgreSQL compatibility mode, with Flyway disabled, so `mvn verify`
needs no database and no Docker.

## Before running this anywhere real

- Set `JWT_SECRET` to a value from a secret manager. The default in `application.yml` is a development
  placeholder and is committed on purpose so a fresh clone starts.
- Set `SEED_DEMO_DATA=false`.
- Put it behind TLS. Bearer tokens over plain HTTP are readable in transit.
- Narrow `CORS_ALLOWED_ORIGINS` to the real front end origin.
- Consider shortening the 15 minute access token lifetime, and add rate limiting on `/api/auth/login`.
