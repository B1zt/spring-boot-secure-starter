# Screenshots

Captured from the projects running under `docker compose`, not mocked up.

The machine these were taken on already had 5432, 8080, 8081 and 9090 in use, so the stacks were
published on spare ports for the capture. That is why a few images show `localhost:18080` and
`127.0.0.1:19090` where the READMEs say `8080` and `9090`. Nothing else differs.

| File | Shows |
| --- | --- |
| `01-login.jpg` | Sign in, with one click buttons for the seeded demo accounts |
| `01-tasks-own.jpg` | The task list scoped to the signed in account |
| `01-tasks-all.jpg` | The same page as an admin, with the "Everyone" toggle showing all four seeded tasks across three owners |
| `01-token-inspector.jpg` | The live access token, decoded, counting down to expiry |
| `01-admin.jpg` | Role management, reachable only with the ADMIN role |
| `01-swagger.jpg` | The generated OpenAPI document, with a lock on every protected endpoint |
| `02-landing.jpg` | The public client before sign in, explaining what the PKCE flow will do |
| `02-provider-login.jpg` | The identity provider's own login page, on its own origin |
| `02-consent.jpg` | The consent screen, with all four requested scopes |
| `02-consent-narrowed.jpg` | The same screen with `messages.write` unticked, which narrows the token that gets issued |
| `02-dashboard.jpg` | The result: `messages.write` struck through, absent from the access token's `scope` array, and "Refresh token: not issued" because the client is public |
| `02-scope-denied.jpg` | Trying to post with that narrowed token. The resource server returns 403, so the consent decision is what actually enforced it. |
| `03-dashboard.jpg` | Three services behind one gateway, with health, stock and orders |
| `03-order-rejected.jpg` | An order refused because inventory had no stock, surfaced as a 409 |

The 02 sequence is worth reading in order. It is the whole argument of that project: what you tick on
the consent screen ends up in the token, and the API, not the UI, is what enforces it.
