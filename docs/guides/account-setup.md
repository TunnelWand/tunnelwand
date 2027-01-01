# Account backend setup

How to run `web/backend/`, the TunnelWand account server. Pairing and streaming
do not need it. For the API see [`architecture.md`](../architecture.md#go-backend-webbackend).

## Prerequisites

- Go 1.26+
- Docker with `docker compose` v2, or any Postgres 14+

## Quick start

```bash
cd web/backend
cp .env.example .env
docker compose up -d postgres      # localhost:5433
go run ./cmd                       # applies migrations, listens on :8188
```

If port 5433 or 8188 is taken, change the published port in a
`docker-compose.override.yml` and `DATABASE_URL`, or `PORT`.

The desktop app finds the backend through `VITE_BACKEND_URL`
(`desktop/tunnelwand-desktop/.env`, default `http://localhost:8188`).
`desktop/tunnelwand-desktop/dev-with-backend.sh` starts Postgres, the backend and
the frontend together.

## Email in development

With `SMTP_HOST` empty, accounts work but no mail is sent and password reset
answers 503. To read the mail locally:

```bash
docker compose --profile local up -d mailpit   # inbox on http://localhost:8025
# in .env
SMTP_HOST=localhost
SMTP_PORT=1025
```

## Google sign-in

Optional, and the only social provider. A platform whose client is not set
answers `503 Google sign-in is not configured on this server`; email and password
keep working. The server needs outbound HTTPS to `oauth2.googleapis.com` and
`www.googleapis.com`.

All client IDs are configured on the server, which hands the right one to each
app. Neither app has a client ID or secret built into it.

| Server variable | From the client | Used by |
|---|---|---|
| `GOOGLE_WEB_CLIENT_ID` | Web application | Android: audience of its ID tokens |
| `GOOGLE_DESKTOP_CLIENT_ID` | Desktop app | Desktop |
| `GOOGLE_DESKTOP_CLIENT_SECRET` | Desktop app | The server only, to redeem the desktop's codes. Set both or neither |

The Android clients below are registered with Google but configured nowhere.

### 1. Project and consent screen

In the [Google Cloud console](https://console.cloud.google.com/), create one
project for all the clients. Under **Google Auth Platform**:

1. **Branding:** app name, support email, home page, privacy policy
   (`https://tunnelwand.com/privacy`) and terms links.
2. **Audience:** *External*. While the status is *Testing*, only the listed test
   users can sign in; publish the app before releasing.
3. **Data access:** only `openid` and `email`, neither of which is a sensitive
   scope.

### 2. Web client

**Clients → Create client → Web application.** Leave the JavaScript origins and
redirect URIs empty. Copy the client ID to `GOOGLE_WEB_CLIENT_ID`. Its secret is
not used.

### 3. Android clients

**Create client → Android**, package name `com.tunnelwand`, one client **for each
signing certificate** (a client holds a single SHA-1). Without a matching client
Google sign-in fails on the device, even though the server is set up correctly.

| Certificate | Signs | Where to find its SHA-1 |
|---|---|---|
| Debug keystore, one per developer machine and CI runner | `assembleDebug` builds | `keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android` |
| Upload key | Release builds installed directly, before Play re-signs them | `keytool -list -v -keystore <upload.jks> -alias <alias>` |
| **Play App Signing key** | **Everything installed from Google Play**, including testing tracks | Play Console → *Test and release → App integrity → App signing* → *App signing key certificate* |
| Internal app sharing key, only if used | Internal app sharing links | Play Console → *Internal app sharing* |

`cd mobile/android/tunnelwand-stream && ./gradlew :app:signingReport` prints the
SHA-1 of the locally configured keys. There is no release signing config yet, and
the Play App Signing certificate exists only after the first upload to Play.

Android accounts are switched off (`ACCOUNTS_ENABLED = false`), so this has no
visible effect in the app yet; see [`android.md`](../reference/android.md).

### 4. Desktop client

**Create client → Desktop app.** Put its ID and secret in the server's
`GOOGLE_DESKTOP_CLIENT_ID` and `GOOGLE_DESKTOP_CLIENT_SECRET`. No redirect URI
is registered: Google allows any `http://127.0.0.1:<port>` for this client type,
and the app picks a free port each time. Do not put the secret in the desktop
app's `.env`.

### Checking it

Restart the server, start the desktop app, and use **Settings → Account → Continue
with Google**. If the server logs `Google rejected GOOGLE_DESKTOP_CLIENT_ID or
GOOGLE_DESKTOP_CLIENT_SECRET`, the two do not belong together.

## Production

Set `APP_ENV=production`. The server then refuses to start without:

| Variable | Value |
|---|---|
| `DATABASE_URL` | Postgres URL, with TLS if it is remote. (Or the `POSTGRES_*` variables with a non-default password and `POSTGRES_SSL_MODE`) |
| `PASETO_SYMMETRIC_KEY` | `openssl rand -hex 32`. Use a key made for this service only |
| `TRUSTED_PROXIES` | Your reverse proxy's IPs/CIDRs, or `none` |
| `SMTP_HOST`, `SMTP_FROM` | Your mail provider (plus `SMTP_USERNAME`/`SMTP_PASSWORD`) |
| `APP_URL` | The public `https://` address of this server |

Terminate TLS in a reverse proxy; the server speaks plain HTTP. Changing
`PASETO_SYMMETRIC_KEY` voids outstanding access tokens; clients get new ones with
their refresh token.

## Migrations

SQL files in `web/backend/internal/database/migrations/` are embedded in the
binary and applied at startup. To run them separately, set `AUTO_MIGRATE=false`
and use `go run ./cmd migrate`.

## Beta waiting list

The website's sign-up form posts to `/api/v1/beta/signups`, which stores into
`beta_signups` (see [architecture](../architecture.md#beta-waiting-list)).

### Deploying it

Deploy the server before the website, so the form never posts to a route that
is not there (if it does, visitors get the email fallback).

1. **Server and migration.** From a checkout with `web/backend/.env.production`,
   run `web/backend/deploy.sh`. `0004_beta_signups.sql` is applied as the new
   revision starts (`AUTO_MIGRATE` is unset, so true). It only adds a table. To
   apply it by hand first:

   ```bash
   cd web/backend
   (set -a; . ./.env.production; set +a; GOWORK=off go run ./cmd migrate)
   ```

2. **Check**, without adding anyone. Expect `204` with
   `Access-Control-Allow-Origin: https://tunnelwand.com`:

   ```bash
   curl -i -X OPTIONS https://api.tunnelwand.com/api/v1/beta/signups \
     -H 'Origin: https://tunnelwand.com' -H 'Access-Control-Request-Method: POST'
   ```

3. **Website.** `cd web/tunnelwand.com && npm install && npm run deploy`. This
   publishes everything in `frontend/`.

Only `https://tunnelwand.com` may post by default. If the site is also served
on `www.tunnelwand.com` without a redirect, visitors there get the email
fallback: redirect `www` to the apex in Cloudflare, or add
`WAITLIST_ALLOWED_ORIGINS = "https://tunnelwand.com,https://www.tunnelwand.com"`
to `local.env` in `terraform/main.tf`.

### Reading and deleting

There is no endpoint for this; use the database's SQL console or
`psql "$DATABASE_URL"`.

```sql
-- The list, oldest first.
SELECT email, computer, phone, model, created_at, updated_at
FROM beta_signups ORDER BY created_at;

-- Someone asked to be removed.
DELETE FROM beta_signups WHERE email = lower('person@example.com');
```

## Upgrading from the Bitspinor-backed version

- Accounts lived in Bitspinor and are not copied over. People sign up again.
- The first start drops the old `identity_app_configs` table.
- In `.env`, point `DATABASE_URL` at your own Postgres (older setups created the
  database inside Bitspinor's), replace `PASETO_SYMMETRIC_KEY` (it was shared with
  Bitspinor), check `APP_URL` and the `SMTP_*` values, and delete the
  `BITSPINOR_*`, `REDIS_*` and `PASETO_TOKEN_DURATION` lines.
- `web/backend/go.work`, `go.work.sum` and `.bitspinor-provisioned` are leftover
  local files. Delete them.

## Upgrading to Google sign-in

Migration `0003_google_sign_in.sql` makes `password_hash` optional and adds the
Google columns. It runs at startup like the others. An older server binary cannot
sign in accounts that were made with Google.

## Backup and restore

```bash
bash scripts/tw-backup.sh                     # backups/tunnelwand-backup-<ts>.tar.gz
bash scripts/tw-restore.sh <bundle.tar.gz>    # replaces the tunnelwand database
```

Both default to the compose container (`PG_CONTAINER=tunnelwand-db`,
`PG_SUPERUSER=tunnelwand`). Bundles contain emails and password hashes.

## Tests

```bash
cd web/backend
docker run -d --rm --name tw-test-pg -e POSTGRES_PASSWORD=test \
  -p 127.0.0.1:55432:5432 postgres:16-alpine
TEST_DATABASE_URL='postgres://postgres:test@127.0.0.1:55432/postgres?sslmode=disable' \
  GOWORK=off go test -race ./...
docker stop tw-test-pg
```

Without `TEST_DATABASE_URL` the database tests are skipped.
