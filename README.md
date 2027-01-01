# oncall-lens

Self-hosted [Model Context Protocol](https://modelcontextprotocol.io) server for production support and incident response.

One MCP server lets an AI assistant (Claude Desktop, Cursor, and other MCP clients) look across a team's alerting, observability, ticketing, and chat tools, then rank likely root causes against that team's own runbooks and postmortems.

This repository is the **free, fully usable open-source version**. Every connector, knowledge-base feature, and analysis tool in this tree is available under Apache-2.0. There is no feature gating and no licence key.

## Why oncall-lens

- **Self-hostable.** Run it on a laptop, a VM, or inside your network.
- **Data stays with you.** Vendor API calls go from your process to the APIs you configure. The knowledge base is a local SQLite vector store. There is no telemetry.
- **One MCP for ops tools.** Alerts, incidents, errors, metrics, tickets, and incident-channel history are normalised into LLM-friendly tools.
- **KB-grounded suggestions.** `suggest_root_causes` returns ranked hypotheses with evidence, cited runbook or postmortem sections, confidence, and next checks. It never claims certainty.

## Requirements

- Java 21
- Maven 3.8+ to build from source
- Optional: Docker and Docker Compose

## Quickstart: demo mode

Demo mode uses invented LumenCart sample data. No vendor accounts are required.

```bash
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
```

The sample incident is a checkout-api latency spike after a deploy that reduced the Redis pool size. Demo runbooks and postmortems live in `demo/kb/`.

## Build and run

```bash
mvn test
mvn -DskipTests package
```

stdio (default, used by Claude Desktop and Cursor):

```bash
java -jar target/oncall-lens.jar --config config/oncall-lens.example.yaml
```

Streamable HTTP:

```bash
java -jar target/oncall-lens.jar --transport http --config oncall-lens.yaml
# MCP endpoint: http://127.0.0.1:8080/mcp
```

Useful flags: `--demo`, `--transport stdio|http`, `--config PATH`, `--ingest`, `--ingest-only`.

Environment overrides include `ONCALL_LENS_DEMO`, `ONCALL_LENS_TRANSPORT`, `ONCALL_LENS_WRITES_ENABLED`, `ONCALL_LENS_CONFIG`, and `ONCALL_LENS_DATA_DIR`.

## Docker

```bash
docker compose up --build
```

The Compose file starts demo mode on Streamable HTTP at `http://127.0.0.1:8080/mcp`.

## Configuration

Copy `config/oncall-lens.example.yaml` to `oncall-lens.yaml`. Environment variables override YAML. A connector is enabled only when its credentials are present.

| Connector | Environment variables |
| --- | --- |
| PagerDuty | `PAGERDUTY_API_TOKEN` |
| Opsgenie | `OPSGENIE_API_KEY` |
| Sentry | `SENTRY_AUTH_TOKEN`, `SENTRY_ORG` |
| Grafana | `GRAFANA_URL`, `GRAFANA_TOKEN`, optional `GRAFANA_PROMETHEUS_UID`, `GRAFANA_LOKI_UID` |
| Datadog | `DATADOG_API_KEY`, `DATADOG_APP_KEY`, optional `DATADOG_SITE` |
| Jira Service Management | `JIRA_BASE_URL`, `JIRA_EMAIL`, `JIRA_API_TOKEN` |
| Zendesk | `ZENDESK_SUBDOMAIN`, `ZENDESK_EMAIL`, `ZENDESK_API_TOKEN` |
| Slack | `SLACK_BOT_TOKEN` |
| Confluence | `CONFLUENCE_BASE_URL`, `CONFLUENCE_EMAIL`, `CONFLUENCE_API_TOKEN`, optional `CONFLUENCE_SPACE_KEY` |

Auth is API tokens or vendor-supported token schemes only. Username/password browser login and scraping are not supported.

Jira and Confluence use Atlassian API tokens with the account email (HTTP Basic). Zendesk uses email + API token. These are official API credentials, not interactive passwords.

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

## MCP tools

Read-only by default:

| Tool | Purpose |
| --- | --- |
| `list_connectors` | Show which connectors are enabled |
| `list_active_alerts` | Alerts across providers, filter by service/severity/time |
| `get_incident` | Timeline, responders, notes |
| `search_tickets` | Jira / Zendesk / demo tickets |
| `get_recent_errors` | Sentry issues plus Datadog or Loki logs |
| `get_metrics_snapshot` | Grafana/Prometheus and/or Datadog snapshot |
| `get_channel_history` | Slack or demo incident-channel history |
| `correlate_incident` | Alerts, errors, deploys/changes, tickets, and chat in one summary |
| `kb_search` | Search ingested runbooks, postmortems, and docs |
| `kb_ingest` | Rebuild the local vector store |
| `suggest_root_causes` | Ranked hypotheses with confidence, evidence, citations, next checks |

Write tools are **not registered** unless `writesEnabled: true` or `ONCALL_LENS_WRITES_ENABLED=true`. They are marked `WRITE` in the tool description:

- `acknowledge_alert`
- `add_incident_note`
- `comment_on_ticket`

## Knowledge base

On first start the server ingests markdown, text, and PDF files from `kb.paths`, plus Confluence pages when that connector is enabled. Chunks are embedded and stored in SQLite.

Embedding providers:

- `local` (default): in-process all-MiniLM-L6-v2 via ONNX
- `openai`: any OpenAI-compatible `/embeddings` endpoint (`OPENAI_API_KEY`, `OPENAI_BASE_URL`, `OPENAI_EMBEDDING_MODEL`)
- `hash`: deterministic fallback used in tests

If the local ONNX model cannot load, the server falls back to hash embeddings and logs a warning.

## Claude Desktop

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

For live connectors, drop `--demo` and pass `--config` or export the credential environment variables in the same `env` block.

## Cursor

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

## Security

- Secrets are read from the environment or a local config file. Do not commit tokens.
- Log lines and error messages are passed through a secret redactor.
- The process does not send telemetry.
- HTTP binds to `127.0.0.1` by default. Put authentication in front of Streamable HTTP if you expose it beyond localhost.
- Write tools stay off until you opt in.

## Architecture

- Java 21 and the official MCP Java SDK
- stdio and Streamable HTTP transports
- `OpsConnector` interface so new providers can be added without changing the tools
- Local SQLite vector store and pluggable embeddings

## Limitations (v0.1)

- ServiceNow is not implemented yet.
- Grafana metrics and Loki logs need datasource UIDs; alert listing works with the Grafana token alone.
- Correlation is best-effort: a failing connector is reported in `connectorErrors` and the rest of the summary is still returned.
- Root-cause ranking is heuristic plus retrieval. It is an assistant for on-call engineers, not an automated incident commander.
- OAuth browser login is not included; configure long-lived API tokens or pre-issued OAuth access tokens in the environment.
- pgvector is not wired in v0.1; SQLite is the supported store.

## Roadmap

- More connectors (including ServiceNow)
- Richer OAuth token refresh
- Optional pgvector backend
- SSO and audit log for shared HTTP deployments
- A paid hosted version may come later; this repository remains the free self-hosted core

## Licence

Apache License 2.0. See [LICENSE](LICENSE).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).
