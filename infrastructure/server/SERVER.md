# Krikbuzz server

The executable `krikbuzz.jar` includes React, the Spring Boot API, WebSockets and the PostgreSQL migrations. The browser uses one origin for everything. The server needs outbound HTTPS access to CricketData and your AI provider, plus outbound STARTTLS access to `smtp.gmail.com:587` for email verification.

## Install on a Linux VM with Docker Compose

Upload `krikbuzz-server.tar.gz` to your home directory. With Docker, Compose v2 and OpenSSL installed, run

```sh
mkdir -p ~/krikbuzz
cd ~/krikbuzz
tar -xzf ~/krikbuzz-server.tar.gz
./scripts/setup-env.sh
./scripts/setup-gmail.sh
nano .env
```

Use a sending Google account with [2-Step Verification](https://support.google.com/accounts/answer/185833). Enter its address and a [Google app password](https://myaccount.google.com/apppasswords) at the hidden password prompt. The script saves them in `.env` as `GMAIL_ADDRESS` and `GMAIL_APP_PASSWORD`. Configure these **before upgrading**. Existing fans sign in again and verify their email once. Without a working sender, new signups and unverified fan logins cannot complete.

Set `CRICKET_DATA_API_KEY` for match scores and `GEMINI_API_KEY` for moderated chat. Set `FRONTEND_ORIGIN` to the exact browser origin including the scheme and any nonstandard port, with no trailing slash. For an SSH tunnel use `http://localhost:8080`. For a public site use your HTTPS origin, for example `https://cricket.example.com`. Keep the generated passwords and JWT secret private.

```sh
docker compose up -d
docker compose logs --tail=50 app
curl -fsS http://127.0.0.1:8080/api/health
```

Allow the app time to start and apply its database migrations. Compose provides Java 21, PostgreSQL 17 and Redis 7. It stores PostgreSQL data in a named volume and binds the app only to the VM's loopback address. Back up the database and keep the server's `.env` across upgrades.

For a private preview, add `-L 8080:127.0.0.1:8080` to your SSH command and open [the dashboard](http://localhost:8080) on your computer. For public access, configure an HTTPS reverse proxy on the VM that sends all paths to `127.0.0.1:8080`, preserving the host and supporting WebSocket upgrades on `/ws`. Keep database, Redis and management ports private.

For shared browser sessions, serve the frontend and API on the same origin. Preserve the `Origin`, `Cookie` and `X-Krikbuzz-Session` request headers and the `Set-Cookie` response header. Avoid logging cookies and authorization headers.

For updates, extract the new archive into the same directory and run `docker compose up -d --force-recreate app`. The archive excludes `.env`.

## Run the JAR with existing services

With Java 21, a PostgreSQL database and Redis already available, set the following environment variables in your service manager.

- `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`
- `REDIS_HOST`, `REDIS_PORT` and `REDIS_PASSWORD` if required
- `JWT_SECRET` with at least 32 random bytes, `FRONTEND_ORIGIN`, `CRICKET_DATA_API_KEY` and `GEMINI_API_KEY`
- `GMAIL_ADDRESS` and `GMAIL_APP_PASSWORD` for email verification

Run `java -jar krikbuzz.jar`. The application listens on port 8080 by default. Set `SERVER_PORT` to change it. The separate management port defaults to 9090.

If using the generated `.env` with both services on the same host, set `REDIS_HOST=127.0.0.1` in that file. Load it explicitly with

```sh
java -jar krikbuzz.jar '--spring.config.additional-location=file:./.env[.properties]'
```
