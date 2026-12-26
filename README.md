# Krikbuzz Live

A React dashboard for real cricket scores, upcoming fixtures and results. Spring Boot fetches [CricketData](https://cricketdata.org/) on the server. PostgreSQL stores the shared score cache and chat history. Redis distributes chat events.

## Run locally

Start Docker Desktop. Install a JDK that can build Java 21, Node.js 22.12 or newer, npm, curl and OpenSSL. The repository includes the Maven wrapper. For a new checkout, run `./scripts/setup-env.sh` and set `CRICKET_DATA_API_KEY` in the root `.env`. Keep it out of the frontend and source control. From the project root on macOS or Linux, run

```sh
./scripts/dev.sh
```

Open [Krikbuzz](http://localhost:5173). The script keeps any existing `.env`, starts PostgreSQL and Redis, and reuses a running backend on 8088 or 8080. Otherwise it builds and starts the backend on 8088. It installs the frontend dependencies on first use. On macOS the script looks for Java 21 and then 23 when `JAVA_HOME` is unset.

- [Matches](http://localhost:5173) opens the first live game, upcoming fixture or recent result. Links use CricketData match IDs.
- [API documentation](http://localhost:8088/api/docs) and [backend health](http://localhost:8088/api/health) use the default script port.
- The management endpoint is on port 9090. PostgreSQL and Redis bind to localhost on ports 5432 and 6379.

Press Ctrl+C in the terminal to stop the processes the script started. To stop the database and Redis while preserving PostgreSQL data, run

```sh
docker compose -f docker-compose.dev.yml down
```

## Frontend development

With Spring Boot already running, start just the frontend with `cd frontend && npm ci && npm run dev`. Vite forwards `/api` and WebSocket upgrades at `/ws`. It checks for a backend on port 8088 at startup, then defaults to 8080. To specify another address, run `API_TARGET=http://127.0.0.1:8082 npm run dev` in `frontend`.

Use the hostname `localhost` in your browser. Spring checks the WebSocket origin against `FRONTEND_ORIGIN` in the root `.env`. If you change the origin or any server settings, restart Spring Boot. Keep secrets in the root `.env` only.

Run `npm run build` in `frontend` to create `dist/`. Use `npm run preview` after stopping the dev server to test the build on port 5173. For deployment, serve `dist/` over HTTPS, route `/match/*` to `index.html`, and proxy `/api/*` and `/ws` to Spring Boot on the same origin. Enable WebSocket upgrades on the proxy.

## Match data and limits

- `GET /api/matches` uses [CricketData’s cricScore feed](https://cricketdata.org/cricket-score-cricscore-api/) for live games, recent results and upcoming fixtures. The browser checks the backend every minute. The server refreshes on demand after 20 minutes and shows the last successful snapshot as cached if a refresh fails. Scores can also lag at the provider.
- `GET /api/matches/{id}` and `GET /api/matches/{id}/scorecard` read from the shared feed and any saved details. Sign in to request a shared refresh, match information or player stats. The corresponding POST routes are `/api/matches/refresh`, `/api/matches/{id}/info` and `/api/matches/{id}/scorecard`. The request costs budgeted for these actions are 1, 1 and 10 hits respectively. Coverage varies by fixture.
- The server reserves 72 of 100 hits per rolling 24 hours for the shared feed. Extra refreshes and details share 28 hits. PostgreSQL records reservations before calling the provider. The server also respects lower remaining usage reported by CricketData. Requests for the same action have a two-minute cooldown.
- Accounts can ask questions about the reported scores, start times, venue and series. Posting in match chat requires server-side moderation. Set `GEMINI_API_KEY` or another supported AI provider in `.env` and restart Spring Boot to enable chat posting. Public chat history and match questions work without an AI key.
- The score feed does not provide individual deliveries. Ball commentary, wicket alerts, over predictions, rankings and manual simulation are excluded from this interface. Historical demo records are retained separately. The old generator and its endpoints are isolated behind the `simulator-test` Spring profile for legacy integration tests.

## Verification

- In `frontend`, run `npm run lint`, `npm test` and `npm run build`.
- In `backend`, run `./mvnw test` for unit tests or `./mvnw verify` for the Docker-backed integration suite.
- In `tests`, run `npm ci` and `npx playwright install chromium` once. With the project running, use `npm run e2e` for read-only browser tests. Use `PLAYWRIGHT_CHANNEL=chrome` to select an installed Chrome.
- The Node contract and reconnect suites in `tests` exercise the legacy simulator protocol. The CricketData integration tests use a mock provider and isolated containers, keeping them independent of the real API quota.
