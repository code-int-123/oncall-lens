# Postmortem: payments-api certificate expiry (2025-08-19)

## Summary
payments-api failed TLS handshakes to the card gateway after a certificate expired. Checkout returned payment errors, but Redis pool metrics stayed healthy.

## Distinguishing signals
- Handshake / certificate errors in payments-api logs
- No `RedisTimeoutException` in checkout-api
- Gateway status page showed elevated TLS failures

## Lesson
Do not assume every payment timeout is a Redis or checkout problem. Check certificate expiry when handshake errors are present.
