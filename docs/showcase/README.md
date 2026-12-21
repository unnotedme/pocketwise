# Showcase site

A one-page product site: what Pocketwise is, why it helps, real screenshots, and an honest project status.
Live at https://unnotedme.github.io/pocketwise/ (deployed by `.github/workflows/showcase.yml` on every push to
`develop` that touches this folder). Locally, open `index.html` directly in a browser; it needs no build step.

Screenshots (`screens/*.jpg`) come from the running local development build signed in as a throwaway test user
with **sample data** (the person "Jordan" and all amounts are made up). Regenerate them with
`scripts/showcase-screenshots.cjs` (Playwright), then convert to JPEG (`sips -s format jpeg -s formatOptions 78`).
The script hides the Next.js dev badge and the test account's email.

Numbers on the page (test counts, phases) were taken from the verification run recorded in `PROJECT_STATUS.md`
on 2026-12-21; update them together.
