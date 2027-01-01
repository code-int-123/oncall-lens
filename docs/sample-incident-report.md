<!-- Demo-mode sample generated from invented LumenCart data. Timestamps are relative to generation time. -->

# Incident report: Checkout latency and payment timeouts after checkout-api 2.14.0

- Incident id: INC-4821
- Service: checkout-api
- Severity: critical
- Impact: 2 related ticket(s). Customer cannot complete checkout; page spins after Pay. Blast radius: checkout-api, storefront, ingress.
- Status: triggered
- Started: 2027-01-01T22:29:41.262452211Z
- Detected: 2027-01-01T22:29:41.263528199Z
- Resolved: unknown
- Window: 2027-01-01T21:37:41.262510011Z to 2027-01-01T23:07:41.262510011Z

## Summary

Correlation for checkout-api: 3 alerts, 2 error groups, 4 log lines, 9 changes, 2 traces, 2 tickets. Recent change: checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8. Error trace: POST /checkout. Top error: RedisTimeoutException: timeout waiting for idle object. p99 latency 2.8s, error rate 14%, Redis pool saturated at maxTotal=8 after the 2.14.0 deploy.

## Timeline

- 2027-01-01T21:07:41.275892902Z [change] Feature flag cart-lock-v2 enabled in prod (demo CFG-778)
- 2027-01-01T22:17:41.276296788Z [change] Merged PR #882 Reduce Redis pool maxTotal from 50 to 8 (github gh-pr-882)
- 2027-01-01T22:21:41.276290424Z [change] GitHub deployment of lumencart/checkout-api 2.14.0 to production (github gh-dep-2140)
- 2027-01-01T22:22:41.262283023Z [deploy] checkout-api 2.14.0 rolled out to prod (pagerduty INC-4821)
- 2027-01-01T22:22:41.275883438Z [change] checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8 (demo DEP-2140)
- 2027-01-01T22:22:41.276269136Z [change] ReplicaSet checkout-api-7d9f revision 42 image checkout-api:2.14.0 (kubernetes k8s-rs-2140)
- 2027-01-01T22:22:41.276303949Z [change] Argo CD sync of checkout-api revision 2.14.0 (argocd argo-42)
- 2027-01-01T22:22:41.276308240Z [change] CloudTrail UpdateService on checkout-api (cloudtrail ct-88)
- 2027-01-01T22:23:41.276312756Z [change] Azure Microsoft.Web/sites/restart (Succeeded) on checkout-api (azure-activity az-19)
- 2027-01-01T22:27:41.262300839Z [metric] Redis pool wait time climbed above 250ms (pagerduty INC-4821)
- 2027-01-01T22:27:41.265906648Z [log] redis pool wait 312ms exceeded budget 50ms (loki checkout-api)
- 2027-01-01T22:29:41.262305825Z [alert] PagerDuty PD-4821 triggered for p99 latency (pagerduty INC-4821)
- 2027-01-01T22:29:41.263528199Z [alert] checkout-api p99 latency above 2s (pagerduty PD-4821)
- 2027-01-01T22:29:41.265919723Z [log] Could not get a resource from the pool; maxTotal=8 (loki checkout-api)
- 2027-01-01T22:30:41.262310543Z [error] Sentry issue CHECKOUT-1842 RedisTimeoutException (pagerduty INC-4821)
- 2027-01-01T22:30:41.262452211Z [metric_anomaly] http_request_duration_p99_seconds value 2.8 vs baseline 0.42 (demo http_request_duration_p99_seconds)
- 2027-01-01T22:30:41.263563161Z [alert] checkout-api error rate > 10% (datadog DD-2201)
- 2027-01-01T22:30:41.265924416Z [log] PaymentAuthorizer failed: RedisTimeoutException (datadog checkout-api)
- 2027-01-01T22:30:41.277571057Z [trace] POST /checkout 2840ms error (tempo trc-checkout-4821)
- 2027-01-01T22:31:41.276279872Z [change] Pod checkout-api-7d9f-xk2 container checkout restarts=3 lastState=OOMKilled (kubernetes k8s-oom-12)
- 2027-01-01T22:31:41.277586833Z [trace] PaymentAuthorizer.authorize 1910ms error (jaeger trc-checkout-4819)
- 2027-01-01T22:32:41.263570159Z [alert] Redis command latency high on checkout cache (grafana GF-17)
- 2027-01-01T22:33:41.262315936Z [chat] On-call opened #inc-4821 and paged payments (pagerduty INC-4821)
- 2027-01-01T22:33:41.280734027Z [chat] alex: PD-4821 firing. checkout-api p99 > 2s. Opening incident. (chat inc-4821)
- 2027-01-01T22:35:41.280746993Z [chat] sam: Sentry CHECKOUT-1842 is RedisTimeoutException in PaymentAuthorizer. (chat inc-4821)
- 2027-01-01T22:37:41.278907120Z [ticket] INC: checkout-api latency and payment timeouts (jira JSM-331)
- 2027-01-01T22:39:41.280749536Z [chat] alex: 2.14.0 went out 45m ago. Diff shows redis pool maxTotal 50 -> 8. (chat inc-4821)
- 2027-01-01T22:42:41.278891626Z [ticket] Checkout spinner after Pay — card not charged (zendesk LC-18421)
- 2027-01-01T22:47:41.262320053Z [note] Rolled traffic to previous checkout-api replica set; latency still high (pagerduty INC-4821)
- 2027-01-01T22:47:41.280751260Z [chat] sam: Rolled replica set back; pool config still 8. Latency still high. (chat inc-4821)
- 2027-01-01T22:55:41.265932277Z [log] pool exhausted: maxTotal=8 active=8 waiters=36 (loki checkout-api)
- 2027-01-01T22:57:41.280753635Z [chat] alex: Zendesk tickets arriving: checkout spinner after Pay. (chat inc-4821)
- 2027-01-01T22:59:41.280754986Z [chat] sam: Page [redacted-email] and roll back Redis pool. Phone [redacted-phone]. (chat inc-4821)
- 2027-01-01T23:01:41.265365493Z [error] RedisTimeoutException: timeout waiting for idle object (sentry CHECKOUT-1842)
- 2027-01-01T23:02:41.265389947Z [error] pool exhausted: checkout-redis maxTotal=8 (datadog DDLOG-9)
- unknown [note] Customer checkout spinning after pay click. (pagerduty INC-4821)
- unknown [note] Suspect Redis pool change in 2.14.0; previous pool size was 50. (pagerduty INC-4821)

