variable "project" {
  type    = string
  default = "tunnelwand"
}

variable "region" {
  type    = string
  default = "asia-southeast1"
}

variable "api_domain" {
  type    = string
  default = "api.tunnelwand.com"
}

variable "map_domain" {
  type    = bool
  default = true
}

variable "image" {
  type        = string
  description = "Image to run; deploy.sh sets it."
}

variable "google_web_client_id" {
  type    = string
  default = ""
}

variable "google_desktop_client_id" {
  type    = string
  default = ""
}
