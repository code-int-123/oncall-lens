# oncall-lens e2e results

- Date: 2027-01-01 16:43 UTC
- Commit: `adbd29c72d9014f891a689960d6d277c520637d1`
- Branch: `main`
- Environment: Linux 6.12.120+, openjdk version "21.0.13.1" 2026-11-17
- Runtime: 108s
- Result: PASS
- Totals: 12 passed, 0 failed, 0 skipped, 12 tests

## Per-area results

| Area | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| HTTP MCP / OIDC | 5 | 0 | 0 |
| Kubernetes | 1 | 0 | 0 |
| stdio MCP | 6 | 0 | 0 |

## Cases

| Test | Status | Time (s) |
| --- | --- | ---: |
| `io.oncalllens.e2e.HttpMcpE2eTest#keycloakTokenIsAcceptedAndBadTokenIsRejected` | passed | 0.30 |
| `io.oncalllens.e2e.HttpMcpE2eTest#auditRowsAreWrittenToPostgres` | passed | 0.13 |
| `io.oncalllens.e2e.HttpMcpE2eTest#teamKbAclHidesSreNotesFromPayments` | passed | 0.09 |
| `io.oncalllens.e2e.HttpMcpE2eTest#piiIsRedactedOnHttp` | passed | 0.07 |
| `io.oncalllens.e2e.HttpMcpE2eTest#writeToolStaysPendingUntilAnotherUserApproves` | passed | 0.09 |
| `io.oncalllens.e2e.KubernetesE2eTest#whatChangedSeesRolloutEventsAndOomKills` | passed | 0.18 |
| `io.oncalllens.e2e.StdioMcpE2eTest#everyReadToolReturnsStackData` | passed | 0.99 |
| `io.oncalllens.e2e.StdioMcpE2eTest#knowledgeBaseReturnsTheRunbook` | passed | 0.01 |
| `io.oncalllens.e2e.StdioMcpE2eTest#listsReadAndWriteTools` | passed | 0.03 |
| `io.oncalllens.e2e.StdioMcpE2eTest#whatChangedFindsTheBadDeploy` | passed | 0.04 |
| `io.oncalllens.e2e.StdioMcpE2eTest#oauthRefreshUsesWireMockTokenEndpoint` | passed | 1.60 |
| `io.oncalllens.e2e.StdioMcpE2eTest#incidentReportTimelineKeepsDeploySpikeAlertAndTicketInOrder` | passed | 0.34 |

## Sample generated incident report

