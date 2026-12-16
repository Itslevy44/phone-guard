import { describe, expect, it } from "vitest";
import { asDate, commandFailureReason, commandStatusLabel, locationUrl } from "./dashboard";

describe("dashboard formatting", () => {
  it("parses supported timestamp values and rejects invalid values", () => {
    expect(asDate("2026-03-10T12:00:00Z")?.toISOString()).toBe("2026-03-10T12:00:00.000Z");
    expect(asDate(Number.NaN)).toBeNull();
    expect(asDate(null)).toBeNull();
  });

  it("creates map links only for valid coordinates", () => {
    expect(locationUrl({ locationLatitude: 1.29, locationLongitude: 36.82 })).toContain(
      "query=1.29,36.82",
    );
    expect(locationUrl({ locationLatitude: 91, locationLongitude: 0 })).toBeNull();
    expect(locationUrl({ locationLatitude: null, locationLongitude: null })).toBeNull();
  });

  it("labels relay states without implying FCM acceptance means execution", () => {
    expect(commandStatusLabel("sent_to_fcm")).toBe("Sent to phone service");
    expect(commandStatusLabel("delivered")).toBe("Delivered to phone");
  });

  it("uses Android failureReason acknowledgements in command history", () => {
    expect(commandFailureReason({ error: undefined, failureReason: "Location permission denied" })).toBe(
      "Location permission denied",
    );
    expect(commandFailureReason({ error: "Relay failed", failureReason: "Android failed" })).toBe(
      "Relay failed",
    );
    expect(commandFailureReason({ error: null, failureReason: null })).toBeNull();
  });
});
