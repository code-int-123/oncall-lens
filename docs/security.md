# Team security and approvals

stdio mode stays local and unauthenticated. The controls below apply to the shared Streamable HTTP deployment (`--transport http`, endpoint `/mcp`).

## OIDC

The same bearer check covers `/mcp`, `/approvals`, `/console`, and `/bot`. HTTP requests send `Authorization: Bearer <JWT>`. oncall-lens validates RS256 tokens against the issuer JWKS. Discovery uses `{issuer}/.well-known/openid-configuration` unless `jwksUri` is set. This works with generic OIDC providers such as Entra ID, Okta, Google, and Keycloak.

| Setting | YAML | Environment |
| --- | --- | --- |
| Enable | `security.oidc.enabled` | `ONCALL_LENS_OIDC_ENABLED` |
| Issuer | `security.oidc.issuer` | `ONCALL_LENS_OIDC_ISSUER` |
| Audience | `security.oidc.audience` | `ONCALL_LENS_OIDC_AUDIENCE` |
| JWKS URI | `security.oidc.jwksUri` | `ONCALL_LENS_OIDC_JWKS_URI` |
| Groups claim | `security.oidc.groupsClaim` (default `groups`) | |
| Team mapping | `security.oidc.teamMapping` | |
| Admin groups | `security.oidc.adminGroups` | |

The server maps `sub` / `preferred_username` to the user and groups to teams. Unmapped groups keep their original name.

## Knowledge-base permissions

Tag a markdown document with front matter:

```markdown
---
allowedTeams: [sre, payments]
---
# Checkout runbook
```

Confluence pages inherit teams from `kb.spaceTeams` keyed by space key. `kb.defaultAllowedTeams` applies when a document has no tags. Documents with an empty allow-list are visible to every authenticated team. Retrieval filters chunks before ranking. Admin groups and local stdio see every document.

## PII redaction

Tool outputs are redacted in HTTP mode by default. stdio mode leaves raw tool output visible to the local operator. Generated incident reports redact emails, phone numbers, and the other PII patterns in every mode, including stdio, because a report is meant to be shared or posted. Patterns cover emails, phone numbers, UK National Insurance numbers, IBANs, sort codes, Luhn-valid payment-card numbers, JWTs, and secrets. A long digit string that fails the Luhn check stays visible. IP addresses are optional (`security.pii.redactIps`). Extra Java regex rules go in `security.pii.extraPatterns`. Set `security.pii.enabled: false` to turn redaction off for both tool output and reports.

## Audit log

Every tool call appends who called which tool, the parameters, and `ok` / `error` / `pending` / `approved`. Storage is SQLite by default (`data/audit.sqlite`) or Postgres. Optional JSON-lines output is `security.audit.jsonlPath`.

The log is append-only for ordinary tool calls: the process inserts rows and does not rewrite them. Postgres rejects `UPDATE` and `DELETE` with a trigger. SQLite audit rows can be edited outside the process; the server does not keep a hash chain, so SQLite tamper detection is not implemented.

`export_audit_log` reads the rows. `forget_user_data` and `purge_expired_audit` are write tools and go through approval. Forget replaces the named user's subject, username, and matching parameter or detail text with `[removed]` and keeps the row. Purge deletes SQLite rows older than `security.audit.retentionDays` when that value is greater than zero. The same forget and purge calls fail on Postgres because the append-only trigger rejects `UPDATE` and `DELETE`.

## Write approvals

Write tools stay unregistered unless `writesEnabled` is true. When writes and `security.approvals.required` are both true (the default), a write tool returns a dry-run preview and a `pendingActionId`. It does not call the vendor API yet.

An approver finishes the action with:

- MCP tool `approve_action` `{ "id": "<pendingActionId>" }`
- `POST /approvals/{id}` with the same bearer token

`GET /approvals` lists pending actions. `list_pending_actions` is the MCP equivalent.

By default the approver must be a different user. Set `security.approvals.allowSelfApprove: true` to allow the requester to approve. Pending actions expire after `security.approvals.expiryMinutes` (default 15). Preview, approval, expiry, and execution are audited.

stdio mode allows self-approval so a local operator can finish a write without a second identity.

## OAuth refresh

Atlassian, Zendesk, Slack, and PagerDuty OAuth apps can store a refresh token instead of a long-lived access token. oncall-lens refreshes at startup and every 30 minutes, then keeps access and refresh tokens in SQLite with AES-GCM encryption.

| Setting | YAML | Environment |
| --- | --- | --- |
| Encryption key | `security.oauth.tokenKey` | `ONCALL_LENS_TOKEN_KEY` |
| Token store | `security.oauth.store` | |

If no key is configured, the process creates `data/token.key`. Connector YAML accepts:

```yaml
slack:
  oauth:
    clientId: ""
    clientSecret: ""
    refreshToken: ""
    tokenUrl: ""   # optional override
```

The same `oauth` block exists for `jira`, `confluence`, `zendesk`, and `pagerduty`. Static API tokens still work.

## Example HTTP security YAML

```yaml
transport: http
security:
  oidc:
    enabled: true
    issuer: https://login.examplecorp.com
    audience: oncall-lens
    groupsClaim: groups
    teamMapping:
      sre-admins: sre
    adminGroups: [oncall-lens-admins]
  pii:
    enabled: true
    redactIps: false
  audit:
    enabled: true
    storage: sqlite
    jsonlPath: data/audit.jsonl
  approvals:
    required: true
    allowSelfApprove: false
    expiryMinutes: 15
```
