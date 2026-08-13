# Standup Notes

Date: 2026-08-10

## Payment service rework

The event-driven redesign is now the plan of record. Payment requests go on
a Kafka topic; the payment worker consumes and emits payment-completed events.
Main concerns have shifted from latency to idempotency and replay safety —
every consumer must tolerate duplicate delivery.

## JWT rotation follow-up

Quarterly rotation amended: key rollover is now triggered from the CI
pipeline instead of a calendar reminder, after the Q2 rotation was missed.