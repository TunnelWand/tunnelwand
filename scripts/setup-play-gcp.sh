#!/usr/bin/env bash
# Google Cloud side of .github/workflows/android-release.yml: lets that one
# workflow upload to Google Play without a service account key, using Workload
# Identity Federation. Safe to run again. See docs/release/play-internal-testing.md.
#
#   scripts/setup-play-gcp.sh              # apply
#   DRY_RUN=1 scripts/setup-play-gcp.sh    # print the changes, call nothing
#
# It creates no service account key and grants no project roles. Override the
# defaults below through the environment, e.g. REPO after renaming the repository.
set -euo pipefail

PROJECT_ID=${PROJECT_ID:-tunnelwand}
REPO=${REPO:-TunnelWand/tunnelwand}
WORKFLOW=${WORKFLOW:-.github/workflows/android-release.yml}
POOL=${POOL:-play-release}
PROVIDER=${PROVIDER:-github-android}
SA_NAME=${SA_NAME:-play-publisher}
DRY_RUN=${DRY_RUN:-}

SA_EMAIL="$SA_NAME@$PROJECT_ID.iam.gserviceaccount.com"

# A change: printed instead of run in a dry run.
run() {
    if [[ -n $DRY_RUN ]]; then
        printf 'would run:'
        printf ' %q' "$@"
        printf '\n'
    else
        "$@"
    fi
}

# A lookup: in a dry run nothing is called and everything counts as missing.
lookup() {
    [[ -z $DRY_RUN ]] && "$@" 2>/dev/null
}

run gcloud services enable \
    androidpublisher.googleapis.com \
    iam.googleapis.com \
    iamcredentials.googleapis.com \
    sts.googleapis.com \
    --project="$PROJECT_ID"

if [[ -n $DRY_RUN ]]; then
    PROJECT_NUMBER='PROJECT_NUMBER'
else
    PROJECT_NUMBER=$(gcloud projects describe "$PROJECT_ID" --format='value(projectNumber)')
fi

if ! lookup gcloud iam service-accounts describe "$SA_EMAIL" --project="$PROJECT_ID" >/dev/null; then
    run gcloud iam service-accounts create "$SA_NAME" \
        --project="$PROJECT_ID" \
        --display-name="Google Play publisher (GitHub Actions)"
fi

# Deleted pools and providers stay for 30 days and keep their names.
pool_args=(--project="$PROJECT_ID" --location=global)
state=$(lookup gcloud iam workload-identity-pools describe "$POOL" "${pool_args[@]}" --format='value(state)' || true)
case $state in
    '') run gcloud iam workload-identity-pools create "$POOL" "${pool_args[@]}" \
            --display-name="Play release" ;;
    DELETED) run gcloud iam workload-identity-pools undelete "$POOL" "${pool_args[@]}" ;;
esac

provider_args=("${pool_args[@]}" --workload-identity-pool="$POOL")
provider_settings=(
    --issuer-uri="https://token.actions.githubusercontent.com"
    --attribute-mapping="google.subject=assertion.sub,attribute.repository=assertion.repository"
    --attribute-condition="assertion.repository == '$REPO' && assertion.workflow_ref.startsWith('$REPO/$WORKFLOW@')"
)
state=$(lookup gcloud iam workload-identity-pools providers describe "$PROVIDER" "${provider_args[@]}" --format='value(state)' || true)
if [[ $state == DELETED ]]; then
    run gcloud iam workload-identity-pools providers undelete "$PROVIDER" "${provider_args[@]}"
fi
if [[ -z $state ]]; then
    run gcloud iam workload-identity-pools providers create-oidc "$PROVIDER" \
        "${provider_args[@]}" "${provider_settings[@]}"
else
    run gcloud iam workload-identity-pools providers update-oidc "$PROVIDER" \
        "${provider_args[@]}" "${provider_settings[@]}"
fi

# The only grant: this repository may act as the publisher account. A new
# service account can take a few seconds to become visible to IAM.
bind=(gcloud iam service-accounts add-iam-policy-binding "$SA_EMAIL"
    --project="$PROJECT_ID"
    --role=roles/iam.workloadIdentityUser
    --member="principalSet://iam.googleapis.com/projects/$PROJECT_NUMBER/locations/global/workloadIdentityPools/$POOL/attribute.repository/$REPO")
for attempt in 1 2 3 4 5 6; do
    if run "${bind[@]}" >/dev/null 2>&1 && [[ -z $DRY_RUN ]]; then
        break
    fi
    if [[ -n $DRY_RUN ]]; then
        run "${bind[@]}"
        break
    fi
    if [[ $attempt == 6 ]]; then
        "${bind[@]}" >/dev/null
    fi
    sleep 10
done

provider_name="projects/$PROJECT_NUMBER/locations/global/workloadIdentityPools/$POOL/providers/$PROVIDER"
cat <<EOF

Google Cloud is set up. Now:

1. Set the repository variables (neither is a secret):
   gh variable set GCP_WORKLOAD_IDENTITY_PROVIDER --repo $REPO --body '$provider_name'
   gh variable set PLAY_SERVICE_ACCOUNT --repo $REPO --body '$SA_EMAIL'

2. In Play Console > Users and permissions, invite $SA_EMAIL
   with access to com.tunnelwand only, limited to testing tracks.
EOF
