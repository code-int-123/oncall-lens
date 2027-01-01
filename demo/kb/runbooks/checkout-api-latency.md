# checkout-api latency runbook

Service: checkout-api

## Symptoms
- PagerDuty alert: checkout-api p99 latency above 2s
- Datadog monitor: checkout-api error rate > 10%
- Customers report a checkout spinner after Pay

## First checks
1. Confirm whether a deploy or config change landed in the last hour.
2. Inspect Redis pool wait time and `maxTotal` for the checkout cache.
3. Open Sentry issues for `RedisTimeoutException` and `JedisConnectionException`.
4. Compare Grafana p99 latency with Redis command latency.

## Likely causes
- Redis connection pool too small after a config change (`maxTotal` reduced).
- Downstream payments-api timeouts backing up checkout threads.
- A bad release that holds cart locks longer than the previous version.

## Mitigation
- Restore the previous Redis pool size if a recent change reduced it.
- Roll back checkout-api if the spike started immediately after deploy.
- Do not restart Redis until pool metrics and waiters are captured.
