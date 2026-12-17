import { importPKCS8, SignJWT, createRemoteJWKSet, jwtVerify } from "jose";

interface Env {
  FIREBASE_PROJECT_ID: string;
  FIREBASE_SERVICE_ACCOUNT_EMAIL: string;
  FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY: string;
  WEB_ALLOWED_ORIGINS?: string;
}

interface DeviceDocument {
  fields?: {
    installationId?: { stringValue?: string };
    fcmToken?: { stringValue?: string };
    remoteProtectionEnabled?: { booleanValue?: boolean };
    remoteLockEnabled?: { booleanValue?: boolean };
  };
}

interface GoogleTokenResponse {
  access_token: string;
  expires_in: number;
}

const commandNames = new Set([
  "start_theft_mode",
  "stop_theft_mode",
  "start_lost_mode",
  "stop_lost_mode",
  "lock_screen",
  "trigger_alarm",
  "stop_alarm",
]);
const stopCommands = new Set(["stop_theft_mode", "stop_lost_mode", "stop_alarm"]);
const deviceIdPattern =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

// Rate limiting: in-memory per-IP counters (reset per Worker isolate lifetime, ~30s)
// Provides basic abuse protection without an external KV store.
const rateLimitCounters = new Map<string, { count: number; resetAt: number }>();
const RATE_WINDOW_MS = 60_000; // 1 minute
const RATE_LIMIT_COMMANDS = 20; // max 20 commands per IP per minute
const RATE_LIMIT_APK = 10;      // max 10 APK downloads per IP per minute
const firebaseAuthKeys = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);
const googleTokenUrl = "https://oauth2.googleapis.com/token";
const googleScopes = [
  "https://www.googleapis.com/auth/datastore",
  "https://www.googleapis.com/auth/firebase.messaging",
].join(" ");

let cachedAccessToken: string | null = null;
let cachedAccessTokenExpiresAt = 0;
let pendingAccessToken: Promise<string> | null = null;

class HttpError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const origin = request.headers.get("origin");
    const url = new URL(request.url);
    const path = url.pathname;

    // ── APK download proxy (hides GitHub URL from users) ─────────────────
    if (path === "/download/app") {
      const clientIp = request.headers.get("cf-connecting-ip") ?? "unknown";
      if (isRateLimited(clientIp, "apk", RATE_LIMIT_APK)) {
        return withCors(jsonResponse({ message: "Too many download requests. Try again soon." }, 429), origin, env);
      }
      return Response.redirect(
        "https://github.com/Itslevy44/phone-guard/releases/latest/download/app-debug.apk",
        302,
      );
    }

    // ── Version check (used by the app to detect updates) ────────────────
    if (path === "/version") {
      if (request.method === "OPTIONS") return withCors(new Response(null, { status: 204 }), origin, env);
      return withCors(
        new Response(JSON.stringify({ version: CURRENT_VERSION, minVersion: MIN_VERSION }), {
          status: 200,
          headers: { "content-type": "application/json", "cache-control": "public, max-age=300" },
        }),
        origin,
        env,
      );
    }

    if (path !== "/sendDeviceCommand") {
      return withCors(jsonResponse({ message: "Not found." }, 404), origin, env);
    }
    if (request.method === "OPTIONS") {
      return withCors(new Response(null, { status: 204 }), origin, env);
    }
    if (request.method !== "POST") {
      return withCors(
        jsonResponse({ message: "Use POST to send a device command." }, 405),
        origin,
        env,
      );
    }
    if (Number(request.headers.get("content-length") ?? 0) > 4096) {
      return withCors(jsonResponse({ message: "The request is too large." }, 413), origin, env);
    }

    // ── Rate limit commands per IP ────────────────────────────────────────
    const clientIp = request.headers.get("cf-connecting-ip") ?? "unknown";
    if (isRateLimited(clientIp, "cmd", RATE_LIMIT_COMMANDS)) {
      return withCors(
        jsonResponse({ message: "Too many requests. Wait a moment and try again." }, 429),
        origin,
        env,
      );
    }

    try {
      const ownerUid = await verifyFirebaseIdToken(request, env.FIREBASE_PROJECT_ID);
      let payload: unknown;
      try {
        payload = await request.json();
      } catch {
        throw new HttpError(400, "The request body must be valid JSON.");
      }

      if (typeof payload !== "object" || payload === null || Array.isArray(payload)) {
        throw new HttpError(400, "The command request is invalid.");
      }
      const deviceId = Reflect.get(payload, "deviceId");
      const command = Reflect.get(payload, "command");
      if (
        typeof deviceId !== "string" ||
        !deviceIdPattern.test(deviceId) ||
        typeof command !== "string" ||
        !commandNames.has(command)
      ) {
        throw new HttpError(400, "The target device or command is invalid.");
      }

      return withCors(await sendDeviceCommand(env, ownerUid, deviceId, command), origin, env);
    } catch (error) {
      if (error instanceof HttpError) {
        return withCors(jsonResponse({ message: error.message }, error.status), origin, env);
      }
      console.error("Could not process the remote device command.", error);
      return withCors(
        jsonResponse(
          { message: "The command relay could not complete the request. Try again later." },
          502,
        ),
        origin,
        env,
      );
    }
  },
};

