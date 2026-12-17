# PhoneGuard project status

## Completed

- Firebase email/password authentication and email verification in Android.
- Owner-scoped Firestore device registration and the Android Home, Devices and Account tabs.
- Permission-aware location capture with a last-known fallback and timestamp.
- Opt-in Lost Mode/alarm handling and a Cloudflare Worker command relay.
- Worker deployed at `https://phoneguard-command-relay.kiprotichlevy0.workers.dev`; latest deployment version `82083c97-bc00-4df6-a3dc-1181aebb4337` (FCM TTL set to 4 weeks — 2,419,200 seconds).
- Offline resilience: `PendingCommandRecovery.kt` queries Firestore for unacknowledged commands on every app start and every network reconnect. `NetworkReconnectReceiver.kt` fires when connectivity is restored. Both are registered in the manifest.
- Android builds now default to the deployed Worker URL, so omitting the Gradle property cannot silently produce an APK with remote commands disabled. Rebuild and reinstall APKs created before this change.
- Registered the Firebase Web app “PhoneGuard Dashboard” in project `phoneguard-1e5da` and filled `web/.env.local` with its generated client config plus the Worker URL. The local env file is gitignored.
- Separate React/Vite owner dashboard in `web/` with verified sign-in, password-reset email, device selection, last-known location, remote-action confirmation, and recent command statuses.
- Dashboard command history now displays Android's `failureReason` acknowledgements as well as relay errors.
- Refreshed the Android and web dashboard visual systems with a coordinated green palette, clearer status/action hierarchy, improved mobile responsiveness, and more legible device/location cards.
- Worker CORS supports the exact localhost development origins and `https://phone-guard-lovat.vercel.app`; live production preflight returns 204 with the matching allow-origin header.
- Added an opt-in Android screen-lock policy. The owner must activate PhoneGuard's Android Device Administrator permission and have a secure screen credential; the Worker only accepts `lock_screen` when the device record has remote screen lock enabled.
- Fixed the alarm command being rejected when Android notifications were disabled; playback no longer depends on notification permission, and the dashboard's active-alarm flag is now set only after MediaPlayer starts.
- Fixed command acknowledgment timing by recording the dispatch state before sending FCM, so an immediately delivered message can acknowledge against the Firestore rule.
- Fixed manual location updates failing with only a generic "could not get a location" error. The app now detects when Android's Location toggle is off and says so, offers an on-card button that opens the phone's location settings, retries location capture with balanced power accuracy after the high-accuracy request, falls back to the cached fix with its real capture time, and labels saved fixes older than two minutes as cached with their age. Lost Mode performs the same Location-toggle check before requesting updates and reports inactive instead of silently never reporting. Fresh debug APK built with the fix; reinstall it on the enrolled phone.
- Completed the full lost-phone recovery flow on the phone: Theft Mode locks the screen when remote screen lock is enabled, tracks location about every 5 seconds, and rings the alarm at maximum alarm-stream volume with a guard that resets any alarm-volume reduction while the alarm plays. The Lost Mode and alarm notifications no longer expose a stop action, and stopping Lost Mode, the alarm, Remote Protection, or signing out while either is active requires re-entering this PhoneGuard account's email and password, verified to resolve to the same owner UID. A boot receiver resumes the alarm and tracking after a restart while Theft Mode is active. The dashboard labels the location card `LIVE LOCATION · THEFT MODE ACTIVE` while pings stream in. Fresh debug APK rebuilt with all of this.
- Simplified the Android Devices tab and added battery reporting. The this-device card now keeps only its owner actions (Update location, Theft Mode toggle, Remote Protection and screen-lock setup, verified alarm stop) with one-line screen-lock status. Other registered phones show consolidated remote actions (`Report this phone lost`, `Mark recovered`, optional `Lock screen`) instead of five granular command buttons. Device cards display the battery level reported at registration and with each location write, both in the app and on the web dashboard, which reads the new `batteryLevel` field.

## Current phase

**End-to-end verified working.** The full lost-phone recovery flow has been confirmed on a physical Infinix X6528 running the debug APK. Commands from the web dashboard reach the phone, the alarm rings, location tracks live, and the phone locks.

## What was confirmed working on device

