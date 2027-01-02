# Changelog

## Unreleased

- Added `--check-config`, which tests every configured source with read-only requests, reports incomplete settings and a missing config file, and exits with 1 on failure.
- Updated `server.json` to 0.6.0 and removed the package `version` field, which the MCP Registry rejects for container images.
- Added the image label that the MCP Registry uses to verify ownership, and updated the Compose image tag to 0.6.0.
- Made alert deduplication linear, so a storm of 10,000 alerts no longer times out the incident report.
- Recognised the error messages that common runtimes, databases, Kafka, Kubernetes, and clouds print, ranked causes ahead of the symptoms they produce, stopped treating normal log lines as faults, and cited the log line that named the cause.
- Added realistic development and holdout sets to the RCA benchmark, scored strictly on the top title.
- Applied Opsgenie close, Alertmanager and Grafana refire, and Datadog recovery webhooks instead of dropping or misreading them, and accepted any matching signature during webhook secret rotation.
- Redacted secrets in JSON pairs and Basic authorization headers, and kept redacted JSON parseable.
- Kept distinct alerts with non-Latin titles, every backend of a shared ingress, and every webhook-resolved incident.
- Stopped flagging flat-zero metrics, reporting rejected Slack messages as posted, and crashing on spaced or unclosed template sections, and sorted postmortem timelines by instant.

## 0.6.0

- Added a built-in HTTP console for listing incidents and investigations, reviewing evidence and steps, editing and approving reports, and saving approved reports into the knowledge base with team ACLs and audit logging.
- Added an optional Slack and Microsoft Teams incident bot that posts investigation progress and status changes, answers follow-up questions with read-only tools, and keeps channel writes behind the writes flag and approval preview.
- Added blameless postmortem generation with a timeline, unknown markers, PII redaction, custom templates, and console review.
- Added a public deterministic RCA benchmark of invented incidents, a rerun script, and pending HolmesGPT columns until a live key and CLI or container are available.
- Ranked settlement-file and reference-data bad-load phrases as their own causes, included log, chat, and ticket text in root-cause signals, hid console investigations from the wrong team, and posted read-only follow-up answers back into the incident thread.

## 0.5.0

- Added the `scenario6` batch for overlapping incidents, alert noise, red-herring deploys, downstream causes, clock and DST edges, connector failures, investigation fallbacks, incident-memory ACLs, PII redaction, and invented financial-services faults.
- Kept a downstream dependency alert in the correlation for the calling service, collapsed same-provider alert duplicates, accepted Europe/London timestamps, allowed past clock skew, refreshed an expired PagerDuty OAuth token after HTTP 401, and redacted UK NI numbers, IBANs, sort codes, and Luhn-valid card numbers.
- Added unattended investigation from signed webhooks, with pluggable LLM providers including xAI Grok and a configurable model, budgets, a deterministic fallback, and an auto-post allowlist that stays off by default.
- Added service topology, blast radius, and incident memory, including similar past incidents on the report.
- Added the `scenario4` and `scenario5` batches for investigation safety, topology, memory, infrastructure failures, and invented financial-services incidents.
- Enabled isolation-safe parallel unit and e2e execution, CI e2e sharding for the new tags, and visible flaky-test reruns.
- Waited for the config-restart log under parallel e2e load, kept nightly tests out of group runs, and regrouped Surefire XML after parallel class execution.
- Made the golden incident-report snapshot independent of the checkout path and knowledge-base similarity scores.
- Granted the e2e JUnit reporter permission to publish check runs, and kept a reporter failure from failing the job.
- Redacted emails and phone numbers in generated incident reports by default, including stdio and published reports.
- Installed `connector-api` and `connector-testkit` before the server build, and stopped the plugin-jar test from invoking a nested Maven process, so CI and e2e work on a clean runner without a pre-populated `~/.m2`.
- Covered the remaining `Jsons` and `JsonPath` branches so the unit-test JaCoCo checks pass on a clean CI runner.
- Added the `scenario3` end-to-end batch for root-cause ranking, public outage patterns, on-call process details, knowledge-base quality, report compliance, and client misbehaviour.
- Ranked operational evidence above a coincidental nearby deploy, kept cascade alerts from dependent services, and linked a recurring incident to a prior knowledge-base occurrence.
- Flagged maintenance alerts, marked edited, deleted, and threaded Slack messages, and added a Chinese report template plus audit export, user-data removal, and retention purge.
- Added the `scenario2` end-to-end batch for protocol, TLS, vendor drift, lifecycle, scale, and approval races, plus a nightly soak and 50k-chunk knowledge-base check.
- Stopped a malformed stdio JSON-RPC line from wedging the MCP session, kept phone redaction from rewriting UUIDs, and truncated incident timelines above 500 events.
- Honoured gzip, `HTTP_PROXY`/`NO_PROXY`, a custom CA bundle, and `X-RateLimit-Reset`, and stopped pagination when a vendor cursor or page repeats.
- Read Jira custom-field titles and ServiceNow renamed title fields, posted Jira comments with the v3 document shape, and kept Kubernetes deployment changes when another resource returns 403.

## 0.4.0

- Added a stable `oncall-lens-connector-api` module, classpath and `plugins/` directory loading, YAML HTTP connectors, and an optional MCP-proxy connector.
- Added a tagged scenario library covering incident stories, data edge cases, failure modes, and adversarial inputs, plus jqwik properties for dedup, timeline order, redaction, and parser fuzzing.
- Deduplicated the same alert across PagerDuty and Opsgenie, reported unknown when no operational signal supports a cause, and marked missing sources on the incident report.
- Reconnected the knowledge-base and audit stores after a dropped database connection, and bounded plugin timeouts and payload size.
- Kept incident-report timelines in instant order, merged Tempo traces that a time-bounded search can miss, and timestamped tied metric peaks at the earliest sample.

## Earlier

- Added a Testcontainers end-to-end suite under `e2e/` with Prometheus, Loki, Tempo, Grafana, OpenSearch, InfluxDB, Postgres, Keycloak, WireMock SaaS stubs, and an optional K3s profile.
- Added optional connector base URL overrides for Datadog, Slack, Zendesk, CloudTrail, and Azure Activity Log so local stubs can stand in for those APIs.
- Published e2e results in `docs/e2e-results.md`, with GitHub Actions JUnit summaries, an HTML report artifact, and CI/E2E README badges.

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
