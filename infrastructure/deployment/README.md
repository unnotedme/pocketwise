# Deployment (target architecture — not provisioned yet)

Planned for roadmap phase 7. Nothing here is deployed today.

- **Region:** Canadian data residency (e.g. AWS `ca-central-1` or GCP `northamerica-northeast1`).
- **Database:** managed PostgreSQL 17, encryption at rest, automated backups + point-in-time recovery, private network only.
- **API:** container from `infrastructure/docker/api.Dockerfile`, ≥2 instances once the rate limiter moves to a shared store.
- **Web:** container from `infrastructure/docker/web.Dockerfile` (Next.js standalone), or a managed Next.js host in a Canadian region.
- **TLS:** terminated at the load balancer; HSTS enabled by the API.
- **Secrets:** managed secret store (never env files on disk). Required: `POCKETWISE_JWT_SECRET`, `POCKETWISE_DB_*`, `POCKETWISE_AUDIT_IP_SALT`, email provider credentials.
- **Keys:** provider-token encryption keys from a managed KMS (phase 4).
- **Monitoring:** Sentry (`SENTRY_DSN`), uptime checks on `/actuator/health/readiness`.
- **Proxy trust:** the API honours `X-Forwarded-*` headers (`server.forward-headers-strategy=framework`); it must only be reachable through the load balancer / web proxy so these headers cannot be spoofed.
