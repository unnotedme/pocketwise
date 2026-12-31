# Beta program

**Status: planned, not started.** Nothing is deployed yet; the gates below decide when it can start.

## Goal
Learn whether Pocketwise helps people answer "what can I safely spend?" and stay on top of bills, with real data, in a
small group we can support personally, without putting anyone's money or information at risk.

## Shape
- **Who:** 20–50 invited people in Canada, including at least 5 two-person households and people who use a screen
  reader or larger text. CAD only.
- **Where:** the staging environment (`infrastructure/terraform`, `environment=staging`), web plus TestFlight (iOS) and
  internal testing (Android) builds.
- **How long:** 6 weeks, with a check-in at weeks 2 and 4.
- **Bank linking:** off for the beta (manual accounts only) until the KMS cipher is verified on staging and Plaid production access is approved.
- **Cost to testers:** free. Data can be exported or deleted at any time from Settings.

## Gates before inviting anyone
- [ ] Privacy policy and terms reviewed by a Canadian privacy lawyer; privacy officer named (see PIPEDA review).
- [ ] Terraform applied to staging; all secrets filled; backups restored once as a drill.
- [ ] Email sending domain verified (Resend), with SPF/DKIM/DMARC.
- [ ] Google and Apple sign-in client IDs created for the staging domain (optional; email sign-in works without).
- [ ] Manual accessibility pass: VoiceOver and TalkBack on sign-in, quick add, pay a bill, reports.
- [ ] Security review findings 2–4 scheduled; penetration test booked before any public launch.
- [ ] Support inbox and a way to report problems in the app (link in Settings).

## What we'll measure (privacy-respecting)
Only counts, never amounts or descriptions: weekly active people, quick adds per week, bills marked paid on time,
reminder opt-in rate, and the share of people who come back in week 4. Plus interviews.

## Exit criteria
- No open high-severity security or privacy issue.
- Most testers say "available to spend" matched their own sense of their money.
- People who used reminders paid fewer bills late (self-reported).
- A list of the top 5 changes for general availability.

## Feedback
Each tester gets a short welcome email (what Pocketwise is and isn't, how to export or delete data, how to reach us),
a 10-minute survey at week 2 and week 6, and an optional 30-minute call.