function withCors(response: Response, origin: string | null, env: Env): Response {
  const allowedOrigins = (env.WEB_ALLOWED_ORIGINS ?? "")
    .split(",")
    .map((value) => value.trim())
    .filter(Boolean);
  const headers = new Headers(response.headers);
  headers.append("vary", "Origin");
  if (origin && allowedOrigins.includes(origin)) {
    headers.set("access-control-allow-origin", origin);
    headers.set("access-control-allow-methods", "POST, OPTIONS");
    headers.set("access-control-allow-headers", "Authorization, Content-Type");
    headers.set("access-control-max-age", "600");
  }
  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
}

async function verifyFirebaseIdToken(
  request: Request,
  projectId: string,
): Promise<string> {
  const authorization = request.headers.get("authorization");
  const match = authorization?.match(/^Bearer ([^\s]+)$/i);
  if (!match) {
    throw new HttpError(401, "Sign in before sending a device command.");
  }

  try {
    const { payload } = await jwtVerify(match[1], firebaseAuthKeys, {
      algorithms: ["RS256"],
      audience: projectId,
      issuer: `https://securetoken.google.com/${projectId}`,
      clockTolerance: 5,
    });
    if (typeof payload.sub !== "string" || payload.sub.length === 0) {
      throw new Error("The Firebase token has no user ID.");
    }
    return payload.sub;
  } catch {
    throw new HttpError(401, "Your sign-in has expired. Sign in again and retry.");
  }
}

async function sendDeviceCommand(
  env: Env,
  ownerUid: string,
  deviceId: string,
  command: string,
): Promise<Response> {
  const accessToken = await getGoogleAccessToken(env);
  const devicePath = `users/${encodeURIComponent(ownerUid)}/devices/${deviceId}`;
  const deviceResponse = await firestoreRequest(env, accessToken, devicePath);
  if (deviceResponse.status === 404) {
    throw new HttpError(404, "That device is not registered to your account.");
  }
  if (!deviceResponse.ok) {
    throw new Error(`Firestore device lookup failed with HTTP ${deviceResponse.status}.`);
  }

  const device = (await deviceResponse.json()) as DeviceDocument;
  const fields = device.fields;
  const messagingToken = fields?.fcmToken?.stringValue;
  if (fields?.installationId?.stringValue !== deviceId) {
    throw new HttpError(404, "That device is not registered to your account.");
  }
  if (typeof messagingToken !== "string" || messagingToken.length === 0) {
    throw new HttpError(412, "The target device has not registered for remote commands.");
  }
  if (!stopCommands.has(command) && fields?.remoteProtectionEnabled?.booleanValue !== true) {
    throw new HttpError(403, "Remote protection has not been enabled on the target device.");
  }
  if (command === "lock_screen" && fields?.remoteLockEnabled?.booleanValue !== true) {
    throw new HttpError(403, "Remote screen lock has not been enabled on the target device.");
  }

  const commandId = crypto.randomUUID();
  const commandPath = `${devicePath}/commands/${commandId}`;
  const createResponse = await firestoreRequest(
    env,
    accessToken,
    `${devicePath}/commands?documentId=${commandId}`,
    {
      method: "POST",
      body: JSON.stringify({
        fields: {
          command: { stringValue: command },
          status: { stringValue: "pending" },
          issuedAt: { timestampValue: new Date().toISOString() },
        },
      }),
    },
  );
  if (!createResponse.ok) {
    throw new Error(`Firestore command creation failed with HTTP ${createResponse.status}.`);
  }

  await updateDocument(env, accessToken, commandPath, {
    status: { stringValue: "sent_to_fcm" },
    sentAt: { timestampValue: new Date().toISOString() },
  });

  try {
    await sendFirebaseMessage(env, accessToken, {
      token: messagingToken,
      data: { command, commandId, ownerUid, deviceId },
      android: { priority: "HIGH", ttl: "2419200s" },  // 4 weeks — maximum FCM TTL
    });
  } catch (error) {
    await updateDocument(env, accessToken, commandPath, {
      status: { stringValue: "failed" },
      failedAt: { timestampValue: new Date().toISOString() },
    });
    if (isUnregisteredFcmToken(error)) {
      await deleteDeviceFcmToken(env, accessToken, devicePath);
    }
    throw new HttpError(
      503,
      "Firebase could not send the command. Check the target device connection and try again.",
    );
  }

  return jsonResponse({ commandId, status: "sent_to_fcm" }, 200);
}

