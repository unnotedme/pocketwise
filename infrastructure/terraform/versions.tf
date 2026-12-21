terraform {
  required_version = ">= 1.9"
  required_providers {
    aws = { source = "hashicorp/aws", version = "~> 6.0" }
  }
  # Remote state with locking. Create the bucket first (see README); never commit state.
  backend "s3" {}
}

provider "aws" {
  region = var.region
  default_tags {
    tags = { Project = "pocketwise", Environment = var.environment, ManagedBy = "terraform" }
  }
}
