# Web console and report review

HTTP mode serves a small built-in console at `/console`. It lists incidents and investigations, shows each investigation's evidence and steps, and lets an operator edit, approve, and save a report.

The console uses the same OIDC filter as `/mcp` and `/approvals`. When OIDC is enabled, a missing or invalid bearer token returns HTTP 401. Team ACLs hide incidents whose `webhooks.serviceTeams` mapping is outside the caller's teams. Local stdio does not start the console.

## Review flow

1. Open `http://127.0.0.1:8080/console`.
2. Open an investigation. The page shows the stored investigation JSON, including evidence and steps, and a generated report draft.
3. Edit the draft and save it. A browser form post returns to the investigation page.
4. Approve the draft.
5. Save the approved report into the knowledge base as a postmortem. The document is re-indexed with the incident's team ACL and the save is audit-logged. Opening an investigation checks the same team ACL before showing evidence and steps.

Saving to the knowledge base is a write. It requires `writesEnabled: true`. When approvals are required, the save returns a dry-run preview and a pending action id. An approver finishes it with `approve_action` or `POST /approvals/{id}`.

JSON helpers:

- `GET /console/api/investigations`
- `POST /console/investigations/{id}/edit`
- `POST /console/investigations/{id}/approve`
- `POST /console/investigations/{id}/save`
- `GET /console/investigations/{id}/postmortem?service=checkout-api`

## Configuration

```yaml
console:
  enabled: true
  store: reviews.sqlite
```

Relative `console.store` paths resolve under `dataDir`.
