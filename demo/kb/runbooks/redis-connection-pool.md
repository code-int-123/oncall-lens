# Redis connection pool exhaustion

## When to use
Use this runbook when logs show `Could not get a resource from the pool`, `maxTotal`, or `RedisTimeoutException`.

## Signals
- `redis_pool_wait_seconds` rising
- `redis_pool_active` stuck at `maxTotal`
- checkout-api threads blocked in PaymentAuthorizer

## Checks
1. Read the current pool config (`maxTotal`, `maxIdle`, `maxWait`).
2. Compare with the previous release. A drop from 50 to 8 connections is enough to saturate checkout under peak traffic.
3. Look for a deploy event immediately before the first timeout.

## Recovery
Restore the last known-good pool size, then watch wait time and p99 latency for 15 minutes.
