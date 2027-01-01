# Incident report templates

`generate_incident_report` builds a structured report model, then renders it. The model is independent of the output format.

## Formats

| `format` | Result |
| --- | --- |
| `markdown` (default) | Built-in `standard.md` template |
| `json` | JSON serialisation of the full report model, including nested timeline, evidence, and KB matches |
| any other name | A file from the templates directory, or a built-in resource of that name |

Set the templates directory with `report.templatesDir` or `ONCALL_LENS_REPORT_TEMPLATES_DIR`. A file named `brief.md` is selected with `format=brief.md`. No code change is required to add a format.

The renderer supports a small Mustache subset: `{{field}}`, `{{{field}}}`, `{{#section}}...{{/section}}`, `{{^section}}...{{/section}}`, and `{{.}}` inside a list of strings.

## Template variables

| Variable | Meaning |
| --- | --- |
| `incidentId` | Incident id, or `unknown` |
| `service` | Service name, or `unknown` |
| `title` | Incident title or correlation summary |
| `summary` | Short assembled summary |
| `severity` | Severity, or `unknown` |
| `impact` | Impact statement, or `unknown` |
| `status` | Incident status, or `unknown` |
| `startedAt` | Start timestamp, or `unknown` |
| `detectedAt` | First alert timestamp, or `unknown` |
| `resolvedAt` | Resolution timestamp, or `unknown` |
| `windowStart` / `windowEnd` | Correlation window |
| `timeline` | List of `{at, kind, summary, source, ref}` |
| `suspectedRootCause` | `{title, confidence, rationale, disclaimer, evidence}` |
| `suspectedRootCause.evidence` | List of `{kind, source, summary, ref}` |
| `kbMatches` | List of `{title, source, path, excerpt, score}` |
| `similarPastIncidents` | List of `{incidentId, title, service, whatFixedIt, score}` |
| `actionsTaken` | List of strings, or `unknown` |
| `followUpActions` | Suggested next checks from the top hypothesis |
| `openQuestions` | Gaps the sources could not answer |
| `sources` | Provider ids that contributed data |
| `disclaimer` | Report-level caveat |

Missing source data is written as `unknown`. The report never invents a resolution time, customer impact, or confirmed root cause.

See [sample-incident-report.md](sample-incident-report.md) for a demo-mode rendering.
