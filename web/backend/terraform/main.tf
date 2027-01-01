# The backend's Google Cloud resources. Secret VALUES are not managed here, so
# they never land in the state file; deploy.sh adds them with gcloud.

terraform {
  required_version = ">= 1.7"
  required_providers {
    google = {
      source  = "hashicorp/google"
      version = "~> 7.0"
    }
  }
}

provider "google" {
  project = var.project
  region  = var.region
}

data "google_project" "this" {}

locals {
  runtime_sa = "serviceAccount:${data.google_project.this.number}-compute@developer.gserviceaccount.com"

  # environment variable => secret name
  secrets = merge(
    {
      DATABASE_URL         = "database-url"
      SMTP_PASSWORD        = "smtp-password"
      PASETO_SYMMETRIC_KEY = "paseto-key"
    },
    var.google_desktop_client_id == "" ? {} : { GOOGLE_DESKTOP_CLIENT_SECRET = "google-client-secret" },
  )

  env = {
    APP_ENV = "production"
    APP_URL = "https://${var.api_domain}"
    # Google's front end, the only proxy in front of Cloud Run.
    TRUSTED_PROXIES          = "169.254.0.0/16"
    SMTP_HOST                = "smtp.resend.com"
    SMTP_PORT                = "587"
    SMTP_USERNAME            = "resend"
    SMTP_FROM                = "TunnelWand <noreply@mail.tunnelwand.com>"
    CORS_ALLOWED_ORIGINS     = "tauri://localhost,http://tauri.localhost"
    GOOGLE_WEB_CLIENT_ID     = var.google_web_client_id
    GOOGLE_DESKTOP_CLIENT_ID = var.google_desktop_client_id
  }
}

resource "google_project_service" "this" {
  for_each = toset([
    "artifactregistry.googleapis.com",
    "cloudbuild.googleapis.com",
    "run.googleapis.com",
    "secretmanager.googleapis.com",
  ])
  service            = each.key
  disable_on_destroy = false
}

# Created before Terraform was added.
import {
  to = google_artifact_registry_repository.backend
  id = "projects/${var.project}/locations/${var.region}/repositories/backend"
}

resource "google_artifact_registry_repository" "backend" {
  repository_id = "backend"
  location      = var.region
  format        = "DOCKER"
  depends_on    = [google_project_service.this]

  # Keeps storage inside the free allowance.
  cleanup_policies {
    id     = "keep-newest"
    action = "KEEP"
    most_recent_versions {
      keep_count = 2
    }
  }
  cleanup_policies {
    id     = "delete-rest"
    action = "DELETE"
    condition {
      tag_state = "ANY"
    }
  }
}

# New projects build as the compute service account, which starts without this.
resource "google_project_iam_member" "build" {
  project = var.project
  role    = "roles/cloudbuild.builds.builder"
  member  = local.runtime_sa
}

resource "google_secret_manager_secret" "this" {
  for_each  = local.secrets
  secret_id = each.value
  replication {
    auto {}
  }
  depends_on = [google_project_service.this]
}

resource "google_secret_manager_secret_iam_member" "runtime" {
  for_each  = google_secret_manager_secret.this
  secret_id = each.value.id
  role      = "roles/secretmanager.secretAccessor"
  member    = local.runtime_sa
}

resource "google_cloud_run_v2_service" "api" {
  name       = "api"
  location   = var.region
  depends_on = [google_secret_manager_secret_iam_member.runtime]

  template {
    scaling {
      min_instance_count = 0
      max_instance_count = 1 # rate limits are kept in memory; also caps the bill
    }
    containers {
      image = var.image
      ports {
        container_port = 8188
      }
      resources {
        limits   = { cpu = "1", memory = "512Mi" }
        cpu_idle = false # email is sent after the response
      }
      dynamic "env" {
        for_each = local.env
        content {
          name  = env.key
          value = env.value
        }
      }
      dynamic "env" {
        for_each = local.secrets
        content {
          name = env.key
          value_source {
            secret_key_ref {
              secret  = google_secret_manager_secret.this[env.key].secret_id
              version = "latest"
            }
          }
        }
      }
    }
  }
}

resource "google_cloud_run_v2_service_iam_member" "public" {
  name     = google_cloud_run_v2_service.api.name
  location = var.region
  role     = "roles/run.invoker"
  member   = "allUsers"
}

# Needs tunnelwand.com verified for your Google account first.
resource "google_cloud_run_domain_mapping" "api" {
  count    = var.map_domain ? 1 : 0
  name     = var.api_domain
  location = var.region
  metadata {
    namespace = var.project
  }
  spec {
    route_name = google_cloud_run_v2_service.api.name
  }
}

output "url" {
  value = google_cloud_run_v2_service.api.uri
}

output "dns_records" {
  description = "Add these in Cloudflare (DNS only, not proxied)."
  value       = one(google_cloud_run_domain_mapping.api[*].status[0].resource_records)
}
