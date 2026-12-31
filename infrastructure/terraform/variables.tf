variable "region" {
  description = "Canadian region for data residency."
  type        = string
  default     = "ca-central-1"
}

variable "environment" {
  description = "staging or production."
  type        = string
  validation {
    condition     = contains(["staging", "production"], var.environment)
    error_message = "environment must be staging or production."
  }
}

variable "domain_name" {
  description = "Public hostname of the web app, e.g. app.pocketwise.ca. The ACM certificate must cover it."
  type        = string
}

variable "certificate_arn" {
  description = "ACM certificate (in var.region) for domain_name."
  type        = string
}

variable "api_image" {
  description = "API image URI with an immutable tag or digest (built from infrastructure/docker/api.Dockerfile)."
  type        = string
}

variable "web_image" {
  description = "Web image URI, built with POCKETWISE_API_URL=http://api.pocketwise.internal:8080."
  type        = string
}

variable "api_desired_count" {
  description = "Keep at 1 until the auth rate limiter moves to a shared store (it is per-instance today)."
  type        = number
  default     = 1
}

variable "web_desired_count" {
  type    = number
  default = 2
}

variable "db_instance_class" {
  type    = string
  default = "db.t4g.small"
}

variable "alarm_email" {
  description = "Where CloudWatch alarms are sent."
  type        = string
}

variable "plaid_client_id" {
  description = "Plaid client id (not secret). Empty = bank linking off. The secret goes in Secrets Manager as PLAID_SECRET."
  type        = string
  default     = ""
}

variable "plaid_env" {
  description = "sandbox or production."
  type        = string
  default     = "sandbox"
  validation {
    condition     = contains(["sandbox", "production"], var.plaid_env)
    error_message = "plaid_env must be sandbox or production."
  }
}
