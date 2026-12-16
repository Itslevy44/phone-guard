# PhoneGuard project status

## Completed

- Firebase email/password authentication and email verification in Android.
- Owner-scoped Firestore device registration and the Android Home, Devices and Account tabs.
- Permission-aware location capture with a last-known fallback and timestamp.
- Opt-in Lost Mode/alarm handling and a Cloudflare Worker command relay.
- Worker deployed at `https://phoneguard-command-relay.kiprotichlevy0.workers.dev`; latest deployment version `45449b15-dc36-47b9-9905-63b33d3b9e7c`.
- Android builds now default to the deployed Worker URL, so omitting the Gradle property cannot silently produce an APK with remote commands disabled. Rebuild and reinstall APKs created before this change.
- Registered the Firebase Web app “PhoneGuard Dashboard” in project `phoneguard-1e5da` and filled `web/.env.local` with its generated client config plus the Worker URL. The local env file is gitignored.
- Separate React/Vite owner dashboard in `web/` with verified sign-in, password-reset email, device selection, last-known location, remote-action confirmation, and recent command statuses.
- Dashboard command history now displays Android's `failureReason` acknowledgements as well as relay errors.
- Refreshed the Android and web dashboard visual systems with a coordinated green palette, clearer status/action hierarchy, improved mobile responsiveness, and more legible device/location cards.
- Worker CORS supports the exact localhost development origins and `https://phone-guard-lovat.vercel.app`; live production preflight returns 204 with the matching allow-origin header.
- Added an opt-in Android screen-lock policy. The owner must activate PhoneGuard's Android Device Administrator permission and have a secure screen credential; the Worker only accepts `lock_screen` when the device record has remote screen lock enabled.
- Fixed the alarm command being rejected when Android notifications were disabled; playback no longer depends on notification permission, and the dashboard's active-alarm flag is now set only after MediaPlayer starts.
- Fixed command acknowledgment timing by recording the dispatch state before sending FCM, so an immediately delivered message can acknowledge against the Firestore rule.

## Current phase

Web dashboard and Android recovery-command integration. The production dashboard responds successfully at `https://phone-guard-lovat.vercel.app/`, serves its sign-in UI, and its deployed JavaScript bundle includes the relay URL. The Worker has the production origin enabled. No end-to-end signed command has yet been confirmed on an enrolled Android phone.

## Files created or updated in this phase

- Created `web/` React/Vite dashboard, setup documentation, environment template and formatting tests.
- Updated Android alarm handling, device-admin opt-in screen locking, dashboard lost-phone actions, and the Worker command dispatch timing.
- Updated dashboard chunk warning threshold, README setup/limitations, and `PHONEGUARD_DEVELOPMENT_GUIDELINES.md`.

## Dependencies added

The web project declares React, Firebase, Vite, TypeScript and Vitest in `web/package.json`; `web/package-lock.json` is checked in for repeatable installs.

## Outstanding integration work

- Verify that `phone-guard-lovat.vercel.app` is listed in Firebase Authentication authorized domains, then test sign-in with the owner's account. The Firebase Console view did not allow confirmation during the latest session.
- Test owner sign-in, owner-only Firestore reads, command creation, FCM delivery and Android acknowledgment with an enrolled, online test phone. No Android device is currently attached to ADB.
- Confirm the service-account key previously exposed in chat was revoked. Do not reuse or share that key. The Google Cloud CLI is not installed here, so revocation could not be checked.
- Consumer Android cannot guarantee protection against shutdown, volume changes, force-stop, permission revocation, or network/GPS loss.

## Validation to run

From `web/`: `npm test` (5 tests) and `npm run build` pass without the former chunk warning. The 503 kB Firestore chunk is 134 kB gzipped.

From `worker/`: `npm test` (6 tests) and `npm run check` pass. The updated Worker is deployed; live production-origin CORS preflight returns 204 and unsigned command POST returns 401 with the expected CORS response header.

From the project root: Android `testDebugUnitTest` and `assembleDebug` pass using the installed JDK 17. The default `JAVA_HOME` points to a missing JDK 23 directory, so validation was run with the working JDK 17 path.

Physical device/network integration remains unverified until tested with the configured Firebase project. Install [app-debug.apk](./app/build/outputs/apk/debug/app-debug.apk), enable Remote Protection, opt in to Remote Screen Lock from the device card, and confirm the Android administrator prompt and secure screen credential. The phone must stay online; Android may delay or block background work, and alarm audibility depends on its alarm volume and system settings.

## Next step

Confirm the Vercel authorized domain in Firebase, then sign in and test a command with an enrolled, online phone. No phone was connected during this test session.
