# oncall-lens end-to-end environment

This directory holds the end-to-end stack and the JUnit 5 suite. The tests start real backends with Testcontainers. They do not require `e2e/docker-compose.yml` to be running. Compose is only for manual exploration.

The invented incident is a LumenCart `checkout-api` 2.14.0 deploy that shrinks the Redis pool, then a latency spike, errors, a page, tickets, Slack chatter, and a matching runbook. All SaaS traffic goes to WireMock. All names, tokens, and payloads are fictional.

## Requirements

- Java 21
- Maven 3.8+
- Docker Engine with permission to start containers
- About 6 GB of free RAM for the default stack (OpenSearch and Keycloak are the heavy pieces). The optional K3s profile needs another 1–2 GB.
- Network access on the first run so Testcontainers can pull images

The suite keeps containers as a JVM singleton so stdio and HTTP tests share one stack.

## One-command run

From the repository root:

```bash
make e2e
# or
./scripts/e2e.sh
```

That builds `target/oncall-lens.jar`, starts the Testcontainers stack, runs the stdio and HTTP suites, and writes `docs/e2e-results.md` plus `e2e/target/e2e-report/index.html`.

Kubernetes tests are included in `make e2e` when the machine can start K3s. Skip them with:

```bash
E2E_SKIP_K8S=1 make e2e
```

## Subsets

```bash
./scripts/e2e.sh stdio     # @Tag("stdio")
./scripts/e2e.sh http      # @Tag("http")  OIDC, PII, audit, approvals
./scripts/e2e.sh oauth     # Slack OAuth refresh against WireMock
./scripts/e2e.sh stack     # stdio + HTTP, no K3s
./scripts/e2e.sh k8s       # K3sContainer rollout, events, OOMKill
./scripts/e2e.sh scenario  # incident stories and adversarial cases
./scripts/e2e.sh scenario2 # protocol, TLS, vendor drift, and scale
./scripts/e2e.sh scenario3 # root-cause ranking, outage patterns, and compliance
./scripts/e2e.sh scenario4 # auto-investigation, topology, and incident memory
./scripts/e2e.sh scenario5 # infrastructure and financial-services failure scenarios
./scripts/e2e.sh scenario6 # multi-incident noise, data edges, memory, security, and finance
./scripts/e2e.sh v060      # web console, Slack/Teams bot, and postmortems
./scripts/e2e.sh nightly   # 50k knowledge chunks and a 10-minute soak
make e2e-k8s
```

Maven equivalents:

```bash
./scripts/install-modules.sh
mvn -DskipTests package
mvn -f e2e/pom.xml test
mvn -f e2e/pom.xml test -De2e.groups=stdio
mvn -f e2e/pom.xml test -De2e.excludedGroups=k8s
```

## Manual Compose stack

```bash
docker compose -f e2e/docker-compose.yml up -d
```

Published ports:

| Service | URL |
| --- | --- |
| Grafana | http://127.0.0.1:3000 (admin/admin) |
| Prometheus | http://127.0.0.1:9090 |
| Loki | http://127.0.0.1:3100 |
| Tempo | http://127.0.0.1:3200 |
| OpenSearch | http://127.0.0.1:9200 |
| InfluxDB | http://127.0.0.1:8086 |
| Postgres | localhost:5433 |
| Keycloak | http://127.0.0.1:8180 |
| WireMock | http://127.0.0.1:8089 |
| sample app | http://127.0.0.1:8088/metrics |

Compose does not seed WireMock or the metrics stores. The JUnit seeder does that when the Testcontainers suite runs.

Keycloak users (realm `lumencart`):

| User | Password | Group |
| --- | --- | --- |
| alex | alex-e2e-pass | sre |
| sam | sam-e2e-pass | sre |
| pat | pat-e2e-pass | payments |

## What the suite asserts

- Tool listing over stdio and Streamable HTTP
- Every read tool against the live stack
- `what_changed` finds the 2.14.0 deploy
- `kb_search` returns the checkout-api runbook
- `generate_incident_report` timeline contains deploy, spike, alert, and ticket
- Keycloak token accepted, bad token rejected, team KB ACL enforced
- PII redaction on HTTP
- Audit rows in Postgres
- Write tools return a pending approval and execute only after `approve_action`, with WireMock seeing the vendor call once
- Slack OAuth refresh against a WireMock token endpoint
- Optional K3s profile: sample deploy, broken rollout, OOMKill. The K3sContainer uses `--flannel-backend=host-gw` so the node can become Ready on Docker hosts that cannot create VXLAN interfaces.

## CI

`.github/workflows/e2e.yml` runs the Compose-free Testcontainers suite on push to `main`, nightly, and manual dispatch. Unit tests stay in `.github/workflows/ci.yml`. The Kubernetes profile runs only when a manual dispatch sets `kubernetes=true`.
