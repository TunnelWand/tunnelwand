# TunnelWand — Web

The `web/` tree holds two unrelated web projects:

## Layout

```
web/
├── backend/                # Go backend (Hertz + GORM + PASETO auth)
│   ├── cmd/main.go         # service entry point
│   ├── internal/           # router, auth feature, config, migrations, mail
│   ├── docker-compose.yml  # local dev infra
│   ├── Dockerfile, deploy.sh, terraform/  # Cloud Run deployment
│   └── go.mod / go.sum
└── tunnelwand.com/
    ├── frontend/           # marketing site (static HTML/JS/CSS)
    ├── cloudflare.config.ts  # Cloudflare Workers static assets
    ├── package.json        # `npm run deploy`
    └── SPEC.md
```

## `web/backend/`

The production-grade Go backend for the TunnelWand SaaS layer (accounts, sessions, email verification, password reset) and the website's beta waiting list. Separate from the Tauri desktop server (`desktop/tunnelwand-desktop/`) which is the local-network media host.

- Framework: Hertz (CloudWeGo HTTP server)
- Database: Postgres (pgx, embedded SQL migrations)
- Auth: its own accounts, PASETO v4 access tokens, argon2id passwords, optional Google sign-in
- Entry: `web/backend/cmd/main.go`
- Router: `web/backend/internal/app/router.go`
- Auth feature: `web/backend/internal/app/features/auth/`, in Clean Architecture layers (`domain/`, `usecase/`, `adapter/`), wired in `web/backend/internal/app/auth.go`. See [Layering](../docs/architecture.md#layering).

Run locally:
```bash
cd web/backend
cp .env.example .env
docker compose up -d postgres
go run ./cmd
```

The server listens on port 8188 (`PORT`).

Deploy to Cloud Run: put `DATABASE_URL` and `SMTP_PASSWORD` (and, for Google sign-in, the `GOOGLE_*` values) in `web/backend/.env.production`, then run
`web/backend/deploy.sh` (needs `gcloud` and Terraform). Resources are defined in `web/backend/terraform/`;
the state file is local and not committed. For the beta waiting list (deploy order, reading the list), see
[account setup](../docs/guides/account-setup.md#beta-waiting-list).

## `web/tunnelwand.com/`

The public-facing marketing site at `tunnelwand.com`.

- `frontend/` — static beta site: `index.html` + `home.css` + `script.js` (home), `style.css` (legal pages)
- `SPEC.md` — website spec (pages, copy, OS detection, release asset contract, `releases.json` schema)

Serve locally (any static server works):
```bash
cd web/tunnelwand.com/frontend
python3 -m http.server 8080
# or
npx serve .
```

Deploy:
```bash
cd web/tunnelwand.com
npm install && npm run deploy
```

## Relationship to the main product

These are **separate from the v1.0 app product** (which is `desktop/tunnelwand-desktop/` + `mobile/android/tunnelwand-stream/`). The Go backend is the SaaS / account layer; the marketing site is the public landing page. They evolve on their own cadence and aren't part of the v1.0 scope tracked in `ROADMAP.md`.
