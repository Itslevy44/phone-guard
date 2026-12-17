import type { Auth } from "firebase/auth";
import type { Firestore } from "firebase/firestore";
import { initializeApp } from "firebase/app";
import { getAuth } from "firebase/auth";
import { getFirestore } from "firebase/firestore";

const configuredApiKey = import.meta.env.VITE_FIREBASE_API_KEY?.trim();
const apiKey =
  import.meta.env.VITE_FIREBASE_PROJECT_ID === "phoneguard-1e5da" &&
  (!configuredApiKey ||
    configuredApiKey === "replace-with-your-firebase-web-api-key")
    ? "AIzaSyAxfvTqtCh2_XE-Z-VKoPFtaXO-JEtk--M"
    : configuredApiKey;

const config = {
  apiKey,
  authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN,
  projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID,
  storageBucket: import.meta.env.VITE_FIREBASE_STORAGE_BUCKET,
  messagingSenderId: import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID,
  appId: import.meta.env.VITE_FIREBASE_APP_ID,
};

const missingConfig = Object.entries(config)
  .filter(([, value]) => !value)
  .map(([key]) => key);

export const firebaseConfigError =
  missingConfig.length > 0
    ? `Add the following Vite environment variables before using the dashboard: ${missingConfig
        .map((key) => `VITE_FIREBASE_${key.replace(/[A-Z]/g, (letter) => `_${letter}`).toUpperCase()}`)
        .join(", ")}.`
    : null;

const app = firebaseConfigError ? null : initializeApp(config);

export const auth: Auth | null = app ? getAuth(app) : null;
export const db: Firestore | null = app ? getFirestore(app) : null;
export const commandWorkerUrl = import.meta.env.VITE_COMMAND_WORKER_URL?.trim() ?? "";

export function getFirebaseConfigError(): string | null {
  return firebaseConfigError;
}
