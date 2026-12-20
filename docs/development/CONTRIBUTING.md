# Contributing

## Branches
`main` (releasable) ← `develop` (integration) ← `feature/<area>` (e.g. `feature/transactions`).
Open PRs into `develop`; squash-merge with a Conventional Commit title.

## Commits
Conventional Commits: `feat(api): add bill occurrence generation`, `fix(web): …`,
`test(api): …`, `docs: …`, `chore(ci): …`.

## Definition of done
- [ ] Migrations added (never edit an applied migration).
- [ ] Backend unit + integration tests for every financial rule and authorization path.
- [ ] Frontend tests for forms/flows; accessibility checked (labels, focus, contrast).
- [ ] `pnpm lint && pnpm typecheck && pnpm test` and `./mvnw verify` pass locally.
- [ ] Docs and `PROJECT_STATUS.md` updated.
- [ ] No placeholders presented as working features.

## Rules that are never negotiable
- Money: `BigDecimal` (Java) / string or integer cents (TS). Never `double`/`number` math on money.
- Authorization lives on the server. Hidden buttons are not security.
- Never log passwords, tokens, account numbers, or full emails.
- Entities never leave the service layer; controllers return DTOs.
- External providers only behind interfaces; dev adapters must be visibly labelled.
- Use the user's timezone for anything "today"-relative.

## Dependency rules
- Expo decides the React and React Native versions (`npx expo install`). The web app pins `react`/`react-dom` to
  the **same exact version** so the hoisted workspace has a single React copy. Two copies break hooks and
  Testing Library.

## Code style
- Java: standard Spring conventions, constructor injection, `final` fields, records for DTOs.
- TypeScript: `strict`, no `any`, ESLint + Prettier.
- Copy: plain language, no jargon, never judgmental ("You've spent 80% of this budget").

## Local setup
See the root `README.md`.
