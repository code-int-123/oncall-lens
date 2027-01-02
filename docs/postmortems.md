# Postmortems

`generate_postmortem` builds a timeline from alerts, changes, deploys, chat messages, tickets, traces, and recorded investigation actions. Missing sources are marked `unknown`. The default template is blameless.

Generated postmortems redact emails, phone numbers, and the other report PII patterns unless `security.pii.enabled` is explicitly false.

## Templates

The default template is `reports/postmortem.md` on the classpath. Set `postmortem.templatesDir` to load a custom file by name:

```yaml
postmortem:
  templatesDir: config/postmortems
  defaultTemplate: postmortem.md
```

```text
generate_postmortem {"incidentId":"INC-4821","service":"checkout-api","format":"brief.md"}
```

Template names must be a single file name. Paths that contain `..`, `/`, or `\` are rejected.

## Review

Open the postmortem from the web console:

`/console/investigations/INC-4821/postmortem?service=checkout-api`

The console stores the generated body as a draft so it can be edited, approved, and saved back into the knowledge base. See [console.md](console.md).
