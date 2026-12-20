# syntax=docker/dockerfile:1.7
FROM node:22-alpine AS base
RUN corepack enable
WORKDIR /repo

# ---- deps ----
FROM base AS deps
COPY pnpm-lock.yaml pnpm-workspace.yaml package.json .npmrc ./
COPY apps/web/package.json apps/web/
COPY packages/types/package.json packages/types/
COPY packages/validation/package.json packages/validation/
COPY packages/design-tokens/package.json packages/design-tokens/
COPY packages/api-client/package.json packages/api-client/
RUN --mount=type=cache,target=/root/.local/share/pnpm/store \
    pnpm install --frozen-lockfile --filter @pocketwise/web...

# ---- build ----
FROM deps AS build
# Rewrites are resolved at build time, so the API origin is a build argument.
ARG POCKETWISE_API_URL=http://api:8080
ENV POCKETWISE_API_URL=$POCKETWISE_API_URL NEXT_TELEMETRY_DISABLED=1
COPY tsconfig.base.json ./
COPY packages packages
COPY apps/web apps/web
RUN pnpm --filter @pocketwise/web build

# ---- run ----
FROM node:22-alpine
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1 PORT=3000 HOSTNAME=0.0.0.0
WORKDIR /app
RUN addgroup -S pocketwise && adduser -S pocketwise -G pocketwise
COPY --from=build --chown=pocketwise:pocketwise /repo/apps/web/.next/standalone ./
COPY --from=build --chown=pocketwise:pocketwise /repo/apps/web/.next/static ./apps/web/.next/static
USER pocketwise
EXPOSE 3000
CMD ["node", "apps/web/server.js"]
