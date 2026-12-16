import { describe, expect, it } from "vitest";
import worker from "../src/index";

const env = {
  FIREBASE_PROJECT_ID: "phoneguard-1e5da",
  FIREBASE_SERVICE_ACCOUNT_EMAIL: "worker@example.iam.gserviceaccount.com",
  FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY: "not-used-by-validation-tests",
  WEB_ALLOWED_ORIGINS: "http://localhost:5173,https://phoneguard.example.com",
};

describe("command relay request gate", () => {
  it("rejects requests to unknown routes", async () => {
    const response = await worker.fetch(
      new Request("https://relay.example/"),
      env,
    );

    expect(response.status).toBe(404);
    await expect(response.json()).resolves.toMatchObject({ message: "Not found." });
  });

  it("rejects methods other than POST", async () => {
    const response = await worker.fetch(
      new Request("https://relay.example/sendDeviceCommand", { method: "GET" }),
      env,
    );

    expect(response.status).toBe(405);
  });

  it("requires a Firebase bearer token before processing the body", async () => {
    const response = await worker.fetch(
      new Request("https://relay.example/sendDeviceCommand", {
        method: "POST",
        body: JSON.stringify({ deviceId: "invalid", command: "trigger_alarm" }),
      }),
      env,
    );

    expect(response.status).toBe(401);
    await expect(response.json()).resolves.toMatchObject({
      message: "Sign in before sending a device command.",
    });
  });

  it("allows preflight requests from configured web origins", async () => {
    const response = await worker.fetch(
      new Request("https://relay.example/sendDeviceCommand", {
        method: "OPTIONS",
        headers: { origin: "http://localhost:5173" },
      }),
      env,
    );

    expect(response.status).toBe(204);
    expect(response.headers.get("access-control-allow-origin")).toBe("http://localhost:5173");
    expect(response.headers.get("access-control-allow-headers")).toBe(
      "Authorization, Content-Type",
    );
  });

  it("does not grant CORS access to unconfigured origins", async () => {
    const response = await worker.fetch(
      new Request("https://relay.example/sendDeviceCommand", {
        method: "OPTIONS",
        headers: { origin: "https://untrusted.example" },
      }),
      env,
    );

    expect(response.status).toBe(204);
    expect(response.headers.get("access-control-allow-origin")).toBeNull();
  });

  it("allows preflight requests for a configured production origin", async () => {
    const response = await worker.fetch(
      new Request("https://relay.example/sendDeviceCommand", {
        method: "OPTIONS",
        headers: { origin: "https://phoneguard.example.com" },
      }),
      env,
    );

    expect(response.headers.get("access-control-allow-origin")).toBe(
      "https://phoneguard.example.com",
    );
  });
});
