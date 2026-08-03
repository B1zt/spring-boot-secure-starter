# Spring Boot Secure Starter

Three runnable Spring Boot 3 projects that show how authentication, authorization and deployment are
actually wired up, each with a web UI you can click through and a test suite that proves the security
rules hold.

[![CI](https://github.com/B1zt/spring-boot-secure-starter/actions/workflows/ci.yml/badge.svg)](https://github.com/B1zt/spring-boot-secure-starter/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4-brightgreen)
![License](https://img.shields.io/badge/license-MIT-blue)

Every project runs with a single `docker compose up`. Nothing needs to be installed but Docker.

## What is in here

| Project | What it demonstrates | Stack |
| --- | --- | --- |
| [01 Secure REST API](01-secure-rest-api) | JWT access tokens, rotating refresh tokens, role based access control, per owner data isolation | Spring Security, PostgreSQL, Flyway, OpenAPI, React |
| [02 OAuth2 and OIDC](02-oauth2-oidc-demo) | Authorization code flow with PKCE, a real consent screen, social login, why a public client gets no refresh token | Spring Authorization Server, resource server, React |
| [03 Microservice deployment](03-microservice-deployment) | Gateway routing, circuit breaker fallbacks, service to service calls, Kubernetes manifests, CI/CD | Spring Cloud Gateway, Docker, Kubernetes, GitHub Actions |

## Screenshots

All captured from the projects actually running, not mocked up. More in
[docs/screenshots](docs/screenshots).

| | |
| --- | --- |
| ![Sign in](docs/screenshots/01-login.jpg) | ![Task list as an admin](docs/screenshots/01-tasks-all.jpg) |
| Project 1, sign in | Project 1, an admin seeing every owner's tasks |
| ![Token inspector](docs/screenshots/01-token-inspector.jpg) | ![Role management](docs/screenshots/01-admin.jpg) |
| Project 1, the live token decoded | Project 1, role management behind `hasRole('ADMIN')` |
| ![Consent screen](docs/screenshots/02-consent.jpg) | ![Signed in with OIDC](docs/screenshots/02-dashboard.jpg) |
| Project 2, the consent screen that decides what the token can do | Project 2, granted scopes and both tokens decoded |
| ![Operations dashboard](docs/screenshots/03-dashboard.jpg) | ![Order rejected](docs/screenshots/03-order-rejected.jpg) |
| Project 3, three services behind one gateway | Project 3, an order refused for lack of stock |

## Quick start

```bash
git clone https://github.com/B1zt/spring-boot-secure-starter.git
cd spring-boot-secure-starter

# Project 1: JWT and role based access control
cd 01-secure-rest-api && docker compose up --build
# UI      http://localhost:8081
# Swagger http://localhost:8080/swagger-ui.html
# Sign in as admin@example.com / Password123!

# Project 2: OAuth2 and OIDC. Use 127.0.0.1, not localhost, it is the registered redirect host
cd 02-oauth2-oidc-demo && docker compose up --build
# UI       http://127.0.0.1:8082
# Provider http://127.0.0.1:9000
# Sign in as alice / Password123!

# Project 3: three services behind a gateway
cd 03-microservice-deployment && docker compose up --build
# Dashboard http://localhost:8085
# Gateway   http://localhost:8080
```

## Running the tests

```bash
# Every backend module
for module in 01-secure-rest-api/backend 02-oauth2-oidc-demo/auth-server \
              02-oauth2-oidc-demo/resource-api 03-microservice-deployment/gateway-service \
              03-microservice-deployment/order-service 03-microservice-deployment/inventory-service; do
  (cd "$module" && mvn -B verify)
done
```

The tests are the part worth reading. They are written to pin down the security behaviour rather than
to pad a coverage number:

| Test | What would break without it |
| --- | --- |
| `JwtServiceTest` | A token signed with another key, issued by another party, expired, or with a tampered signature is accepted |
| `AccessControlTest` | A manager reaches the admin area, or one user reads another user's data by guessing an id |
| `AuthFlowIntegrationTest` | A refresh token keeps working after it has been used once, or a login response reveals whether an email is registered |
| `PkceAuthorizationCodeFlowTest` | A code is redeemable without the matching verifier, replayable twice, or a public client is handed a refresh token |
| `ScopeEnforcementTest` | An endpoint ignores the scopes the user actually approved on the consent screen |
| `InventoryControllerTest` | Two concurrent orders for the last unit both succeed |
| `GatewayRoutingTest` | A dead backend hangs the caller instead of returning the fallback |

## Decisions worth explaining

A few things in here are deliberate, and they are the parts most likely to come up in a conversation
about this code.

**A public client does not get a refresh token.** Project 2 registers the browser app with no client
secret, and Spring Authorization Server will not issue it a refresh token, by design: a single page app
has nowhere to keep one. So the app holds a short lived access token and renews it against the provider
session with `prompt=none`. A second client, `bff-client`, is confidential and does get refresh tokens
with rotation, which is the shape a server side web app uses. Both paths are covered by tests.

**Refresh tokens are stored hashed and rotated.** In project 1 the refresh token is stored as a SHA-256
hash, so a database leak does not hand out usable tokens, and each use revokes the presented token and
issues a new one. Presenting a token twice fails.

**Access to someone else's record returns 404, not 403.** A 403 confirms the record exists. The tests
assert the 404.

**The database schema is owned by Flyway, not Hibernate.** `ddl-auto` is `validate`, so the application
refuses to start if the entities and the migrated schema have drifted apart.

**Errors do not leak internals.** A single handler maps known failures to status codes and logs the
detail server side, returning a generic message for anything unexpected. Login failures use the same
message for an unknown account and a wrong password.

**Containers run as a non-root user with a read only root filesystem.** The Kubernetes manifests drop
all capabilities, and memory is capped with `MaxRAMPercentage` rather than a fixed heap size so the JVM
sizes itself to the container limit.

## Layout

```
01-secure-rest-api/
  backend/          Spring Boot API, JWT and role based access control
  frontend/         React console: tasks, admin, token inspector
  docker-compose.yml
02-oauth2-oidc-demo/
  auth-server/      OpenID Connect provider, branded login and consent pages
  resource-api/     Resource server that enforces scopes
  frontend/         React SPA doing the PKCE flow by hand
  docker-compose.yml
03-microservice-deployment/
  gateway-service/  Spring Cloud Gateway with circuit breaker fallbacks
  order-service/    Calls inventory before confirming an order
  inventory-service/Stock levels and atomic reservations
  k8s/              Namespace, deployments, services, ingress, HPA, network policies
  dashboard/        React operations view
.github/workflows/
  ci.yml            Tests every module, builds every image, validates the manifests
  cd.yml            Publishes images to GHCR, rolls out to Kubernetes when configured
```

## Configuration

Nothing sensitive is baked into an image. Every service reads its configuration from the environment,
with development defaults so a fresh clone runs without setup.

| Variable | Used by | Default |
| --- | --- | --- |
| `JWT_SECRET` | Project 1 API | A development value. Override it anywhere real. |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Project 1 API | Local PostgreSQL |
| `SEED_DEMO_DATA` | Project 1 API | `true`. Creates the three demo accounts. |
| `ISSUER_URI` | Project 2 | `http://127.0.0.1:9000` |
| `GOOGLE_CLIENT_ID`, `GITHUB_CLIENT_ID`, and their secrets | Project 2 provider | Unset. See [social login](02-oauth2-oidc-demo#social-login). |
| `INVENTORY_BASE_URL` | Project 3 order service | `http://localhost:8082` |

The demo credentials in this repository are demo credentials. They exist so the projects are usable
immediately and are called out as such everywhere they appear.

## License

MIT. See [LICENSE](LICENSE).
