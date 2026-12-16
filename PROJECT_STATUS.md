# PhoneGuard project status

## Completed

- Firebase email/password authentication and email verification in Android.
- Owner-scoped Firestore device registration and the Android Home, Devices and Account tabs.
- Permission-aware location capture with a last-known fallback and timestamp.
- Opt-in Lost Mode/alarm handling and a Cloudflare Worker command relay.
- Worker deployed at `https://phoneguard-command-relay.kiprotichlevy0.workers.dev`.
- Android debug APK built and unit-tested with `PHONEGUARD_COMMAND_WORKER_URL=https://phoneguard-command-relay.kiprotichlevy0.workers.dev`.
- Registered the Firebase Web app “PhoneGuard Dashboard” in project `phoneguard-1e5da` and filled `web/.env.local` with its generated client config plus the Worker URL. The local env file is gitignored.
- Separate React/Vite owner dashboard in `web/` with verified sign-in, password-reset email, device selection, last-known location, remote-action confirmation, and recent command statuses.
- Worker CORS support deployed with exact localhost development origins. Live preflight returns 204 with the allowed origin, and unsigned command POST is rejected with 401.

## Current phase

Web dashboard implementation and integration. Firebase Web app config is present locally and the Worker CORS update is deployed. The local dashboard is running at `http://localhost:5174/`. Vercel is not linked because the saved Vercel CLI token is invalid; no end-to-end signed command has yet been confirmed on an enrolled Android phone.

## Files created or updated in this phase

- Created `web/` React/Vite dashboard, setup documentation, environment template and formatting tests.
- Updated `worker/src/index.ts`, `worker/test/index.test.ts` and `worker/wrangler.toml` to support restricted browser CORS.
- Updated `PHONEGUARD_DEVELOPMENT_GUIDELINES.md`.

## Dependencies added

The web project declares React, Firebase, Vite, TypeScript and Vitest in `web/package.json`; `web/package-lock.json` is checked in for repeatable installs.

## Outstanding integration work

- Vercel project/domain has not been configured; the local Vercel CLI reports its saved authentication token is invalid.
- Add the exact Vercel origin to `WEB_ALLOWED_ORIGINS` and redeploy the Worker before enabling production browser commands.
- Configure Firebase Authentication authorized domains and the final Vercel deployment.
- Test owner sign-in, owner-only Firestore reads, command creation, FCM delivery and Android acknowledgment with an enrolled, online test phone. No Android device is currently attached to ADB.
- Confirm the service-account key previously exposed in chat was revoked. Do not reuse or share that key. The Google Cloud CLI is not installed here, so revocation could not be checked.
- Consumer Android cannot guarantee protection against shutdown, volume changes, force-stop, permission revocation, or network/GPS loss.

## Validation to run

From `web/`: clean `npm ci`, `npm test` and `npm run build` pass. The build emits a Vite advisory that the 503 kB Firestore chunk is slightly above its 500 kB warning threshold; it is 134 kB gzipped.

From `worker/`: `npm test` (5 tests) and `npm run check` pass. Live CORS preflight returns 204 and unsigned command POST returns 401.

Physical device/network integration remains unverified until tested with the configured Firebase project.

## Next step

Configure Firebase Authentication's authorized domain and Vercel, then add the Vercel origin to the Worker allowlist and test the dashboard with an enrolled phone.
