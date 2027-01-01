# Webhook fixtures for v0.5 auto-investigation

oncall-lens 0.4 does not accept inbound webhooks. These fixtures describe the deliveries a v0.5 receiver should handle. They use invented ids only.

- `duplicate-delivery.json` — the same `deliveryId` arrives twice and must be applied once (replay and idempotency).
- `out-of-order.json` — a later status arrives before the earlier status and must be ordered by `occurredAt`.
- `bad-signature.json` — `signature` does not match the body and must be rejected.
- `burst.json` — many deliveries arrive together and must be accepted without dropping the incident id.
