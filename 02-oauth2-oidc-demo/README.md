# OAuth2 and OpenID Connect demo

A complete OpenID Connect setup: a provider, a resource server, and a browser app that runs the
authorization code flow with PKCE by hand so every step is visible.

Three parts, all of them real rather than mocked:

| Part | Port | Role |
| --- | --- | --- |
| `auth-server` | 9000 | The identity provider. Issues tokens, hosts the login and consent screens. |
| `resource-api` | 9090 | A protected API. Verifies tokens against the provider's public keys and enforces scopes. |
| `frontend` | 8082 in Docker, 5174 in dev | A public client. No secret, so PKCE is mandatory. |

## Architecture

```mermaid
sequenceDiagram
    autonumber
    participant U as User
    participant SPA as React SPA<br/>(public client)
    participant AS as Authorization Server<br/>:9000
    participant RS as Resource Server<br/>:9090

    Note over SPA: verifier generated here,<br/>kept in session storage
    SPA->>AS: /oauth2/authorize<br/>code_challenge = S256(verifier)
    AS->>U: login page (provider's own origin)
    U->>AS: credentials
    AS->>U: consent screen: which scopes?
    U->>AS: approves a subset
    AS->>SPA: redirect with authorization code
    SPA->>AS: /oauth2/token<br/>code + code_verifier
    Note over AS: recomputes the hash.<br/>A stolen code alone is useless
    AS->>SPA: id token + access token<br/>(no refresh token: client is public)
    SPA->>RS: Bearer access token
    RS->>AS: fetch JWKS once, cache it
    Note over RS: verifies signature locally,<br/>no shared secret, no call per request
    RS->>SPA: 200 if scope granted, 403 if not
```

The two arrows that matter most are the last one and the consent step. What the user ticks decides
what the token carries, and the **resource server**, not the UI, is what enforces it.

## Run it

```bash
docker compose up --build
```

Then open **http://127.0.0.1:8082**.

Use `127.0.0.1` rather than `localhost`. They are the same machine but not the same origin, and
`127.0.0.1` is the loopback form registered as the redirect URI, which is what the OAuth guidance for
browser and native clients recommends.

Sign in as `alice` or `bob`, password `Password123!`. `bob` also has the ADMIN role, which the delete
endpoint requires.

| What | Where |
| --- | --- |
| Client app | http://127.0.0.1:8082 |
| Discovery document | http://127.0.0.1:9000/.well-known/openid-configuration |
| Public keys | http://127.0.0.1:9000/oauth2/jwks |
| Resource API docs | http://127.0.0.1:9090/swagger-ui.html |

## Running it without Docker

```bash
cd auth-server   && mvn spring-boot:run    # 9000
cd resource-api  && mvn spring-boot:run    # 9090
cd frontend      && npm install && npm run dev   # http://127.0.0.1:5174
```

## What to try

1. **Sign in.** You are redirected to the provider, authenticate there, and approve the scopes. The
   client app never sees your password.
2. **Untick `messages.write` on the consent screen.** Sign in, then try to post a message. The API
   returns 403 while reading keeps working. The token, not the UI, is what changed.
3. **Watch the access token expire.** It lives five minutes. The dashboard counts down.
4. **Click "Renew silently".** The app asks for a new code with `prompt=none`. Because the session at the
   provider is still alive, you get a fresh token with no login form.
5. **Sign out, then sign in again.** The consent screen is skipped, because consent is remembered per
   user and per client until a new scope is requested.

## The three clients, and why they differ

| Client | Authentication | Refresh token | Why |
| --- | --- | --- | --- |
| `spa-client` | None, public | No | A browser app cannot keep a secret, so PKCE replaces one. Spring Authorization Server refuses to issue a refresh token to a client authenticated with `none`, by design. |
| `bff-client` | Client secret | Yes, rotated | The shape a server side web app or a backend for frontend uses. It can protect a secret, so it can be trusted with a long lived token. |
| `service-client` | Client secret | Not applicable | Client credentials grant. No user is involved, so there is no ID token. |

