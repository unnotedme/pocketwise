# Database

The schema is owned by **Flyway**: migrations live in
`apps/api/src/main/resources/db/migration` and run automatically when the API starts.

Local database: `docker compose up -d postgres` → `localhost:5433` (5433 avoids clashing with
a locally installed Postgres on 5432).

```bash
psql "postgresql://pocketwise:pocketwise-dev@localhost:5433/pocketwise"
```

Reset local data: `docker compose down -v` (deletes the `pgdata` volume).
