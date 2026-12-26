# Krikbuzz Live

Follow cricket scores, search fixtures by team or series, and join a moderated chat for each match. The React dashboard gets real match data from [CricketData](https://cricketdata.org/) through a Spring Boot API.

[Quick start](#quick-start) · [Configuration](#configuration) · [Architecture](#architecture) · [API](#api-reference) · [Testing](#testing) · [Deployment](#deployment) · [Troubleshooting](#troubleshooting)

![Krikbuzz dashboard showing an Australia vs New Zealand score, match details and tabs for the scorecard and live chat](docs/dashboard.png)

**Visitors** can browse live matches, upcoming fixtures and results, open scorecards, and read chat history. **Signed-in fans** can request fresh data, load player statistics, ask questions about a match, and post messages.

Chat messages arrive over WebSockets after moderation. Scores use a [shared 20-minute cache](#score-freshness-and-limits).

## Quick start

### 1. Prepare your environment

On macOS or Linux, install the following tools before cloning the repository.

- JDK 21 and Node.js 22.12+ with npm
- Docker with Compose v2 for PostgreSQL 17 and Redis 7
- Git, Bash, curl and OpenSSL

Start Docker. The repository includes the Maven wrapper.

```bash
git clone https://github.com/sahilkumarclass/krikbuzz-live.git
cd krikbuzz-live
./scripts/setup-env.sh
```

The setup script creates a root `.env` with random credentials and preserves any existing file. Run the remaining commands from the repository root.

### 2. Configure the data providers

Open `.env` in your editor and fill in the existing entries.

| Variable | When you need it |
| --- | --- |
| `CRICKET_DATA_API_KEY` | Required to load matches. Use your [CricketData subscription](https://cricketdata.org/subscriptions.aspx) key. |
| `GEMINI_API_KEY` | Required for the default chat moderator. Scores, chat history and **Ask the match** work without it. |

Keep provider keys in the server environment. The frontend only calls Krikbuzz. Never commit `.env`, SSH private keys or database exports.

### 3. Start and verify

```bash
./scripts/dev.sh
```

Open **[Krikbuzz on localhost:5173](http://localhost:5173)**. Select a match, open **Scorecard**, then try **Live chat**. To test chat locally, sign into two accounts in separate browser profiles and open the same match.

The script starts the data services, installs frontend dependencies on first use and launches Vite. It reuses a healthy backend on port `8088` or `8080`. If neither is running, it builds and starts Spring Boot on `8088`. Flyway applies database migrations at startup.

In a second terminal, check the default backend. If the script reused port `8080`, substitute that port below.

```bash
curl -fsS http://localhost:8088/api/health
curl -fsS http://localhost:8088/api/matches
```

The health check returns `{"status":"ok"}`. The matches request checks the provider configuration and returns a JSON array. An empty array means the feed has no fixtures to display.

### 4. Stop the local stack

Press **Ctrl+C** in the development terminal. A backend that was already running stays up. The following command stops the data services and preserves the PostgreSQL volume.

```bash
docker compose -f docker-compose.dev.yml down
```

## Configuration

See [`.env.example`](.env.example) for the full template and [`application.yml`](backend/src/main/resources/application.yml) for Spring defaults. Restart the backend after changing its environment.

| Setting | Purpose |
| --- | --- |
| `JWT_SECRET` | Signs login tokens. Keep the generated value or supply at least 32 random bytes. |
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | Configure the database and the application with matching credentials. |
| `REDIS_HOST`, `REDIS_PORT` | The local script uses `127.0.0.1:6379`. The server bundle uses the Compose service `redis`. |
| `FRONTEND_ORIGIN` | Comma-separated browser origins allowed for API and WebSocket connections. Include the scheme and port, with no trailing slash. |
| `AI_PROVIDER` | Defaults to `gemini`. For Groq or OpenRouter, configure the corresponding provider, key and model in the template. |
| `SERVER_PORT` | The standalone JAR defaults to `8080`. To override the development script's default, run `SERVER_PORT=8082 ./scripts/dev.sh`. |

### Frontend development

With Spring Boot already running, start Vite on its own. Stop any existing Vite process on port `5173` first.

```bash
npm --prefix frontend ci
npm --prefix frontend run dev
```

Vite proxies `/api` and `/ws` to the backend. It checks port `8088` first and falls back to `8080`. For a custom backend, run `API_TARGET=http://127.0.0.1:8082 npm --prefix frontend run dev`.

## Architecture

```mermaid
flowchart LR
    UI["React dashboard"] -->|REST and WebSocket| API["Spring Boot"]
    API -->|Fixtures and scores| Feed["CricketData"]
    API -->|Message moderation| AI["AI provider"]
    API -->|Accounts, chat and scores| DB[("PostgreSQL")]
    API <-->|Chat events and rate limits| Cache[("Redis")]
```

**Ask the match** answers questions about the score, schedule, venue and series using the selected fixture and saved match details.

**Live chat** allows five posting attempts per user per match every ten seconds by default. Spring filters abuse and requests moderation before saving and broadcasting each message. If moderation is unavailable, the message stays unpublished.

### Score freshness and limits

The browser checks the backend every minute. On the first request after **20 minutes**, the backend refreshes the shared [cricScore feed](https://cricketdata.org/cricket-score-cricscore-api/). If an automatic refresh fails, the dashboard can show the last successful snapshot with a **Cached** label.

| Provider request | Budgeted hits per fetch |
| --- | ---: |
| Shared score feed or manual refresh | 1 |
| Match details | 1 |
| Player scorecard | 10 |

The application budgets 100 hits per rolling 24 hours. Early refreshes and extra details share up to 28 hits, leaving at least 72 for regular score updates. A lower balance reported by CricketData also applies. The backend records each reservation before calling the provider and enforces a two-minute cooldown per request key. Cached reads do not consume additional hits.

The feed provides match snapshots without individual deliveries. The legacy ball generator runs only under the `simulator-test` Spring profile.

## API reference

Use [Swagger UI](http://localhost:8088/api/docs) or the [OpenAPI document](http://localhost:8088/api/docs/openapi) on the default development backend. Replace `{id}` with a match ID from `GET /api/matches`. For signed-in requests, send the `token` returned by signup or login in the `Authorization: Bearer <token>` header.

| Method and path | Access | Action |
| --- | --- | --- |
| `GET /api/health`, `GET /api/time` | Public | Check the API or read server time in epoch milliseconds |
| `POST /api/auth/signup`, `POST /api/auth/login` | Public | Create an account or sign in |
| `GET /api/auth/me`, `POST /api/auth/logout` | Signed in | Read the current profile or revoke the token |
| `GET /api/matches`, `GET /api/matches/{id}` | Public | List fixtures or read one match |
| `GET /api/matches/{id}/scorecard` | Public | Read the score and any saved details |
| `POST /api/matches/refresh` | Signed in | Refresh the shared feed |
| `POST /api/matches/{id}/info`, `POST /api/matches/{id}/scorecard` | Signed in | Request match details or player statistics |
| `POST /api/matches/{id}/ask` | Signed in | Ask a question with `{"question":"What’s the score?"}` |
| `GET /api/matches/{id}/chat` | Public | Read messages. Use `?before=<messageId>` for older entries. |
| `POST /api/matches/{id}/chat` | Signed in | Submit up to 280 characters with `{"text":"Great catch!"}` |

Subscribe to `/ws?matchId={id}` for live events. Send messages through the HTTP endpoint. The dashboard also fetches chat history every 15 seconds to recover missed messages.

## Testing

| Check | Command from the repository root | Requirements |
| --- | --- | --- |
| Frontend lint, tests and build | `(cd frontend && npm run lint && npm test && npm run build)` | Install frontend dependencies first |
| Java unit tests | `(cd backend && ./mvnw test)` | JDK 21 |
| Java unit and integration tests | `(cd backend && ./mvnw verify)` | JDK 21 and Docker for Testcontainers |

The Java integration tests use a mock CricketData client and isolated containers, so they consume no live API quota. The legacy Node contract and reconnect suites target the simulator profile.

For desktop and mobile browser tests, start the application with a working match feed, then run the following in another terminal.

```bash
cd tests
npm ci
npx playwright install chromium
npm run e2e
```

Use `PLAYWRIGHT_CHANNEL=chrome` to select an installed Chrome browser or `FRONTEND_URL=http://localhost:8080` to test the packaged app.

## Deployment

Build the frontend and backend together with [the packaging script](scripts/build-jar.sh).

```bash
./scripts/build-jar.sh
```

| Output | Use it when |
| --- | --- |
| `dist/krikbuzz.jar` | Java 21, PostgreSQL and Redis are already available. Configure the server environment and run `java -jar dist/krikbuzz.jar`. |
| `dist/krikbuzz-server.tar.gz` | Deploying to a Linux VM such as Azure. The bundle includes the same JAR, Docker Compose configuration, setup script and server guide. |

Follow the [server installation and upgrade guide](infrastructure/server/SERVER.md) to generate fresh credentials on the VM. The Compose package binds to `127.0.0.1:8080` by default. For public access, use an HTTPS reverse proxy with WebSocket upgrades on `/ws`. Keep PostgreSQL, Redis and the management port `9090` private.

For a separate static deployment, serve `frontend/dist/` after the frontend build. Route `/match/*` to `index.html` and proxy `/api/*` and `/ws` to Spring Boot on the same origin.

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| Health check succeeds but scores are unavailable | Verify `CRICKET_DATA_API_KEY` in the backend environment, restart Spring Boot and check `GET /api/matches`. |
| Chat returns `503 AI_UNAVAILABLE` | Check the moderator's API key, model and provider quota. Restart the backend after changing settings. |
| Chat history loads but live messages lag | Check `FRONTEND_ORIGIN`, use `localhost` for development and verify that the proxy forwards WebSocket upgrades on `/ws`. |
| A request returns `429` | Check the error code and `Retry-After` header. Chat limits, the CricketData cooldown and the daily budget are independent. |
| Spring Boot cannot connect to the database or Redis | Run `docker compose -f docker-compose.dev.yml ps`. Check credentials and local ports `5432` and `6379`. |

## Repository layout

| Path | Contents |
| --- | --- |
| [`frontend/src/`](frontend/src/) | React dashboard, account dialogs, scorecards and chat |
| [`backend/src/main/`](backend/src/main/) | Spring Boot services, API controllers, WebSockets and Flyway migrations |
| [`backend/src/test/`](backend/src/test/) | Java unit and integration tests |
| [`tests/e2e/`](tests/e2e/) | Playwright browser tests |
| [`scripts/`](scripts/) | Environment setup, local startup and packaging |
| [`infrastructure/server/`](infrastructure/server/) | VM deployment configuration and instructions |

## Contributing

Run the [checks](#testing) for the parts you changed. In your pull request, describe how to reproduce the behavior and what you tested. Include a signed-out screenshot for visual changes. Check the staged diff for credentials and private data before committing.
