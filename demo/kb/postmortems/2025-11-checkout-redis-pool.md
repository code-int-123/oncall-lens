# Postmortem: checkout Redis pool exhaustion (2025-11-03)

## Summary
checkout-api p99 latency exceeded 2s after a release reduced the Redis pool `maxTotal` from 50 to 8. PaymentAuthorizer threw `RedisTimeoutException`. Customer tickets described a spinner after Pay.

## Timeline
- 13:58 checkout-api deployed
- 14:04 Redis pool wait time climbed
- 14:07 PagerDuty latency alert fired
- 14:20 pool size restored; latency recovered

## Root cause
The pool change was copied from a staging profile. Production checkout concurrency needs a larger pool.

## What matched
- Deploy shortly before the alert
- Logs: `pool exhausted` and `maxTotal=8`
- Similar customer reports about checkout spinner

## Follow-up
Add a startup check that refuses to boot if production `maxTotal` is below 32.
