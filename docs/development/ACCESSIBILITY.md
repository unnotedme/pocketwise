# Accessibility (WCAG 2.2 AA target)

Pocketwise aims for WCAG 2.2 AA. This is a target and an engineering practice, **not a certification**: no external
audit or testing with assistive-technology users has been done yet. That belongs in the beta (phase 7).

## Automated checks (run 2026-12-20)
- `apps/web/e2e/reports-a11y.spec.ts` runs axe-core (tags `wcag2a`, `wcag2aa`, `wcag21a`, `wcag21aa`, `wcag22aa`) on
  12 signed-in screens at desktop and Pixel 7 sizes. **0 violations** after two fixes found by the first run:
  - Links inside sentences were only underlined on hover (colour-only distinction, 1.4.1). Now always underlined.
  - Calendar days outside the month were faded with 50% opacity (contrast 1.4.3). Now secondary text colour.
- Automated tools find only part of the issues. The manual checklist below covers the rest.

## Charts (reports)
- Plain SVG, no chart library. Every chart has a title, a one-sentence summary of the main point, a legend (or direct
  labels at line ends), a hover **and keyboard-focus** tooltip per month, and a **Show as table** toggle with the same
  numbers (`aria-pressed`).
- Series colours: `chartSeries` in `@pocketwise/design-tokens`, checked with the dataviz palette validator (no
  failures). Slots 2–5 are below 3:1 against the surface, which is why identity never relies on colour alone.
- Mobile reports list every number in text; bars are decorative and hidden from screen readers.

## Manual checklist (per release)
- Keyboard only: every action reachable, visible focus ring, no traps (dialogs return focus).
- Screen readers: VoiceOver (iOS, macOS) and TalkBack on sign in, quick add, pay a bill, reports.
- 200% zoom and 320 px width: no horizontal scroll except data tables.
- Reduced motion respected; no information conveyed by colour alone; touch targets ≥ 44 px (mobile `MIN_TOUCH`).
- Language stays calm and non-judgemental (no "overspent!" or red alarm styling for normal spending).

## Status
Last full manual pass: **not yet done**. Recorded results go here with date, browser/device and assistive technology.
