# payments-api gateway timeouts

## Symptoms
- Opsgenie: payments-api timeout rate elevated
- Sentry: PaymentGatewayTimeout after 1500ms

## Checks
1. Determine whether checkout-api cancelled the charge because its own request timed out.
2. Inspect payment gateway latency separately from checkout Redis waits.
3. If checkout errors started first, treat payments timeouts as a downstream symptom.

## Notes
Gateway certificate expiry is a different failure mode: look for handshake errors, not pool exhaustion.
