# Incident report: {{title}}

- Incident id: {{incidentId}}
- Service: {{service}}
- Severity: {{severity}}
- Impact: {{impact}}
- Status: {{status}}
- Started: {{startedAt}}
- Detected: {{detectedAt}}
- Resolved: {{resolvedAt}}
- Window: {{windowStart}} to {{windowEnd}}

## Summary

{{summary}}

## Timeline

{{#timeline}}- {{at}} [{{kind}}] {{summary}} ({{source}} {{ref}})
{{/timeline}}{{^timeline}}- unknown
{{/timeline}}
## Suspected root cause

{{suspectedRootCause.title}}

Confidence: {{suspectedRootCause.confidence}}

{{suspectedRootCause.rationale}}

{{suspectedRootCause.disclaimer}}

Evidence:
{{#suspectedRootCause.evidence}}- {{kind}} / {{source}}: {{summary}} ({{ref}})
{{/suspectedRootCause.evidence}}{{^suspectedRootCause.evidence}}- unknown
{{/suspectedRootCause.evidence}}
## Similar past incidents and what fixed them

{{#similarPastIncidents}}- {{incidentId}} {{title}} ({{service}}): {{whatFixedIt}}
{{/similarPastIncidents}}{{^similarPastIncidents}}- unknown
{{/similarPastIncidents}}
## Knowledge-base matches

{{#kbMatches}}- {{title}} ({{source}}, {{path}}, score {{score}}): {{excerpt}}
{{/kbMatches}}{{^kbMatches}}- unknown
{{/kbMatches}}
## Actions taken

{{#actionsTaken}}- {{.}}
{{/actionsTaken}}{{^actionsTaken}}- unknown
{{/actionsTaken}}
## Follow-up action items

{{#followUpActions}}- {{.}}
{{/followUpActions}}{{^followUpActions}}- unknown
{{/followUpActions}}
## Open questions

{{#openQuestions}}- {{.}}
{{/openQuestions}}{{^openQuestions}}- unknown
{{/openQuestions}}
## Sources

{{#sources}}- {{.}}
{{/sources}}
{{disclaimer}}
