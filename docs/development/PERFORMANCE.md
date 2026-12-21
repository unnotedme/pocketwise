# Performance

## Measured (local, 2026-12-20; Apple Silicon laptop, Postgres in Docker, ~80 transactions)
Median of 6 requests via curl to the dev API:

| Endpoint | Median |
| --- | --- |
| `GET /reports?months=12` | 4 ms |
| `GET /dashboard` | 11 ms |
| `GET /transactions?page=0&size=30` | 5 ms |
| `GET /calendar` (one month) | 6 ms |

This is a small data set on one machine; it shows there are no pathological queries, not production capacity.
Load testing with realistic volumes (years of transactions, many households) is a phase 7 task.

## Design choices that keep it fast
- Reports use a fixed number of grouped SQL queries (no per-row or per-month queries) on the
  `transactions_owner_date_idx` and `transactions_household_date_idx` indexes.
- Charts are plain SVG (no chart library in the bundle).
- Lists paginate (30 per page on mobile); TanStack Query caches with targeted invalidation.
