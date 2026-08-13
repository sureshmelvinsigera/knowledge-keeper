# Payment Service — Initial Design

Date: 2025-08-20

## Approach

The payment service will expose synchronous REST endpoints. Orders call the
payment service directly and wait for a response. Primary concern is latency:
we target p99 under 150ms for the authorize call.

## Decisions

- Synchronous REST between order service and payment service
- Retries handled by the caller with a 2-attempt budget
- PostgreSQL for the transactions table

## Open questions

- What happens if the payment provider is slow? Timeouts cascade to the caller.
- Do we need a queue for retries instead of caller-side retries?