```markdown
# Incident report: checkout-api p99 latency above 2s

- Incident id: PINC4821
- Service: checkout-api
- Severity: critical
- Impact: 3 related ticket(s). Linked to PINC4821 after 2.14.0 deploy
- Status: triggered
- Started: 2027-01-01T16:03:40.850186606Z
- Detected: 2027-01-01T16:03:40Z
- Resolved: unknown
- Window: 2027-01-01T15:12:59.054548140Z to 2027-01-01T16:42:59.054548140Z

## Summary

Correlation for checkout-api: 4 alerts, 2 error groups, 9 log lines, 9 changes, 1 traces, 3 tickets. Recent change: Deploy checkout-api 2.14.0. Top error: RedisTimeoutException: timeout waiting for idle object. No Prometheus samples returned.

## Timeline

- 2027-01-01T15:41:40.850186606Z [change] Merged PR #214 checkout-api reduce Redis pool (github 214)
- 2027-01-01T15:51:40.850186606Z [change] GitHub deployment of lumencart/checkout-api v2.14.0 to prod: checkout-api 2.14.0 bad deploy (github 501)
- 2027-01-01T15:51:40.850186606Z [change] GitHub release lumencart/checkout-api v2.14.0 checkout-api 2.14.0 (github 77)
- 2027-01-01T15:51:40.850186606Z [change] Actions deploy-checkout-api completed/success on main (github 8801)
- 2027-01-01T15:51:40.850186606Z [change] Argo CD sync of checkout-api revision 2.14.0 (argocd checkout-api-12)
- 2027-01-01T15:51:40.850186606Z [change] Azure Publish checkout-api (Succeeded) on /subscriptions/00000000-0000-0000-0000-000000000001/resourceGroups/lumencart/providers/Microsoft.Web/sites/checkout-api (azure-activity az-2140)
- 2027-01-01T15:51:40Z [change] Deploy checkout-api 2.14.0 (datadog 9001)
- 2027-01-01T15:51:40Z [change] checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8 (servicenow CHG0032140)
- 2027-01-01T15:52:40.850186606Z [change] Argo CD checkout-api sync=Synced health=Degraded (argocd checkout-api-status)
- 2027-01-01T16:03:40.850186606Z [trigger_log_entry] Triggered through the API (pagerduty PINC4821)
- 2027-01-01T16:03:40.850186606Z [alert] checkout-api p99 latency above 2s (pagerduty PINC4821)
- 2027-01-01T16:03:40.850186606Z [alert] checkout-api error rate above 10 percent (datadog 2201)
- 2027-01-01T16:03:40Z [alert] checkout-api p99 latency above 2s (servicenow INC0010001)
- 2027-01-01T16:04:00Z [metric_anomaly] checkout-api value 2400.0 vs baseline 250.943 (opensearch checkout-api)
- 2027-01-01T16:04:10.850186606Z [alert] checkout-api timeout rate elevated (opsgenie og-991)
- 2027-01-01T16:04:40Z [metric_anomaly] checkout_latency value 2400.0 vs baseline 248.547 (influx checkout_latency)
- 2027-01-01T16:06:40.849Z [trace] POST /checkout 2174368ms (tempo 4bf92f3577b34da6a3ce929d0e0e4736)
- 2027-01-01T16:06:40.850186606Z [error] RedisTimeoutException: timeout waiting for idle object (sentry 1842)
- 2027-01-01T16:06:40.850186606Z [error] RedisTimeoutException in PaymentAuthorizer (datadog 2027-01-01T16:06:40.850186606Z:checkout-api)
- 2027-01-01T16:06:40.850186606Z [log] RedisTimeoutException in PaymentAuthorizer (datadog checkout-api)
- 2027-01-01T16:06:40Z [log] ERROR RedisTimeoutException: timeout waiting for idle object (grafana checkout-api)
- 2027-01-01T16:11:40.850186606Z [ticket] INC: checkout-api latency and payment timeouts (jira JSM-331)
- 2027-01-01T16:11:40Z [ticket] checkout-api p99 latency above 2s (servicenow INC0010001)
- 2027-01-01T16:12:40.850186606Z [ticket] checkout-api spinner after Pay (zendesk 18421)
- 2027-01-01T16:13:40Z [chat] alex: PINC4821 firing. checkout-api p99 > 2s after 2.14.0. (chat inc-4821)
- 2027-01-01T16:15:10Z [chat] sam: Page alex@lumencart.test and roll back Redis pool. Phone 415-555-0142. (chat inc-4821)
- 2027-01-01T16:41:40Z [log] ERROR checkout-api payment authorize failed after 2.14.0 deploy (grafana checkout-api)
- 2027-01-01T16:42:45.186Z [log] WARN checkout-api p99 latency 2400ms after Redis pool maxTotal dropped from 50 to 8 (grafana checkout-api)
- 2027-01-01T16:42:45.186Z [log] ERROR RedisTimeoutException: timeout waiting for idle object after checkout-api 2.14.0 deploy (grafana checkout-api)
- 2027-01-01T16:42:50.209Z [log] WARN checkout-api p99 latency 2400ms after Redis pool maxTotal dropped from 50 to 8 (grafana checkout-api)
- 2027-01-01T16:42:50.209Z [log] ERROR RedisTimeoutException: timeout waiting for idle object after checkout-api 2.14.0 deploy (grafana checkout-api)
- 2027-01-01T16:42:55.214Z [log] WARN checkout-api p99 latency 2400ms after Redis pool maxTotal dropped from 50 to 8 (grafana checkout-api)
- 2027-01-01T16:42:55.214Z [log] ERROR RedisTimeoutException: timeout waiting for idle object after checkout-api 2.14.0 deploy (grafana checkout-api)
- unknown [note] Investigating Redis pool after 2.14.0 deploy. Reporter alex@lumencart.test (pagerduty PINC4821)

## Suspected root cause

Regression introduced by deploy 9001

Confidence: 0.68

A change landed shortly before the incident window: Deploy checkout-api 2.14.0

These are ranked hypotheses, not confirmed root causes. Confidence is an estimate from overlapping signals and cited sources. Verify each item with the recommended checks before acting.

Evidence:
- change / datadog: Deploy checkout-api 2.14.0 (9001)
- alert / pagerduty: checkout-api p99 latency above 2s (PINC4821)
- kb / local: checkout-api latency runbook (/agent/repos/tmp-4d04b4c80dd00b59/e2e/kb/checkout-api-latency.md)
- kb / OPS: checkout-api latency runbook (http://localhost:32889/wiki/spaces/OPS/pages/9001)
- kb / local: SRE Redis pool notes (/agent/repos/tmp-4d04b4c80dd00b59/e2e/kb/sre-redis-notes.md)

## Knowledge-base matches

- checkout-api latency runbook (local, /agent/repos/tmp-4d04b4c80dd00b59/e2e/kb/checkout-api-latency.md, score 0.495): # checkout-api latency runbook If checkout-api p99 latency jumps after a deploy, inspect the Redis connection pool. The 2.14.0 change reduced `maxTotal` from 50 to 8 and caused `RedisTimeoutException`. Restore the previous pool size, then watch p99 and error rate for fifteen minutes. Contact the payments on-call if authorizations continue to time out.
- checkout-api latency runbook (OPS, http://localhost:32889/wiki/spaces/OPS/pages/9001, score 0.426): Inspect Redis pool wait time and maxTotal after a checkout-api deploy.
- SRE Redis pool notes (local, /agent/repos/tmp-4d04b4c80dd00b59/e2e/kb/sre-redis-notes.md, score 0.338): # SRE Redis pool notes Internal SRE notes for the checkout-api Redis pool. These details stay on the sre team. Rollback maxTotal to 50 and drain waiters before reopening traffic.

## Actions taken

- sam: Page alex@lumencart.test and roll back Redis pool. Phone 415-555-0142.

## Follow-up action items

- Diff the latest deploy against the previous version
- Check whether rollback restores latency and error rate
- Confirm feature flags flipped in the same window

## Open questions

- Resolution time is unknown from the connected sources.

## Sources

- pagerduty
- opsgenie
- datadog
- servicenow
- sentry
- github
- argocd
- azure-activity
- tempo
- jira
- zendesk
- prometheus
- influx
- opensearch
- chat

This report is assembled from connected sources. Missing fields are marked unknown. Suspected causes are hypotheses, not confirmed findings.
```
