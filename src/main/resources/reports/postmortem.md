# Postmortem: {{title}}

This postmortem is blameless. It records what the connected sources showed. Missing facts are marked unknown.

- Incident id: {{incidentId}}
- Service: {{service}}
- Status: {{status}}
- Window: {{windowStart}} to {{windowEnd}}

## Summary

{{summary}}

## Timeline

{{#timeline}}- {{at}} [{{kind}}] {{summary}} ({{source}} {{ref}})
{{/timeline}}{{^timeline}}- unknown
{{/timeline}}
## What we know

{{#known}}- {{.}}
{{/known}}{{^known}}- unknown
{{/known}}
## Unknowns

{{#unknowns}}- {{.}}
{{/unknowns}}{{^unknowns}}- none recorded
{{/unknowns}}
## Suspected cause

{{cause}}

## Actions taken

{{#actions}}- {{.}}
{{/actions}}{{^actions}}- unknown
{{/actions}}
## Follow-up

{{#followUps}}- {{.}}
{{/followUps}}{{^followUps}}- unknown
{{/followUps}}
