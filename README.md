# oncall-lens

[![CI](https://github.com/code-int-123/oncall-lens/actions/workflows/ci.yml/badge.svg)](https://github.com/code-int-123/oncall-lens/actions/workflows/ci.yml)
[![E2E](https://github.com/code-int-123/oncall-lens/actions/workflows/e2e.yml/badge.svg)](https://github.com/code-int-123/oncall-lens/actions/workflows/e2e.yml)
[![coverage](https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/code-int-123/oncall-lens/main/docs/coverage-badge.json)](docs/e2e-results.md)

Self-hosted [Model Context Protocol](https://modelcontextprotocol.io) server for production support and incident response.

One MCP server lets an AI assistant (Claude Desktop, Cursor, VS Code, and other MCP clients) look across a team's alerting, observability, ticketing, and chat tools, then rank likely root causes against that team's own runbooks and postmortems.

This repository is the **free, fully usable open-source version**. Every connector, knowledge-base feature, and analysis tool in this tree is available under Apache-2.0. There is no feature gating and no licence key.

## Why oncall-lens

- **Self-hostable.** Run it on a laptop, a VM, or inside your network.
- **Data stays with you.** Vendor API calls go from your process to the APIs you configure. The knowledge base is a local SQLite store by default, with optional Postgres. There is no telemetry.
- **One MCP for ops tools.** Alerts, incidents, errors, metrics, tickets, CMDB items, and incident-channel history are normalised into LLM-friendly tools.
- **KB-grounded suggestions.** `suggest_root_causes` returns ranked hypotheses with evidence, cited runbook or postmortem sections, confidence, and next checks. It never claims certainty.

## Requirements

- Java 21 to run the jar
- Maven 3.8+ to build from source
- Optional: Docker and Docker Compose

## 5-minute quickstart

Demo mode uses invented LumenCart sample data. No vendor accounts are required.

### Docker

```bash
docker compose up --build
```

The Compose file starts demo mode on Streamable HTTP at `http://127.0.0.1:8080/mcp`.

stdio demo in Docker:

```bash
docker build -t oncall-lens:0.6.0 .
docker run --rm -i oncall-lens:0.6.0 --demo
```

### Jar

```bash
./scripts/install-modules.sh
mvn -q -DskipTests package
java -jar target/oncall-lens.jar --demo --ingest-only
```

Call the demo tools with MCP Inspector:

```bash
npx @modelcontextprotocol/inspector --cli \
  java -jar target/oncall-lens.jar --demo \
  --method tools/call --tool-name list_active_alerts \
  --tool-args-json '{"service":"checkout-api"}'

npx @modelcontextprotocol/inspector --cli \
  java -jar target/oncall-lens.jar --demo \
  --method tools/call --tool-name correlate_incident \
  --tool-args-json '{"service":"checkout-api","incidentId":"INC-4821","channel":"inc-4821"}'

npx @modelcontextprotocol/inspector --cli \
  java -jar target/oncall-lens.jar --demo \
  --method tools/call --tool-name suggest_root_causes \
  --tool-args-json '{"service":"checkout-api","incidentId":"INC-4821"}'

npx @modelcontextprotocol/inspector --cli \
  java -jar target/oncall-lens.jar --demo \
  --method tools/call --tool-name generate_incident_report \
  --tool-args-json '{"incidentId":"INC-4821","service":"checkout-api","channel":"inc-4821","format":"markdown"}'
```

The sample incident is a checkout-api latency spike after a deploy that reduced the Redis pool size. Demo runbooks and postmortems live in `demo/kb/`. A recording script is in [docs/demo-recording.md](docs/demo-recording.md). A demo-mode incident report is in [docs/sample-incident-report.md](docs/sample-incident-report.md). Change and trace sources are documented in [docs/change-data.md](docs/change-data.md). Shared HTTP security is documented in [docs/security.md](docs/security.md). Unattended investigation is in [docs/auto-investigation.md](docs/auto-investigation.md), topology in [docs/topology.md](docs/topology.md), and incident memory in [docs/incident-memory.md](docs/incident-memory.md). The web console is in [docs/console.md](docs/console.md), the Slack and Teams bot in [docs/incident-bot.md](docs/incident-bot.md), postmortems in [docs/postmortems.md](docs/postmortems.md), and the public RCA benchmark in [docs/benchmark.md](docs/benchmark.md). Parallel test execution is in [docs/parallel-tests.md](docs/parallel-tests.md).

## Build and run

```bash
./scripts/install-modules.sh
mvn test
mvn -DskipTests package
make e2e
```

`connector-api` and `connector-testkit` are not published to Maven Central. Install them into the local repository before `mvn test` or `mvn package`. `make test` and `./scripts/e2e.sh` do that install first.

Unit tests stay in `mvn test`. The Testcontainers end-to-end suite lives in [`e2e/`](e2e/README.md) and is also available as `./scripts/e2e.sh`.

stdio (default, used by Claude Desktop, Cursor, and VS Code):

```bash
java -jar target/oncall-lens.jar --config config/oncall-lens.example.yaml
```

Streamable HTTP:

```bash
java -jar target/oncall-lens.jar --transport http --config oncall-lens.yaml
# MCP endpoint: http://127.0.0.1:8080/mcp
```

Useful flags: `--demo`, `--transport stdio|http`, `--config PATH`, `--check-config`, `--ingest`, `--ingest-only`.

Test the configuration before connecting a client:

```bash
java -jar target/oncall-lens.jar --check-config --config oncall-lens.yaml
```

It sends small read-only requests to every configured alert, ticket, chat, change, trace, and metrics source, reports incomplete settings, and exits with 1 if anything fails. See [docs/check-config.md](docs/check-config.md).

Environment overrides include `ONCALL_LENS_DEMO`, `ONCALL_LENS_TRANSPORT`, `ONCALL_LENS_WRITES_ENABLED`, `ONCALL_LENS_CONFIG`, `ONCALL_LENS_DATA_DIR`, and `ONCALL_LENS_KB_STORAGE`.

## MCP client configs

Replace `/absolute/path/to/oncall-lens.jar` with the built jar. For live connectors, drop `--demo` and pass `--config` or export credential environment variables in the same `env` block.

### Claude Desktop

`claude_desktop_config.json`:

```json
{
  "mcpServers": {
    "oncall-lens": {
      "command": "java",
      "args": ["-jar", "/absolute/path/to/oncall-lens.jar", "--demo"]
    }
  }
}
```

### Cursor

`.cursor/mcp.json`:

```json
{
  "mcpServers": {
    "oncall-lens": {
      "command": "java",
      "args": ["-jar", "/absolute/path/to/oncall-lens.jar", "--demo"]
    }
  }
}
```

HTTP example:

```json
{
  "mcpServers": {
    "oncall-lens-http": {
      "url": "http://127.0.0.1:8080/mcp"
    }
  }
}
```

### VS Code

`.vscode/mcp.json`:

```json
{
  "servers": {
    "oncall-lens": {
      "type": "stdio",
      "command": "java",
      "args": ["-jar", "/absolute/path/to/oncall-lens.jar", "--demo"]
    }
  }
}
```

## Configuration

Copy `config/oncall-lens.example.yaml` to `oncall-lens.yaml`. Environment variables override YAML. A connector is enabled only when its credentials are present.

Auth is API tokens or vendor-supported token schemes. Username/password browser login and scraping are not supported.

Jira and Confluence use Atlassian API tokens with the account email (HTTP Basic). Zendesk uses email + API token. ServiceNow prefers a pre-issued OAuth access token; a dedicated Table API integration user is also supported. These are official API credentials, not interactive browser passwords.

### Process

| Setting | YAML | Environment |
| --- | --- | --- |
| Demo mode | `demo` | `ONCALL_LENS_DEMO` |
| Write tools | `writesEnabled` | `ONCALL_LENS_WRITES_ENABLED` |
| Transport | `transport` | `ONCALL_LENS_TRANSPORT` |
| HTTP bind | `http.host`, `http.port` | `ONCALL_LENS_HTTP_HOST`, `ONCALL_LENS_HTTP_PORT` |
| Data directory | `dataDir` | `ONCALL_LENS_DATA_DIR` |
| Config file | `--config` | `ONCALL_LENS_CONFIG` |

### Knowledge base

| Setting | YAML | Environment |
| --- | --- | --- |
| Document folders | `kb.paths` | |
| Storage backend | `kb.storage` (`sqlite` default, or `postgres`) | `ONCALL_LENS_KB_STORAGE` |
| SQLite file | `kb.store` | `ONCALL_LENS_KB_STORE` |
| Postgres JDBC URL | `kb.postgres.url` | `ONCALL_LENS_POSTGRES_URL` |
| Postgres user | `kb.postgres.user` | `ONCALL_LENS_POSTGRES_USER` |
| Postgres password | `kb.postgres.password` | `ONCALL_LENS_POSTGRES_PASSWORD` |
| Embeddings | `kb.embeddingProvider` (`local`, `openai`, `azure-openai`, `ollama`, `bedrock`, `gemini`, `vertex`, `cohere`, `voyage`, `mistral`, `jina`, `bge-m3`, `multilingual-e5`, `hash`) | `ONCALL_LENS_EMBEDDING_PROVIDER` |
| Embedding batch / retry | `kb.embeddingBatchSize`, `kb.embeddingMaxRetries`, `kb.embeddingRetryBackoffMs` | |
| Local model cache | `kb.embeddingCacheDir` | `ONCALL_LENS_EMBEDDING_CACHE_DIR` |
| Ingest on start | `kb.ingestOnStart` | |
| Include Confluence | `kb.includeConfluence` | |
| OpenAI-compatible embeddings | `kb.openai.baseUrl`, `kb.openai.model` | `OPENAI_API_KEY`, `OPENAI_BASE_URL`, `OPENAI_EMBEDDING_MODEL` |

Provider-specific YAML and environment variables are documented in [docs/embedding-providers.md](docs/embedding-providers.md). The index stores provider, model, and dimension and re-embeds automatically when they change.

Optional Postgres:

```bash
docker compose --profile postgres up -d postgres
```

Then set `kb.storage: postgres` and `kb.postgres.url: jdbc:postgresql://localhost:5432/oncalllens`.

### Connectors

| Connector | YAML | Environment variables |
| --- | --- | --- |
| PagerDuty | `pagerduty.apiToken`, optional `pagerduty.apiBase` | `PAGERDUTY_API_TOKEN` |
| Opsgenie | `opsgenie.apiKey`, optional `opsgenie.apiBase` | `OPSGENIE_API_KEY` |
| Sentry | `sentry.authToken`, `sentry.organization`, optional `sentry.apiBase` | `SENTRY_AUTH_TOKEN`, `SENTRY_ORG` |
| Grafana | `grafana.url`, `grafana.token`, optional datasource UIDs | `GRAFANA_URL`, `GRAFANA_TOKEN`, `GRAFANA_PROMETHEUS_UID`, `GRAFANA_LOKI_UID` |
| Datadog | `datadog.apiKey`, `datadog.appKey`, optional `datadog.site` | `DATADOG_API_KEY`, `DATADOG_APP_KEY`, `DATADOG_SITE` |
| Jira Service Management | `jira.baseUrl`, `jira.email`, `jira.apiToken` | `JIRA_BASE_URL`, `JIRA_EMAIL`, `JIRA_API_TOKEN` |
| Zendesk | `zendesk.subdomain`, `zendesk.email`, `zendesk.apiToken` | `ZENDESK_SUBDOMAIN`, `ZENDESK_EMAIL`, `ZENDESK_API_TOKEN` |
| Slack | `slack.botToken` | `SLACK_BOT_TOKEN` |
| Confluence | `confluence.baseUrl`, `confluence.email`, `confluence.apiToken`, optional `confluence.spaceKey` | `CONFLUENCE_BASE_URL`, `CONFLUENCE_EMAIL`, `CONFLUENCE_API_TOKEN`, `CONFLUENCE_SPACE_KEY` |
| ServiceNow | `servicenow.url` or `servicenow.instance`, `servicenow.token` or `servicenow.user` + `servicenow.password` | `SERVICENOW_URL`, `SERVICENOW_INSTANCE`, `SERVICENOW_TOKEN`, `SERVICENOW_USER`, `SERVICENOW_PASSWORD` |

### Metrics sources

Configure any number of sources under `metrics.sources`. MCP tools take the source `name`. All backends use the JDK HTTP client.

| Source type | YAML | Environment shortcuts |
| --- | --- | --- |
| Prometheus, Thanos, Grafana Mimir, Cortex, VictoriaMetrics | `type: prometheus\|thanos\|mimir\|cortex\|victoriametrics`, `url`, optional `tenant` / `tenantHeader` (default `X-Scope-OrgID`), `bearerToken` or `username`+`password`, optional `defaultQuery` | `PROMETHEUS_URL`, `THANOS_URL`, `MIMIR_URL`, `CORTEX_URL`, `VICTORIAMETRICS_URL`, plus matching `*_TOKEN`, `*_USER`, `*_PASSWORD`, `*_TENANT` |
| InfluxDB | `type: influxdb`, `url`, `token`, `org`, `bucket`, `version: v2` (Flux) or `v3` (SQL), optional `database` | `INFLUX_URL`, `INFLUX_TOKEN`, `INFLUX_ORG`, `INFLUX_BUCKET`, `INFLUX_VERSION`, `INFLUX_DATABASE` |
| Elasticsearch / OpenSearch | `type: elasticsearch\|opensearch`, `url`, `apiKey` or `bearerToken` or basic auth, `index`, `logIndex` | `ELASTICSEARCH_URL`, `ELASTICSEARCH_API_KEY`, `ELASTICSEARCH_TOKEN`, `ELASTICSEARCH_USER`, `ELASTICSEARCH_PASSWORD`, `ELASTICSEARCH_INDEX`, `ELASTICSEARCH_LOG_INDEX`, `OPENSEARCH_URL` |

### Incident reports

| Setting | YAML | Environment |
| --- | --- | --- |
| Template directory | `report.templatesDir` | `ONCALL_LENS_REPORT_TEMPLATES_DIR` |
| Default format | `report.defaultFormat` | |

Template variables are documented in [docs/report-templates.md](docs/report-templates.md).

### Change and trace data

Kubernetes, GitHub, Argo CD, CloudTrail, Azure Activity Log, Tempo, and Jaeger are documented in [docs/change-data.md](docs/change-data.md). A read-only Kubernetes RBAC manifest is in [docs/k8s-rbac.yaml](docs/k8s-rbac.yaml).

### Shared HTTP security

OIDC, knowledge-base team permissions, PII redaction, audit logging, write approvals, and OAuth refresh are documented in [docs/security.md](docs/security.md).

## Connector setup

### PagerDuty
Create a REST API token and set `PAGERDUTY_API_TOKEN`. The connector lists triggered and acknowledged incidents and can load notes and log entries.

### Opsgenie
Create an API key and set `OPSGENIE_API_KEY`. EU tenants can set `opsgenie.apiBase` to `https://api.eu.opsgenie.com`.

### Sentry
Create an auth token with event/issue read scopes, set `SENTRY_AUTH_TOKEN` and `SENTRY_ORG`. Self-hosted Sentry can set `sentry.apiBase`.

### Grafana
Create a service-account token with alert and datasource query access. Set `GRAFANA_URL` and `GRAFANA_TOKEN`. For metrics and logs, set the Prometheus and Loki datasource UIDs so the server can call Grafana's datasource proxy APIs.

### Datadog
Set `DATADOG_API_KEY` and `DATADOG_APP_KEY`. Change `DATADOG_SITE` for regional sites such as `datadoghq.eu`.

### Jira Service Management
Set `JIRA_BASE_URL`, `JIRA_EMAIL`, and `JIRA_API_TOKEN`. Search uses Jira's REST API.

### Zendesk
Set `ZENDESK_SUBDOMAIN`, `ZENDESK_EMAIL`, and `ZENDESK_API_TOKEN`.

### Slack
Create a bot token with `channels:history`, `groups:history`, and `channels:read` (plus `groups:read` for private incident channels). Set `SLACK_BOT_TOKEN`. Invite the bot to the incident channel.

### Confluence
Set `CONFLUENCE_BASE_URL`, `CONFLUENCE_EMAIL`, and `CONFLUENCE_API_TOKEN`. Pages are ingested into the local knowledge base.

### ServiceNow
Set `SERVICENOW_URL` (or `SERVICENOW_INSTANCE`) and either `SERVICENOW_TOKEN` or a Table API integration user (`SERVICENOW_USER` and `SERVICENOW_PASSWORD`). The connector reads incidents, change requests, and CMDB CIs through the Table API. `add_incident_note` writes `work_notes` only when writes are enabled.

## MCP tools

Read-only by default:

| Tool | Purpose |
| --- | --- |
| `list_connectors` | Show which connectors are enabled |
| `list_active_alerts` | Alerts across providers, filter by service/severity/time; maintenance alerts are flagged and the result is capped |
| `get_incident` | Timeline, responders, notes |
| `search_tickets` | Jira / Zendesk / ServiceNow / demo tickets |
| `get_recent_errors` | Sentry issues plus Datadog or Loki logs |
| `get_metrics_snapshot` | Grafana/Prometheus, Datadog, and configured metrics sources |
| `list_metrics_sources` | Configured metrics source names and types |
| `query_metrics` | Instant or range query against a named metrics source |
| `list_metric_series` | Series or measurements from a named metrics source |
| `list_metric_labels` | Label or field names from a named metrics source |
| `detect_metric_anomalies` | Heuristic anomalies around an incident time window |
| `query_metric_logs` | Elasticsearch or OpenSearch log search |
| `get_channel_history` | Slack or demo incident-channel history |
| `lookup_cmdb_ci` | ServiceNow or demo CMDB CI lookup |
| `correlate_incident` | Alerts, errors, deploys/changes, tickets, and chat in one summary |
| `kb_search` | Search ingested runbooks, postmortems, and docs |
| `kb_ingest` | Rebuild the vector store |
| `suggest_root_causes` | Ranked hypotheses with confidence, evidence, citations, next checks |
| `generate_incident_report` | Read-only Markdown, JSON, `zh.md`, or a custom template; missing fields are `unknown` |
| `export_audit_log` | Read the audit rows |
| `list_change_sources` | Configured Kubernetes, GitHub, Argo CD, CloudTrail, Azure, Tempo, and Jaeger sources |
| `what_changed` | Merged change and trace timeline for one or more services |
| `search_traces` | Tempo TraceQL or Jaeger trace search |
| `get_trace` | Fetch a trace by id |
| `generate_postmortem` | Blameless postmortem timeline with unknowns marked |
| `bot_follow_up` | Read-only answer to an incident-channel follow-up question |

Write tools are **not registered** unless `writesEnabled: true` or `ONCALL_LENS_WRITES_ENABLED=true`. They are marked `WRITE` in the tool description:

- `acknowledge_alert`
- `add_incident_note`
- `comment_on_ticket`
- `publish_incident_report`
- `forget_user_data`
- `purge_expired_audit`
- `approve_action`
- `notify_incident_channel`
- `save_report_to_kb`

When approvals are required, write tools return a dry-run preview and a pending action id. A second user (or the same user if configured) calls `approve_action` or `POST /approvals/{id}`.

HTTP mode also serves `/console` for report review. See [docs/console.md](docs/console.md).

## Knowledge base

On first start the server ingests markdown, text, and PDF files from `kb.paths`, plus Confluence pages when that connector is enabled. Chunks are embedded and stored in SQLite unless `kb.storage=postgres`.

Embedding providers:

- `local` (default): in-process quantized all-MiniLM-L6-v2 via ONNX Runtime
- `multilingual-e5` or `bge-m3`: multilingual ONNX models downloaded on demand into the embedding cache
- `openai`, `azure-openai`, `ollama`, `bedrock`, `gemini`, `vertex`, `cohere`, `voyage`, `mistral`, `jina`: native HTTP providers
- `hash`: deterministic fallback used in tests

If the local ONNX model cannot load, the server falls back to hash embeddings and logs a warning.

## Container image

Tagged builds publish `ghcr.io/code-int-123/oncall-lens` from GitHub Actions using `GITHUB_TOKEN`.

```bash
docker pull ghcr.io/code-int-123/oncall-lens:0.6.0
```

## Security

- Secrets are read from the environment or a local config file. Do not commit tokens.
- Log lines and error messages are passed through a secret redactor.
- The process does not send telemetry.
- HTTP binds to `127.0.0.1` by default. Shared HTTP deployments can require OIDC bearer tokens. See [docs/security.md](docs/security.md).
- Write tools stay off until you opt in. When enabled, they return a preview until an approver confirms the action.
- See [SECURITY.md](SECURITY.md) to report a vulnerability.

## Architecture

- Java 21 and the official MCP Java SDK
- JDK `HttpClient` for vendor APIs
- stdio and Streamable HTTP transports
- `OpsConnector` interface so new providers can be added without changing the tools
- Pluggable SQLite or Postgres vector store and pluggable embeddings

## Limitations (v0.6)

- Grafana metrics and Loki logs need datasource UIDs; alert listing works with the Grafana token alone.
- Correlation is best-effort: a failing connector is reported in `connectorErrors` and the rest of the summary is still returned.
- Root-cause ranking is heuristic plus retrieval. It is an assistant for on-call engineers, not an automated incident commander.
- OIDC covers bearer-token validation for HTTP. Interactive browser login is left to the identity provider and MCP client.
- Kubernetes, CloudTrail, Azure Activity Log, Tempo, and Jaeger access is read-only.
- The portable jar stays larger than 50MB because it ships the quantized MiniLM model and ONNX Runtime natives for Linux, macOS, and Windows.

## Roadmap

- Optional pgvector indexes on the Postgres store
- A paid hosted version may come later; this repository remains the free self-hosted core

## Licence

Apache License 2.0. See [LICENSE](LICENSE).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Release notes are in [CHANGELOG.md](CHANGELOG.md).
