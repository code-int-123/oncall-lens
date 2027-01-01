# Changelog

## 0.3.0

- Added read-only change sources for Kubernetes events, rollouts, and pod restarts/OOMKills; GitHub deployments, releases, merged pull requests, and Actions runs; Argo CD sync and health history; AWS CloudTrail `LookupEvents`; and Azure Activity Log.
- Added Grafana Tempo TraceQL search and trace-by-id, plus Jaeger query API support.
- Added `what_changed`, `search_traces`, `get_trace`, and `list_change_sources`. Correlation, root-cause evidence, and incident reports now include change and trace records.
- Added OIDC JWT validation for shared HTTP deployments, per-team knowledge-base filtering, PII redaction, an append-only audit log, and preview/approval for write tools.
- Added OAuth refresh with encrypted token storage for Atlassian, Zendesk, Slack, and PagerDuty OAuth apps.

## 0.2.0

- Slimmed the runnable jar: quantized MiniLM model, ONNX Runtime without macOS debug symbols, pruned SQLite natives, and no LangChain4j/DJL runtime.
- Added a multi-stage Docker image and Compose demo, plus a tag workflow that publishes `ghcr.io/code-int-123/oncall-lens`.
- Added a ServiceNow connector for incidents, change requests, and CMDB CI lookup. Work notes stay behind the writes flag.
- Made knowledge-base storage pluggable: SQLite remains the default, Postgres is optional.
- Added GitHub Actions CI with JaCoCo coverage artifacts.
- Documented a 5-minute quickstart, connector config, and MCP client examples.
- Added pluggable metrics sources for PromQL-compatible backends, InfluxDB, and Elasticsearch/OpenSearch.
- Added `generate_incident_report` with Markdown and JSON output, plus optional template files.
- Added native KB embedding providers for Azure OpenAI, Ollama, Bedrock, Gemini, Vertex AI, Cohere, Voyage, Mistral, and Jina, plus on-demand multilingual ONNX models. The index records provider, model, and dimension and re-embeds when they change.

## 0.1.0

- Initial Java 21 MCP server with demo mode, official-API connectors, local knowledge base, and ranked root-cause suggestions.