That first row is the most common misconception about SPAs and OAuth. The demo does not paper over it:
the UI shows "Refresh token: not issued" and renews with `prompt=none` instead.

## How PKCE works here

`frontend/src/oauth.ts` implements it directly rather than through a library, because the whole point is
to see the mechanism.

1. A random verifier is generated in the browser and kept in session storage.
2. Only its SHA-256 hash, the code challenge, travels to the provider in the authorization request.
3. The provider returns an authorization code to the redirect URI.
4. The code is exchanged for tokens **together with the original verifier**.

Step 4 is the protection. An attacker who intercepts the code from the redirect cannot redeem it, because
the verifier never left the browser and the hash in the request cannot be reversed. The `state` parameter
is checked separately, which is what makes a forged callback useless.

## Scopes on the resource server

| Endpoint | Requires |
| --- | --- |
| `GET /api/profile` | Any valid token |
| `GET /api/messages` | `messages.read` |
| `POST /api/messages` | `messages.write` |
| `DELETE /api/messages/{id}` | `messages.write` **and** the ADMIN role |

Scopes and roles are kept in separate namespaces on purpose: scopes become `SCOPE_*` authorities and the
provider's `roles` claim becomes `ROLE_*`. A scope named `ADMIN` therefore cannot be mistaken for the
ADMIN role. There is a test for exactly that.

The resource server holds no shared secret. It is configured with the issuer URI, fetches the provider's
public keys from the discovery document, and verifies every signature locally, so it never calls the
provider per request.

## Social login

Off by default, because a login page offering "Continue with Google" that cannot work is worse than no
button at all. The login page only renders providers that were actually configured.

To turn it on, create the credentials:

- Google, at https://console.cloud.google.com/apis/credentials, with redirect URI
  `http://127.0.0.1:9000/login/oauth2/code/google`
- GitHub, at https://github.com/settings/developers, with callback URL
  `http://127.0.0.1:9000/login/oauth2/code/github`

Then run with the `social` profile:

```bash
SPRING_PROFILES_ACTIVE=social \
GOOGLE_CLIENT_ID=... GOOGLE_CLIENT_SECRET=... \
GITHUB_CLIENT_ID=... GITHUB_CLIENT_SECRET=... \
docker compose up --build
```

## Tests

```bash
cd auth-server  && mvn verify   # 10 tests
cd resource-api && mvn verify   # 10 tests
```

`PkceAuthorizationCodeFlowTest` drives the entire flow through the real endpoints: authorize, consent,
token exchange, refresh. It also pins down the failures that matter, because a flow that only works on
the happy path is not secure:

- a verifier that does not match the challenge is rejected
- an authorization code cannot be redeemed twice
- a request without PKCE parameters is refused, since the client requires proof of key
- an unknown client gets a 400 rather than a redirect, because the redirect target cannot be trusted
- the JWK set never exposes private key material

`ScopeEnforcementTest` covers the resource server, and `JwtAuthenticationConverterTest` covers the claim
to authority mapping directly, because the MockMvc test helper builds its own authorities and would not
otherwise exercise it.

## Before running this anywhere real

- **The signing key is generated at every startup.** Convenient for a demo, wrong for a deployment: a
  restart invalidates every issued token. Load a persistent key from a keystore or secret manager.
- **Registered clients, authorizations and consents are in memory.** Swap the `InMemory*` beans for the
  JDBC backed ones so they survive a restart and can be shared across instances. The beans are declared
  explicitly in `AuthorizationServerConfig` to make that a one line change.
- **Users are in memory.** Replace the `UserDetailsService` bean with a database or directory backed one.
- **Serve everything over TLS** and set the issuer to the public HTTPS URL.
- Replace `bff-secret` and `service-secret`.
