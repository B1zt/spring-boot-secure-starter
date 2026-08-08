# Microservice deployment

Three Spring Boot services behind a gateway, packaged for Docker and deployed to Kubernetes by GitHub
Actions, with an operations dashboard to watch it work.

## Architecture

```mermaid
flowchart TD
    B["Browser<br/>operations dashboard :8085"]
    ING["Ingress (nginx)<br/>the only way in"]

    subgraph ns ["Kubernetes namespace: shop"]
        direction TB
        G["gateway-service :8080<br/>routes &middot; retries on GET only<br/>circuit breaker &middot; time limiter"]
        O["order-service :8081<br/>confirms nothing until<br/>stock is reserved"]
        V["inventory-service :8082<br/>atomic reservations,<br/>never oversells"]
        FB["/fallback/*<br/>503 naming the failed service"]
    end

    B --> ING --> G
    G -->|"/api/orders/**"| O
    G -->|"/api/inventory/**"| V
    O -->|"POST /reservations<br/>2s timeout"| V
    G -.->|"backend down or slow"| FB
```

Only the gateway and the dashboard are published. The two backing services are ClusterIP only, and a
**default deny ingress policy** means nothing else in the cluster can reach them directly either.

The response codes carry the meaning:

| Code | Meaning | Who decided |
| --- | --- | --- |
| 201 | Stock reserved, order confirmed | inventory-service said yes |
| 409 | Not enough stock | inventory-service said no |
| 503 | Could not reach inventory at all | order-service refused to guess |

## Run it

```bash
docker compose up --build
```

| What | Where |
| --- | --- |
| Dashboard | http://localhost:8085 |
| Gateway | http://localhost:8080 |
| Configured routes | http://localhost:8080/actuator/gateway/routes |
| Metrics | http://localhost:8080/actuator/prometheus |

## What to try

**Place an order.** The order service does not trust its own view of stock. It calls inventory, waits for
a reservation, and only then confirms. Watch the status code against the table above.

The 409 versus 503 distinction is the point. "There is no stock" and "we could not check" are different
answers and get different codes. An order is never confirmed on a guess.

**Order `SKU-CABLE`.** It is out of stock, so you get a 409.

**Take a service down.**

```bash
docker compose stop inventory-service
```

The dashboard turns that row red within ten seconds. The gateway keeps answering: requests to the
inventory route return the circuit breaker fallback with a clear 503 instead of hanging. Bring it back
with `docker compose start inventory-service`.

**Watch the concurrency guarantee.** `SKU-LAPTOP` has three units. Ten simultaneous single unit
reservations produce exactly three successes, never four. There is a test for it.

## Deploying to Kubernetes

```bash
# A local cluster is enough
minikube start
minikube addons enable ingress

# Build the images into the cluster's Docker daemon so no registry is needed
eval $(minikube docker-env)
for service in gateway-service order-service inventory-service; do
  docker build -t "ghcr.io/OWNER/$service:latest" "$service"
done

kubectl apply -f k8s/
kubectl get pods -n shop -w

echo "$(minikube ip) shop.local" | sudo tee -a /etc/hosts
curl http://shop.local/api/inventory
```

`OWNER` is a placeholder. The CD workflow rewrites it to the repository owner at deploy time, so the
manifests do not have to be edited by hand.

### What the manifests set up

| File | Contains |
| --- | --- |
| `00-namespace.yaml` | The `shop` namespace |
| `01-configmap.yaml` | Everything that differs between environments, kept out of the images |
| `02`, `03`, `04` | A Deployment and a ClusterIP Service per service |
| `05-autoscaling.yaml` | A horizontal pod autoscaler on the gateway, and pod disruption budgets |
| `06-ingress.yaml` | The single ingress route, plus network policies |

Choices worth pointing at:

**Three probes, not one.** A startup probe with a generous threshold gives a slow JVM start all the time
it needs. Only after it passes do liveness and readiness take over with tight timings. Liveness restarts
a wedged container; readiness only removes it from the Service, which is what you want while a dependency
is briefly unavailable. Using one probe for both jobs means either restarting healthy pods or waiting far
too long to notice a dead one.

**A memory limit but no CPU limit.** Exceeding a memory limit gets a pod killed, so it is capped, and
`MaxRAMPercentage` keeps the heap under that cap. A CPU limit, on the other hand, throttles JVM startup
badly. Requests still ensure the scheduler reserves capacity.

**`maxUnavailable: 0` on rollouts,** so capacity never dips below the desired count while a new version
comes up.

**Default deny for ingress into the namespace,** then explicit allows. Without the deny, any compromised
pod anywhere in the cluster could reach these services directly and bypass the gateway.

**Non-root, read only root filesystem, all capabilities dropped,** with a small `emptyDir` mounted at
`/tmp` because the JVM still needs somewhere writable.

## CI/CD

`.github/workflows/ci.yml` runs on every push and pull request:

- tests all six backend modules in parallel, with `fail-fast: false` so one failure does not hide the rest
- type checks and builds all three UIs
- builds every container image, without pushing, so a fork's pull request needs no credentials
- validates the Kubernetes manifests against the real API schemas

`.github/workflows/cd.yml` runs on `main` and on `v*` tags:

- publishes the three service images to GitHub Container Registry, tagged with the branch, the short SHA,
  the semver version for tags, and `latest` on the default branch
- rewrites the `OWNER` placeholder and applies the manifests
- waits on `kubectl rollout status`, so a deployment whose pods never become ready fails the job rather
  than reporting success

The deploy job checks for a `KUBE_CONFIG` secret first and skips cleanly when there is none, so the
workflow stays green in a clone with no cluster attached instead of failing on every push. To enable it,
add a base64 encoded kubeconfig as the `KUBE_CONFIG` repository secret.

## Gateway configuration

Routes are declared in `application.yml` rather than in code, so the same image can be repointed with a
ConfigMap. Each route has:

- **Retries, on GET only.** Retrying a POST could place the same order twice.
- **A circuit breaker** with a fallback route that returns a clear 503 naming the service that is down.
- **A time limiter,** so a slow backend fails fast instead of tying up the gateway.

## Tests

```bash
cd gateway-service   && mvn verify   # 5 tests
cd order-service     && mvn verify   # 10 tests
cd inventory-service && mvn verify   # 6 tests
```

- `GatewayRoutingTest` points the routes at a port nothing is listening on and asserts the fallback
  answers with a 503 naming the right service, which is the behaviour that matters when a backend dies.
- `InventoryClientTest` stubs the HTTP call and covers the failure cases: a server error and a malformed
  body both come back as "could not check" rather than as a rejection.
- `OrderControllerTest` maps each of the client's three possible answers to the status code a caller
  should see.
- `InventoryControllerTest` includes the concurrency test that proves reservations never oversell.

## Before running this anywhere real

- **State is in memory.** Orders and stock levels live in a `ConcurrentHashMap`, so they are per instance
  and vanish on restart. Real services need a database, and the reservation needs to be a transaction
  rather than a map update.
- **There is no authentication.** Project 2 in this repository is the piece that belongs in front of
  these routes. The gateway is the right place to validate a token once.
- **Add distributed tracing.** Micrometer Tracing with an OpenTelemetry exporter would make a request
  followable across all three services, which is the first thing you miss when debugging.
- Pin image tags to a digest rather than `latest`, and set an image pull policy of `Always` if you do keep
  a moving tag.
