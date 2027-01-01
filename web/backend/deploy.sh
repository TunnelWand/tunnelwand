#!/usr/bin/env bash
# Deploys the backend to Cloud Run. Resources are in terraform/. Secrets come from
# .env.production (DATABASE_URL, SMTP_PASSWORD and, optionally, GOOGLE_*).
set -euo pipefail
cd "$(dirname "$0")"

P=tunnelwand
R=asia-southeast1
IMAGE="$R-docker.pkg.dev/$P/backend/api:$(date +%Y%m%d-%H%M%S)"

set -a; . ./.env.production; set +a
: "${DATABASE_URL:?missing in .env.production}" "${SMTP_PASSWORD:?missing in .env.production}"

export GOOGLE_OAUTH_ACCESS_TOKEN="$(gcloud auth print-access-token)"
export TF_VAR_project=$P TF_VAR_region=$R TF_VAR_image="$IMAGE"
export TF_VAR_google_web_client_id="${GOOGLE_WEB_CLIENT_ID:-}"
export TF_VAR_google_desktop_client_id="${GOOGLE_DESKTOP_CLIENT_ID:-}"

# Stores a secret value, keeping one version so the free allowance is not used up.
put() {
  if [ "$(gcloud secrets versions access latest --secret="$1" --project $P 2>/dev/null)" != "$2" ]; then
    printf %s "$2" | gcloud secrets versions add "$1" --project $P --data-file=-
    for v in $(gcloud secrets versions list "$1" --project $P --filter='state!=DESTROYED' --sort-by=~createTime --format='value(name)' | tail -n +2); do
      gcloud secrets versions destroy "$v" --secret="$1" --project $P --quiet
    done
  fi
}

# The secrets need values, and the build needs its role, before the service exists.
terraform -chdir=terraform init -input=false
terraform -chdir=terraform apply -input=false \
  -target=google_artifact_registry_repository.backend \
  -target=google_project_iam_member.build \
  -target=google_secret_manager_secret.this

put database-url "$DATABASE_URL"
put smtp-password "$SMTP_PASSWORD"
if [ -n "${GOOGLE_DESKTOP_CLIENT_SECRET:-}" ]; then put google-client-secret "$GOOGLE_DESKTOP_CLIENT_SECRET"; fi
# The token signing key is made once and never written to disk.
gcloud secrets versions access latest --secret=paseto-key --project $P >/dev/null 2>&1 ||
  put paseto-key "$(openssl rand -hex 32)"

gcloud builds submit --project $P --tag "$IMAGE" .
terraform -chdir=terraform apply -input=false
