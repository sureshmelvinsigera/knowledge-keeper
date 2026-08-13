# Architecture Review — Security Topics

Date: 2026-03-14

## JWT rotation

Decision: signing keys rotate quarterly, published via a JWKS endpoint.
Per-request rotation was considered and rejected as operational overkill.
Services cache the JWKS with a 5 minute TTL.

## Payment service concerns

Latency cascades from the synchronous design keep appearing in incident
reviews. Team asked to evaluate an event-driven alternative before Q3.