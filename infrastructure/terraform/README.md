# Terraform: AWS, ca-central-1

**Status: written, not yet validated or applied.** Terraform isn't installed in the environment where this was
written, so `terraform validate` and `plan` have not been run. Treat the first `plan` against a staging account as a
review step.

## What it creates
- VPC with public subnets (load balancer, NAT) and private subnets (web, API, database) across 2 AZs.
- Application Load Balancer (HTTP→HTTPS redirect, TLS 1.3 policy) with AWS WAF (managed common rules, per-IP rate limit).
- ECS Fargate (ARM64): `web` (public via the ALB) and `api` (private; reached by web at `api.pocketwise.internal:8080`
  through Service Connect). The API is never directly reachable from the internet.
- RDS PostgreSQL 17: private, encrypted with a customer-managed KMS key, forced TLS, 14-day backups, deletion
  protection, Multi-AZ in production, master password managed by Secrets Manager.
- Secrets Manager entries for each API secret (created empty; values are set out of band).
- CloudWatch log groups (30 days, KMS), alarms (5xx, DB CPU) to an SNS email topic.

## First deploy
1. Create an S3 state bucket with versioning and a DynamoDB lock table, then `terraform init -backend-config=...`.
2. Request an ACM certificate in ca-central-1 for your domain.
3. Build and push images (`infrastructure/docker/*.Dockerfile`); build web with
   `--build-arg POCKETWISE_API_URL=http://api.pocketwise.internal:8080`.
4. `terraform apply -var environment=staging -var domain_name=... -var certificate_arn=... -var api_image=... -var web_image=... -var alarm_email=...`
5. Fill every secret listed in the `secrets_to_fill` output (JWT secret, audit salt, Resend key, ...).
6. Point DNS at `load_balancer_dns`.

## Deliberate limits
- **API desired count is 1** until the auth rate limiter moves to a shared store.
- **Bank linking is off** until you set `plaid_client_id` (and `plaid_env=production` for real banks) and fill `PLAID_SECRET`.
  Bank tokens are encrypted with the stack's KMS key.
- One NAT gateway (cost); use one per AZ in production.
