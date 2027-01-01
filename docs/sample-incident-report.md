<!-- Demo-mode sample generated from invented LumenCart data. Timestamps are relative to generation time. -->

# Incident report: Checkout latency and payment timeouts after checkout-api 2.14.0

- Incident id: INC-4821
- Service: checkout-api
- Severity: critical
- Impact: 2 related ticket(s). Customer cannot complete checkout; page spins after Pay.
- Status: triggered
- Started: 2027-01-01T14:55:42.959813095Z
- Detected: 2027-01-01T14:55:42.961941297Z
- Resolved: unknown
- Window: 2027-01-01T13:33:42.959855943Z to 2027-01-01T15:33:42.959855943Z

## Summary

Correlation for checkout-api: 3 alerts, 2 error groups, 4 log lines, 2 changes, 2 tickets. Recent change: checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8. Top error: RedisTimeoutException: timeout waiting for idle object. p99 latency 2.8s, error rate 14%, Redis pool saturated at maxTotal=8 after the 2.14.0 deploy.

## Timeline

- 2027-01-01T13:33:42.966162676Z [change] Feature flag cart-lock-v2 enabled in prod (demo CFG-778)
- 2027-01-01T14:48:42.959673366Z [deploy] checkout-api 2.14.0 rolled out to prod (pagerduty INC-4821)
- 2027-01-01T14:48:42.966153704Z [change] checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8 (demo DEP-2140)
- 2027-01-01T14:53:42.959689275Z [metric] Redis pool wait time climbed above 250ms (pagerduty INC-4821)
- 2027-01-01T14:53:42.964346610Z [log] redis pool wait 312ms exceeded budget 50ms (loki checkout-api)
- 2027-01-01T14:55:42.959693271Z [alert] PagerDuty PD-4821 triggered for p99 latency (pagerduty INC-4821)
- 2027-01-01T14:55:42.961941297Z [alert] checkout-api p99 latency above 2s (pagerduty PD-4821)
- 2027-01-01T14:55:42.964355852Z [log] Could not get a resource from the pool; maxTotal=8 (loki checkout-api)
- 2027-01-01T14:56:42.959698035Z [error] Sentry issue CHECKOUT-1842 RedisTimeoutException (pagerduty INC-4821)
- 2027-01-01T14:56:42.959813095Z [metric_anomaly] http_request_duration_p99_seconds value 2.8 vs baseline 0.42 (demo http_request_duration_p99_seconds)
- 2027-01-01T14:56:42.961987807Z [alert] checkout-api error rate > 10% (datadog DD-2201)
- 2027-01-01T14:56:42.964359027Z [log] PaymentAuthorizer failed: RedisTimeoutException (datadog checkout-api)
- 2027-01-01T14:58:42.961993059Z [alert] Redis command latency high on checkout cache (grafana GF-17)
- 2027-01-01T14:59:42.959700464Z [chat] On-call opened #inc-4821 and paged payments (pagerduty INC-4821)
- 2027-01-01T14:59:42.971389815Z [chat] alex: PD-4821 firing. checkout-api p99 > 2s. Opening incident. (chat inc-4821)
- 2027-01-01T15:01:42.971402152Z [chat] sam: Sentry CHECKOUT-1842 is RedisTimeoutException in PaymentAuthorizer. (chat inc-4821)
- 2027-01-01T15:03:42.966871306Z [ticket] INC: checkout-api latency and payment timeouts (jira JSM-331)
- 2027-01-01T15:05:42.971404772Z [chat] alex: 2.14.0 went out 45m ago. Diff shows redis pool maxTotal 50 -> 8. (chat inc-4821)
- 2027-01-01T15:08:42.966858889Z [ticket] Checkout spinner after Pay — card not charged (zendesk LC-18421)
- 2027-01-01T15:13:42.959702705Z [note] Rolled traffic to previous checkout-api replica set; latency still high (pagerduty INC-4821)
- 2027-01-01T15:13:42.971407468Z [chat] sam: Rolled replica set back; pool config still 8. Latency still high. (chat inc-4821)
- 2027-01-01T15:21:42.964363371Z [log] pool exhausted: maxTotal=8 active=8 waiters=36 (loki checkout-api)
- 2027-01-01T15:23:42.971409349Z [chat] alex: Zendesk tickets arriving: checkout spinner after Pay. (chat inc-4821)
- 2027-01-01T15:27:42.963757414Z [error] RedisTimeoutException: timeout waiting for idle object (sentry CHECKOUT-1842)
- 2027-01-01T15:28:42.963774518Z [error] pool exhausted: checkout-redis maxTotal=8 (datadog DDLOG-9)
- unknown [note] Customer checkout spinning after pay click. (pagerduty INC-4821)
- unknown [note] Suspect Redis pool change in 2.14.0; previous pool size was 50. (pagerduty INC-4821)

