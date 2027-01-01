# checkout-api latency runbook

If checkout-api p99 latency jumps after a deploy, inspect the Redis connection pool.
The 2.14.0 change reduced `maxTotal` from 50 to 8 and caused `RedisTimeoutException`.
Restore the previous pool size, then watch p99 and error rate for fifteen minutes.

Contact the payments on-call if authorizations continue to time out.
