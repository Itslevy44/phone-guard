# PhoneGuard project status

## Completed

- Firebase email/password authentication and email verification in Android.
- Owner-scoped Firestore device registration and the Android Home, Devices and Account tabs.
- Permission-aware location capture with a last-known fallback and timestamp.
- Opt-in Lost Mode/alarm handling and a Cloudflare Worker command relay.
- Worker deployed at `https://phoneguard-command-relay.kiprotichlevy0.workers.dev`; updated relay version `81112c7b-6876-4b28-9c5a-4cef0d5564fb`.
- Android debug APK built and unit-tested with `PHONEGUARD_COMMAND_WORKER_URL=https://phoneguard-command-relay.kiprotichlevy0.workers.dev`.
- Registered the Firebase Web app “PhoneGuard Dashboard” in project `phoneguard-1e5da` and filled `web/.env.local` with its generated client config plus the Worker URL. The local env file is gitignored.
- Separate React/Vite owner dashboard in `web/` with verified sign-in, password-reset email, device selection, last-known location, remote-action confirmation, and recent command statuses.
- Dashboard command history now displays Android's `failureReason` acknowledgements as well as relay errors.
- Worker CORS support deployed with exact localhost development origins. Live preflight returns 204 with the allowed origin, and unsigned `lock_screen` POST is rejected with 401.
- Added an opt-in Android screen-lock policy. The owner must activate PhoneGuard's Android Device Administrator permission and have a secure screen credential; the Worker only accepts `lock_screen` when the device record has remote screen lock enabled.
- Fixed the alarm command being rejected when Android notifications were disabled; playback no longer depends on notification permission, and the dashboard's active-alarm flag is now set only after MediaPlayer starts.
- Fixed command acknowledgment timing by recording the dispatch state before sending FCM, so an immediately delivered message can acknowledge against the Firestore rule.

## Current phase

Web dashboard and Android recovery-command integration. Firebase Web app config is present locally and the updated Worker is deployed. The dashboard dev server is not currently running; from `web/`, run `npm run dev` and use the URL Vite prints. Vercel is not linked because the saved Vercel CLI token is invalid; no end-to-end signed command has yet been confirmed on an enrolled Android phone.

## Files created or updated in this phase

- Created `web/` React/Vite dashboard, setup documentation, environment template and formatting tests.
- Updated Android alarm handling, device-admin opt-in screen locking, dashboard lost-phone actions, and the Worker command dispatch timing.
- Updated dashboard chunk warning threshold, README setup/limitations, and `PHONEGUARD_DEVELOPMENT_GUIDELINES.md`.

## Dependencies added

The web project declares React, Firebase, Vite, TypeScript and Vitest in `web/package.json`; `web/package-lock.json` is checked in for repeatable installs.

## Outstanding integration work

- Vercel project/domain has not been configured; the local Vercel CLI reports its saved authentication token is invalid. The dashboard build is ready for Vercel (`Root Directory: web`, build `npm run build`, output `dist`).
- After the dashboard is hosted, add its exact origin to `WEB_ALLOWED_ORIGINS` and redeploy the Worker before enabling production browser commands.
- Verify Firebase Authentication authorized domains and configure the final Vercel deployment. Firebase Console was reachable, but its authorized-domain settings could not be confirmed in this session.
- Test owner sign-in, owner-only Firestore reads, command creation, FCM delivery and Android acknowledgment with an enrolled, online test phone. No Android device is currently attached to ADB.
- Confirm the service-account key previously exposed in chat was revoked. Do not reuse or share that key. The Google Cloud CLI is not installed here, so revocation could not be checked.
- Consumer Android cannot guarantee protection against shutdown, volume changes, force-stop, permission revocation, or network/GPS loss.

## Validation to run

From `web/`: `npm test` (5 tests) and `npm run build` pass without the former chunk warning. The 503 kB Firestore chunk is 134 kB gzipped.

From `worker/`: `npm test` (6 tests) and `npm run check` pass. The updated Worker is deployed; live CORS preflight returns 204 and unsigned command POST returns 401.

From the project root: Android `testDebugUnitTest` and `assembleDebug` pass using the installed JDK 17. The default `JAVA_HOME` points to a missing JDK 23 directory, so validation was run with the working JDK 17 path.

Physical device/network integration remains unverified until tested with the configured Firebase project. Install [app-debug.apk](./app/build/outputs/apk/debug/app-debug.apk), enable Remote Protection, opt in to Remote Screen Lock from the device card, and confirm the Android administrator prompt and secure screen credential. The phone must stay online; Android may delay or block background work, and alarm audibility depends on its alarm volume and system settings.

## Next step

Configure Firebase Authentication's authorized domain and Vercel, then add the Vercel origin to the Worker allowlist and test the dashboard with an enrolled phone.