## Suspected root cause

Memory leak or OOM kill

Confidence: 0.62

Logs or alerts mention an out-of-memory kill or a leak.

These are ranked hypotheses, not confirmed root causes. Confidence is an estimate from overlapping signals and cited sources. Verify each item with the recommended checks before acting.

Evidence:
- alert / datadog: checkout-api error rate > 10% (DD-2201)
- log / loki: redis pool wait 312ms exceeded budget 50ms (checkout-api)
- error / sentry: RedisTimeoutException: timeout waiting for idle object (CHECKOUT-1842)
- kb / local: Postmortem: checkout Redis pool exhaustion (2025-11-03) (demo/kb/postmortems/2025-11-checkout-redis-pool.md)
- kb / local: checkout-api latency runbook (demo/kb/runbooks/checkout-api-latency.md)
- kb / local: Postmortem: payments-api certificate expiry (2025-08-19) (demo/kb/postmortems/2025-08-payment-cert-expiry.md)

## Similar past incidents and what fixed them

- INC-3902 checkout-api latency after Redis pool shrink (checkout-api): Restored Redis pool maxTotal to 50 and rolled back checkout-api 2.13.4
- INC-3510 payments-api certificate expiry (payments-api): Rotated the payments-api certificate

## Knowledge-base matches

- Postmortem: checkout Redis pool exhaustion (2025-11-03) (local, demo/kb/postmortems/2025-11-checkout-redis-pool.md, score 0.734): # Postmortem: checkout Redis pool exhaustion (2025-11-03) ## Summary checkout-api p99 latency exceeded 2s after a release reduced the Redis pool `maxTotal` from 50 to 8. PaymentAuthorizer threw `RedisTimeoutException`. Customer tickets described a spinner after Pay. ## Timeline - 13:58 checkout-api deployed - 14:04 Redis pool wait time climbed - 14:07 PagerDuty latency alert fired - 14:20 pool siz…
- checkout-api latency runbook (local, demo/kb/runbooks/checkout-api-latency.md, score 0.758): # checkout-api latency runbook Service: checkout-api ## Symptoms - PagerDuty alert: checkout-api p99 latency above 2s - Datadog monitor: checkout-api error rate > 10% - Customers report a checkout spinner after Pay ## First checks 1. Confirm whether a deploy or config change landed in the last hour. 2. Inspect Redis pool wait time and `maxTotal` for the checkout cache. 3. Open Sentry issues for `R…
- Postmortem: payments-api certificate expiry (2025-08-19) (local, demo/kb/postmortems/2025-08-payment-cert-expiry.md, score 0.58): # Postmortem: payments-api certificate expiry (2025-08-19) ## Summary payments-api failed TLS handshakes to the card gateway after a certificate expired. Checkout returned payment errors, but Redis pool metrics stayed healthy. ## Distinguishing signals - Handshake / certificate errors in payments-api logs - No `RedisTimeoutException` in checkout-api - Gateway status page showed elevated TLS failur…
- Redis connection pool exhaustion (local, demo/kb/runbooks/redis-connection-pool.md, score 0.724): # Redis connection pool exhaustion ## When to use Use this runbook when logs show `Could not get a resource from the pool`, `maxTotal`, or `RedisTimeoutException`. ## Signals - `redis_pool_wait_seconds` rising - `redis_pool_active` stuck at `maxTotal` - checkout-api threads blocked in PaymentAuthorizer ## Checks 1. Read the current pool config (`maxTotal`, `maxIdle`, `maxWait`). 2. Compare with th…
- checkout-api latency runbook (local, demo/kb/runbooks/checkout-api-latency.md, score 0.622): nts-api timeouts backing up checkout threads. - A bad release that holds cart locks longer than the previous version. ## Mitigation - Restore the previous Redis pool size if a recent change reduced it. - Roll back checkout-api if the spike started immediately after deploy. - Do not restart Redis until pool metrics and waiters are captured.
- payments-api gateway timeouts (local, demo/kb/runbooks/payment-gateway-timeouts.md, score 0.616): # payments-api gateway timeouts ## Symptoms - Opsgenie: payments-api timeout rate elevated - Sentry: PaymentGatewayTimeout after 1500ms ## Checks 1. Determine whether checkout-api cancelled the charge because its own request timed out. 2. Inspect payment gateway latency separately from checkout Redis waits. 3. If checkout errors started first, treat payments timeouts as a downstream symptom. ## No…

## Actions taken

- checkout-api 2.14.0 rolled out to prod
- On-call opened #inc-4821 and paged payments
- Rolled traffic to previous checkout-api replica set; latency still high
- sam: Rolled replica set back; pool config still 8. Latency still high.
- sam: Page [redacted-email] and roll back Redis pool. Phone [redacted-phone].

## Follow-up action items

- Confirm the cited signal on the live system
- Check whether the symptom stops after mitigation

## Open questions

- Resolution time is unknown from the connected sources.

## Sources

- datadog
- pagerduty
- grafana
- sentry
- demo
- github
- kubernetes
- argocd
- cloudtrail
- azure-activity
- tempo
- jaeger
- zendesk
- jira
- chat

This report is assembled from connected sources. Missing fields are marked unknown. Suspected causes are hypotheses, not confirmed findings.
