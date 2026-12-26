# Implementation plan

## Shape
One Spring Boot codebase (modular monolith), four runtime roles chosen with `APP_ROLES`:
`api` (REST + WebSocket), `simulator`, `ai-worker`, `outbox`. All roles together = local development; Compose splits them.

PostgreSQL is authoritative. Redis carries fan-out, rate limits and leaderboard ranking, and every use of it can be rebuilt or recovered from PostgreSQL.

## Verified dependency line
| Concern | Version | Why |
|---|---|---|
| Java | 21 bytecode, Temurin 21 runtime image | required |
| Spring Boot | 3.5.16 | latest 3.x |
| Spring AI | 1.1.8 | 2.x targets Boot 4 |
| springdoc | 2.10.3 | parent is Boot 3.5.16 |
| PostgreSQL / Redis | 17 / 7 | supported by managed Flyway 11.7 / Lettuce |

## Key decisions
1. **Sequence** lives on the `matches` row, incremented under a row lock in the ball transaction. No gaps, no resets.
2. **Outbox** rows commit with the ball; dispatch is triggered after commit and polled as a fallback.
3. **WebSocket** connections register first (REPLAYING, buffering), then read PostgreSQL, then go LIVE atomically.
4. **Reconciler** on every API instance compares `matches.last_seq` to what it broadcast, twice a second, so Redis loss costs latency, not balls.
5. **Predictions** take a shared lock on the same match row the simulator locks exclusively.
6. **Ask the Match**: the LLM only picks a tool from an enum. Java computes and renders every number.
7. **Commentary** is batched and paced to a daily request budget; moderation and Q&A have separate circuit breakers.

## Phases
Foundation → auth → engine/simulator → outbox/WebSocket → predictions → chat → AI → frontend → bonus → verification. Status in `PROGRESS.md`; acceptance criteria in `REQUIREMENTS.md`.
