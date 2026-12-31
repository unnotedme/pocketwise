# Sign up and sign in with Google or Apple

Both buttons are built into the web app's sign-in and sign-up pages. Each stays hidden until the API has a client ID
for it. Client IDs are public identifiers, not secrets, and no client secret is needed: the browser gets a signed ID
token and the API checks it against the provider's published keys.

## Google
1. Open the [Clients page](https://console.developers.google.com/auth/clients) in Google Cloud Console and create or
   pick a project.
2. Fill in **Branding** (app name, support email). The default scopes (email, profile, openid) are enough.
3. **Create client** → type **Web application**.
4. Under **Authorized JavaScript origins** add both `http://localhost` and `http://localhost:3000`, plus your real
   `https://` address when you have one. No redirect URI is needed.
5. Copy the client ID (it ends in `.apps.googleusercontent.com`) and start the API with it:

   ```bash
   GOOGLE_CLIENT_IDS=your-id.apps.googleusercontent.com SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
   ```

## Apple
Needs an Apple Developer Program account and a real domain. Plan to test on a staging site: we have not confirmed that
Apple accepts `localhost`.
1. In [Certificates, Identifiers & Profiles](https://developer.apple.com/account/resources/identifiers/list), make sure
   there is an **App ID** with **Sign in with Apple** enabled.
2. Create a **Services ID**, enable **Sign in with Apple**, and choose **Configure**.
3. Pick that App ID, then add your domain and the return URL `https://<your-domain>/login`.
4. Set `APPLE_CLIENT_IDS` to the Services ID identifier.

## What happens on sign-in
- New email: an account is created with the email already confirmed. The page says continuing accepts the terms.
- Email that already has an account: the provider is linked to it, if the provider confirms the email.
- See [SECURITY_REVIEW.md](../security/SECURITY_REVIEW.md) for how takeover of unconfirmed accounts is prevented.

## Limits
- Web only. The mobile app has no Google or Apple buttons yet.
- Google was tried with a real account on localhost on 2026-12-31. Apple has not been tried with a real account. The
  automated tests use a stand-in key server.
- Straight after a password reset, reload the sign-in page if the Google button complains: the reset page's stricter
  privacy setting lasts until the next full page load.