## Suspected root cause

Regression introduced by deploy DEP-2140

Confidence: 0.68

A change landed shortly before the incident window: checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8

These are ranked hypotheses, not confirmed root causes. Confidence is an estimate from overlapping signals and cited sources. Verify each item with the recommended checks before acting.

Evidence:
- change / demo: checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8 (DEP-2140)
- alert / pagerduty: checkout-api p99 latency above 2s (PD-4821)
- kb / local: checkout-api latency runbook (demo/kb/runbooks/checkout-api-latency.md)
- kb / local: Postmortem: checkout Redis pool exhaustion (2025-11-03) (demo/kb/postmortems/2025-11-checkout-redis-pool.md)
- kb / local: Redis connection pool exhaustion (demo/kb/runbooks/redis-connection-pool.md)

## Knowledge-base matches

- checkout-api latency runbook (local, demo/kb/runbooks/checkout-api-latency.md, score 0.728): # checkout-api latency runbook Service: checkout-api ## Symptoms - PagerDuty alert: checkout-api p99 latency above 2s - Datadog monitor: checkout-api error rate > 10% - Customers report a checkout spinner after Pay ## First checks 1. Confirm whether a deploy or config change landed in the last hour. 2. Inspect Redis pool wait time and `maxTotal` for the checkout cache. 3. Open Sentry issues for `R…
- Postmortem: checkout Redis pool exhaustion (2025-11-03) (local, demo/kb/postmortems/2025-11-checkout-redis-pool.md, score 0.669): # Postmortem: checkout Redis pool exhaustion (2025-11-03) ## Summary checkout-api p99 latency exceeded 2s after a release reduced the Redis pool `maxTotal` from 50 to 8. PaymentAuthorizer threw `RedisTimeoutException`. Customer tickets described a spinner after Pay. ## Timeline - 13:58 checkout-api deployed - 14:04 Redis pool wait time climbed - 14:07 PagerDuty latency alert fired - 14:20 pool siz…
- Redis connection pool exhaustion (local, demo/kb/runbooks/redis-connection-pool.md, score 0.596): # Redis connection pool exhaustion ## When to use Use this runbook when logs show `Could not get a resource from the pool`, `maxTotal`, or `RedisTimeoutException`. ## Signals - `redis_pool_wait_seconds` rising - `redis_pool_active` stuck at `maxTotal` - checkout-api threads blocked in PaymentAuthorizer ## Checks 1. Read the current pool config (`maxTotal`, `maxIdle`, `maxWait`). 2. Compare with th…
- Postmortem: payments-api certificate expiry (2025-08-19) (local, demo/kb/postmortems/2025-08-payment-cert-expiry.md, score 0.506): # Postmortem: payments-api certificate expiry (2025-08-19) ## Summary payments-api failed TLS handshakes to the card gateway after a certificate expired. Checkout returned payment errors, but Redis pool metrics stayed healthy. ## Distinguishing signals - Handshake / certificate errors in payments-api logs - No `RedisTimeoutException` in checkout-api - Gateway status page showed elevated TLS failur…
- LumenCart on-call overview (local, demo/kb/docs/oncall-overview.md, score 0.506): # LumenCart on-call overview LumenCart is a fictional retail site used only as sample data for oncall-lens. Primary services: - checkout-api - payments-api - catalog-api Incident channel pattern: `#inc-<number>` When checkout latency and payment timeouts rise together, start with the checkout-api latency runbook and the Redis pool runbook before changing payments-api.
- checkout-api latency runbook (local, demo/kb/runbooks/checkout-api-latency.md, score 0.505): nts-api timeouts backing up checkout threads. - A bad release that holds cart locks longer than the previous version. ## Mitigation - Restore the previous Redis pool size if a recent change reduced it. - Roll back checkout-api if the spike started immediately after deploy. - Do not restart Redis until pool metrics and waiters are captured.

## Actions taken

- checkout-api 2.14.0 rolled out to prod
- On-call opened #inc-4821 and paged payments
- Rolled traffic to previous checkout-api replica set; latency still high
- sam: Rolled replica set back; pool config still 8. Latency still high.

## Follow-up action items

- Diff the latest deploy against the previous version
- Check whether rollback restores latency and error rate
- Confirm feature flags flipped in the same window

## Open questions

- Resolution time is unknown from the connected sources.

## Sources

- pagerduty
- datadog
- grafana
- sentry
- demo
- zendesk
- jira
- chat

This report is assembled from connected sources. Missing fields are marked unknown. Suspected causes are hypotheses, not confirmed findings.