- Owner signs in on the web dashboard at `https://phone-guard-lovat.vercel.app/`
- Clicks "Report phone lost" → Worker accepts the command → FCM delivers it to the phone → alarm rings at full volume, location starts pinging every 5 seconds, screen locks
- Dashboard location card switches to "LIVE LOCATION · THEFT MODE ACTIVE" and updates in real time
- "Phone recovered" stops everything remotely

## Files created or updated in this phase

- Created `web/` React/Vite dashboard, setup documentation, environment template and formatting tests.
- Updated Android alarm handling, device-admin opt-in screen locking, dashboard lost-phone actions, and the Worker command dispatch timing.
- Updated dashboard chunk warning threshold, README setup/limitations, and `PHONEGUARD_DEVELOPMENT_GUIDELINES.md`.
- Replaced `app/src/main/kotlin/com/phoneguard/app/data/dashboard/CurrentLocationProvider.kt` entirely (Location-toggle detection, priority fallback, cached-fix retention) and updated `MainScreenViewModel.kt`, `MainScreen.kt`, `LostModeLocationService.kt`, `app/src/main/res/values/strings.xml`, and `app/src/test/kotlin/com/phoneguard/app/ui/main/MainScreenViewModelTest.kt` with matching targeted edits; the debug APK was rebuilt.
- Added `app/src/main/kotlin/com/phoneguard/app/service/PhoneGuardBootReceiver.kt` plus the `RECEIVE_BOOT_COMPLETED` manifest permission and receiver entry; updated `AntiTheftAlarmService.kt` (maximum alarm volume, volume-reset guard, no notification stop action), `LostModeLocationService.kt` (5-second updates, no notification stop action), `PhoneGuardMessagingService.kt` (Theft Mode screen lock with per-component failure acknowledgement), `MainScreen.kt`/`MainScreenViewModel.kt` (owner email-and-password verification dialog gating phone-side stops, Remote Protection disable and sign-out), `app/src/androidTest/kotlin/com/phoneguard/app/ui/main/MainScreenTest.kt`, `web/src/dashboard.ts`, `web/src/App.tsx` and `web/src/dashboard.test.ts` (live location card label).
- Simplified `MainScreen.kt` device cards as described above, and added battery capture in `app/src/main/kotlin/com/phoneguard/app/data/dashboard/FirebaseDashboardRepository.kt` with the `batteryLevel` field on `RegisteredDevice` in `DashboardRepository.kt`. The web dashboard maps and displays `batteryLevel`; `web/src/dashboard.test.ts` covers its label helper.

## Dependencies added

The web project declares React, Firebase, Vite, TypeScript and Vitest in `web/package.json`; `web/package-lock.json` is checked in for repeatable installs.

## Outstanding integration work

- Verify that `phone-guard-lovat.vercel.app` is listed in Firebase Authentication authorized domains, then test sign-in with the owner's account. The Firebase Console view did not allow confirmation during the latest session.
- Test owner sign-in, owner-only Firestore reads, command creation, FCM delivery and Android acknowledgment with an enrolled, online test phone. No Android device is currently attached to ADB.
- Confirm the service-account key previously exposed in chat was revoked. Do not reuse or share that key. The Google Cloud CLI is not installed here, so revocation could not be checked.
- Consumer Android cannot guarantee protection against shutdown, volume changes, force-stop, permission revocation, or network/GPS loss.

## Validation to run

From `web/`: `npm test` (7 tests) and `npm run build` pass without the former chunk warning. The 503 kB Firestore chunk is 134 kB gzipped.

From `worker/`: `npm test` (6 tests) and `npm run check` pass. The updated Worker is deployed; live production-origin CORS preflight returns 204 and unsigned command POST returns 401 with the expected CORS response header.

From the project root: Android `testDebugUnitTest` and `assembleDebug` pass using the installed JDK 17. The default `JAVA_HOME` points to a missing JDK 23 directory, so validation was run with the working JDK 17 path.

Physical device/network integration remains unverified until tested with the configured Firebase project. Install [app-debug.apk](./app/build/outputs/apk/debug/app-debug.apk), enable Remote Protection, opt in to Remote Screen Lock from the device card, and confirm the Android administrator prompt and secure screen credential. The phone must stay online; Android may delay or block background work, and alarm audibility depends on its alarm volume and system settings.

## Next step

Confirm the Vercel authorized domain in Firebase, then sign in and test a command with an enrolled, online phone. No phone was connected during this test session.
