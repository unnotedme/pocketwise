# Reminders and notifications (Phase 5)

Pocketwise reminds people about bills coming up, bills still open after their due date, paydays, budgets that are
getting close or went over, and bank connections that need them. Every reminder appears in the app; email, phone
push and browser push are optional channels the user controls per reminder type.

## How it works

```
ReminderGenerator (every 15 min; each user at most every 3 h, in their own timezone)
   └─ NotificationService.notify(user, draft)          one row per (user, idempotency key)
         ├─ notifications            ← the in-app list
         └─ notification_deliveries  ← one per enabled external channel the user can receive on
DeliveryWorker (every 30 s)
   └─ claims due deliveries (FOR UPDATE SKIP LOCKED + 5-minute lease) → EmailChannel / FcmChannel / WebPushChannel
```

- **Idempotent.** Keys such as `bill-due:<occurrence id>`, `payday:<occurrence id>` and
  `budget-over:<budget id>:<yyyy-mm>` are unique per user, so overlapping runs, restarts or several API instances
  never notify twice. A delivery is unique per notification and channel.
- **Timezone-aware.** "Today", "tomorrow" and due dates come from the user's timezone; amounts use their locale.
- **Quiet hours** (default 22:00–07:00 local, can be turned off) delay email and push until they end. The in-app list
  is never delayed.
- **Retries.** A failed send is retried after 1 min, 5 min, 30 min and 2 h; after 5 attempts it's marked `FAILED`.
  A push service answering 404/410 (or FCM `UNREGISTERED`) means the browser or app is gone: the subscription is
  deleted and the delivery skipped.
- **Tone.** Messages are factual and calm: "Water is still open … if you've already paid it, mark it paid", never
  "overdue!" or anything that shames.

| Type | Default channels |
| --- | --- |
| Bills coming up (lead time 0–14 days, default 3) | in-app, email, phone, browser |
| Bills still open after their due date (last 7 days, not autopay) | in-app, email, phone, browser |
| Payday expected | in-app, phone, browser |
| Budget getting close | in-app |
| Budget went over | in-app, phone, browser |
| A bank connection needs you | in-app, email |
| Household invitations | in-app, phone, browser (type reserved; not generated yet) |

Email goes only to confirmed addresses. Push goes only to devices/browsers the user registered.

## Configuration

| Variable | Purpose |
| --- | --- |
| `POCKETWISE_NOTIFICATIONS_SCHEDULER` | `true` (default) runs the generator and delivery worker |
| `POCKETWISE_EMAIL_PROVIDER` | `smtp` (default; Mailpit locally) or `resend` |
| `RESEND_API_KEY` | Resend API key when the provider is `resend` (the sending domain must be verified in Resend) |
| `FCM_SERVICE_ACCOUNT_JSON` | The Firebase service-account JSON itself, from a secret manager. Empty: phone push is off |
| `WEB_PUSH_VAPID_PUBLIC_KEY` / `WEB_PUSH_VAPID_PRIVATE_KEY` | VAPID key pair, base64url. Empty: browser push is off |
| `WEB_PUSH_VAPID_SUBJECT` | `mailto:` contact for push services |

Generate a VAPID key pair:

```bash
openssl ecparam -name prime256v1 -genkey -noout -out vapid.pem
openssl ec -in vapid.pem -pubout -outform DER | tail -c 65 | base64 | tr '+/' '-_' | tr -d '='   # public
openssl ec -in vapid.pem -outform DER | head -c 39 | tail -c 32 | base64 | tr '+/' '-_' | tr -d '='   # private
```

The `dev` profile ships a **dev-only** VAPID pair (labelled, not a secret) so browser notifications work on
localhost, and checks for reminders every 30 seconds. Tests use their own test-only pair. Never reuse either.

## What is verified, and what isn't

| Piece | Status |
| --- | --- |
| Generation, idempotency, preferences, quiet hours, retries/backoff, SMTP email, account deletion | Integration-tested against PostgreSQL; seen working end to end locally (Mailpit) |
| Web Push encryption (RFC 8291) and VAPID (RFC 8292) | Unit-tested, including the RFC 8291 Appendix A test vector and a browser-side decrypt |
| Web Push to a real browser push service | **Not verified** in this environment (the test browser blocks notifications) |
| FCM HTTP v1 (Android) | Tested against a mock server only. **Not verified** with a real Firebase project |
| iPhone push | **Not implemented.** Expo returns an APNs token on iOS, which FCM can't use without the Firebase iOS SDK. The app says iPhone push is coming soon; reminders still come in-app and by email |
| Resend | Tested against a mock server only. **Not verified** with a real Resend account |

## Security and privacy

- Browser subscription endpoints must be a known browser push service over HTTPS (`PushEndpoints`), so a client
  can't make the server POST to internal or arbitrary hosts.
- Links in notifications are app paths only (checked in the database, the service worker and the mobile app).
- Message bodies, tokens and full addresses are never logged; deliveries keep a short error code only.
- A device or browser registered again by another user moves to that user. Signing out of the mobile app removes its
  device token.
- Account deletion removes notifications, deliveries, preferences, settings and push subscriptions.
