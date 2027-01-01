# LumenCart on-call overview

LumenCart is a fictional retail site used only as sample data for oncall-lens.

Primary services:
- checkout-api
- payments-api
- catalog-api

Incident channel pattern: `#inc-<number>`

When checkout latency and payment timeouts rise together, start with the checkout-api latency runbook and the Redis pool runbook before changing payments-api.
