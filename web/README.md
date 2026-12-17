# PhoneGuard recovery dashboard

This is a separate React/Vite web client for owners to sign in, view their own enrolled Android devices, inspect the last location shared by a device, and request supported remote commands through the PhoneGuard Cloudflare Worker.

## Local setup

1. In Firebase Console, confirm **Authentication → Sign-in method → Email/Password** is enabled. Add the local and deployed dashboard domains under **Authentication → Settings → Authorized domains**.
2. In Firebase Console, open **Project settings → General → Your apps**. Add a Web app if one does not exist and copy its Firebase web configuration values.
3. Copy `.env.example` to `.env.local`, then replace every `VITE_FIREBASE_*` value with the exact values from that Web app. The Firebase web configuration is public client configuration; never put the Worker service-account email/private key or any other server credential in a `VITE_` variable.
4. Install and start the dashboard:

   ```powershell
   Set-Location .\web
   npm ci
   Copy-Item .env.example .env.local
   # Edit .env.local with the Firebase Web app values
   npm run dev
   ```

5. Sign in with an existing PhoneGuard account. This dashboard intentionally does not create accounts. It supports Firebase password-reset email and requires verified email before reading only `users/{uid}/devices` and each selected device's `commands` subcollection.

## Remote command setup

The Worker URL is a client endpoint, not a credential. Set `VITE_COMMAND_WORKER_URL` to the deployed Worker URL. The Worker service-account secrets must remain in Cloudflare Wrangler secrets.

Browser requests need a Worker CORS allowlist. Add the exact origins that will host the dashboard to `WEB_ALLOWED_ORIGINS` in `worker/wrangler.toml` (comma-separated), then deploy from the `worker` directory:

```powershell
npm test
npm run check
npm run deploy
```

The deployed Worker allows `http://localhost:5173`, `http://localhost:5174`, `http://localhost:5175`, `http://localhost:5176`, and `https://phone-guard-lovat.vercel.app`. Vite uses its default port and automatically selects the next available one if needed. If it selects an origin outside this list, add that exact origin to the Worker allowlist and redeploy. Avoid broad wildcard origins.

## Vercel

Import the repository into Vercel and set **Root Directory** to `web`. Vercel detects Vite; the build command is `npm run build` and output directory is `dist`. Add the same `VITE_` values from `.env.local` as Vercel project environment variables, then redeploy. For the `phoneguard-1e5da` project only, the dashboard falls back to its public web API key when the key is unset or still equals the `.env.example` placeholder; set the correct Vercel value rather than relying on this fallback. Verify Vercel is deploying the commit containing the latest `web/src/App.tsx` changes. Add the Vercel domain to Firebase Authentication's authorized domains and the Worker CORS allowlist.

## Behavior and limitations

- “Report phone lost” sends one `start_theft_mode` command that starts Lost Mode location tracking and the alarm together. If remote screen lock is enabled, it is requested afterward. “Phone recovered” sends one `stop_theft_mode` command to stop tracking and the alarm. Command status distinguishes relay acceptance from the phone's acknowledgment.
- Remote screen lock is opt-in from the Android app. Android displays its administrator-activation prompt; the permission is limited to locking the screen, and a secure PIN, pattern, or password is required. It does not prevent power-off or guarantee recovery. The owner can disable remote lock in PhoneGuard and revoke the administrator permission in Android security settings.
- The production build permits a 550 kB pre-gzip chunk because Vite's 503 kB Firestore chunk compresses to about 134 kB; this removes a misleading warning without disabling code splitting.
- Command history updates from Firestore. The relay records `sent_to_fcm` immediately before sending the push so an immediately delivered message can be acknowledged; the relay request only returns success after Firebase accepts it. Neither state proves the phone completed the action; `delivered` is the Android app's acknowledgment.
- Location is shown as **last known** with the device's recorded update time. It is not a live map feed; the phone must be online and share a new location.
- On ordinary Android phones, apps cannot prevent power-off, volume changes, force-stop, or permission revocation. Actions depend on the phone having network access, required permissions and its PhoneGuard service running.
- Firebase Security Rules must remain owner-scoped. The dashboard does not use admin credentials and does not bypass those rules.

## Validation

```powershell
npm test
npm run build
```

These checks validate the web project locally. Real Firebase sign-in, Firestore access and command delivery still need to be tested with the configured project and an enrolled, online Android test phone.