async function getGoogleAccessToken(env: Env): Promise<string> {
  if (cachedAccessToken && Date.now() < cachedAccessTokenExpiresAt - 60_000) {
    return cachedAccessToken;
  }
  if (pendingAccessToken) return pendingAccessToken;

  pendingAccessToken = (async () => {
    const privateKeyPem = env.FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY.replace(/\\n/g, "\n");
    const privateKey = await importPKCS8(privateKeyPem, "RS256");
    const assertion = await new SignJWT({ scope: googleScopes })
      .setProtectedHeader({ alg: "RS256", typ: "JWT" })
      .setIssuer(env.FIREBASE_SERVICE_ACCOUNT_EMAIL)
      .setAudience(googleTokenUrl)
      .setIssuedAt()
      .setExpirationTime("1h")
      .sign(privateKey);
    const response = await fetch(googleTokenUrl, {
      method: "POST",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({
        grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
        assertion,
      }),
    });
    if (!response.ok) {
      throw new Error(`Google service-account authorization failed with HTTP ${response.status}.`);
    }
    const token = (await response.json()) as GoogleTokenResponse;
    cachedAccessToken = token.access_token;
    cachedAccessTokenExpiresAt = Date.now() + token.expires_in * 1000;
    return token.access_token;
  })();

  try {
    return await pendingAccessToken;
  } finally {
    pendingAccessToken = null;
  }
}

async function firestoreRequest(
  env: Env,
  accessToken: string,
  path: string,
  init: RequestInit = {},
): Promise<Response> {
  const url = new URL(
    `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(env.FIREBASE_PROJECT_ID)}/databases/(default)/documents/${path}`,
  );
  return fetch(url, {
    ...init,
    headers: {
      authorization: `Bearer ${accessToken}`,
      "content-type": "application/json",
      ...init.headers,
    },
  });
}

async function updateDocument(
  env: Env,
  accessToken: string,
  documentPath: string,
  fields: Record<string, unknown>,
): Promise<void> {
  const urlPath = `${documentPath}?${new URLSearchParams(
    Object.keys(fields).map((field) => ["updateMask.fieldPaths", field]),
  )}`;
  const response = await firestoreRequest(env, accessToken, urlPath, {
    method: "PATCH",
    body: JSON.stringify({ fields }),
  });
  if (!response.ok) {
    throw new Error(`Firestore command status update failed with HTTP ${response.status}.`);
  }
}

async function deleteDeviceFcmToken(
  env: Env,
  accessToken: string,
  devicePath: string,
): Promise<void> {
  const response = await firestoreRequest(
    env,
    accessToken,
    `${devicePath}?updateMask.fieldPaths=fcmToken`,
    { method: "PATCH", body: JSON.stringify({ fields: {} }) },
  );
  if (!response.ok) {
    throw new Error(`Could not remove the invalid device messaging token (HTTP ${response.status}).`);
  }
}

async function sendFirebaseMessage(
  env: Env,
  accessToken: string,
  message: Record<string, unknown>,
): Promise<string> {
  const response = await fetch(
    `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(env.FIREBASE_PROJECT_ID)}/messages:send`,
    {
      method: "POST",
      headers: {
        authorization: `Bearer ${accessToken}`,
        "content-type": "application/json",
      },
      body: JSON.stringify({ message }),
    },
  );
  const result = (await response.json()) as {
    name?: string;
    error?: { details?: Array<{ errorCode?: string }> };
  };
  if (!response.ok) {
    const error = new Error(`FCM send failed with HTTP ${response.status}.`);
    Reflect.set(error, "fcmErrorCode", result.error?.details?.[0]?.errorCode);
    throw error;
  }
  if (typeof result.name !== "string" || result.name.length === 0) {
    throw new Error("FCM did not return a message ID.");
  }
  return result.name;
}

function isUnregisteredFcmToken(error: unknown): boolean {
  return (
    typeof error === "object" &&
    error !== null &&
    Reflect.get(error, "fcmErrorCode") === "UNREGISTERED"
  );
}

function jsonResponse(body: Record<string, string>, status: number): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
    },
  });
}

// Version constants — bump CURRENT_VERSION when you publish a new APK to GitHub Releases.
// MIN_VERSION forces an update (app will block usage until updated).
const CURRENT_VERSION = "1.0.0";
const MIN_VERSION = "1.0.0";

function isRateLimited(ip: string, bucket: string, limit: number): boolean {
  const key = `${bucket}:${ip}`;
  const now = Date.now();
  const entry = rateLimitCounters.get(key);
  if (!entry || now > entry.resetAt) {
    rateLimitCounters.set(key, { count: 1, resetAt: now + RATE_WINDOW_MS });
    return false;
  }
  entry.count += 1;
  return entry.count > limit;
}
