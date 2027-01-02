# Unattended auto-investigation

oncall-lens 0.5.0 can investigate an incident without an MCP client. An inbound webhook, or the `investigate_incident` tool, gathers metrics, logs, changes, traces, similar past incidents, and knowledge-base hits, then returns ranked hypotheses and an incident report.

## Webhook receiver

When the HTTP transport is running, `POST /webhooks/{source}` accepts PagerDuty v3, Opsgenie, Alertmanager, Grafana alerting, and Datadog payloads. Fixture payloads used by tests live in `e2e/fixtures/webhooks/`.

- Signatures are HMAC-SHA256. Unsigned requests are rejected unless `webhooks.allowUnsigned` is true.
- Delivery ids are idempotent. A repeated delivery is acknowledged and ignored.
- Datadog's `$ID` is different for each event. Add `"alert_id": "$ALERT_ID"` or `"aggreg_key": "$AGGREG_KEY"` to the webhook payload so that a recovery is linked to its trigger.
- Events for one incident are ordered by `occurredAt`.
- A storm of alerts for the same incident starts one investigation. Further triggered deliveries for that same firing stay on the in-flight investigation. A resolve followed by a new trigger starts the next investigation.
- The queue has a capacity and a concurrency limit. Overflow is persisted and drained later.

`GET /webhooks/investigations/{incidentId}` returns the stored investigation.

## Investigation loop

The investigator may call only read tools. Write tools are rejected even if the model asks for them. Fetched alert, log, ticket, and knowledge-base text is wrapped as untrusted data.

If no LLM is configured, ranking is deterministic and uses the same write rules.

Budgets: `llm.maxToolCalls`, `llm.maxTokens`, and `llm.maxMillis`. When a budget is exhausted, the result is marked `partial` and still includes the findings collected so far.

LLM failures (timeout, 429, 5xx, malformed JSON, empty or refused replies) fall back to deterministic ranking. Hypotheses that cite evidence ids that were never collected are rejected.

## Providers

`llm.provider` may be `none`, `openai`, `grok`, `azure`, `bedrock`, `anthropic`, `gemini`, `vertex`, or `ollama`. Grok uses the OpenAI-compatible API at `https://api.x.ai/v1`. The model name is configurable.

Restart the process after changing provider settings.

## Posting

Investigation never posts because a model asked. Slack notes, ticket comments, and Confluence pages go out only when `writesEnabled` is true and the destination is on `webhooks.autoPost`. That allowlist is off by default. Each destination is posted at most once per incident.

## Access control

`webhooks.serviceTeams` maps a service to a team. A caller who cannot see that service gets `mode: denied` and no findings from another team.
