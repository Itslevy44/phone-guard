import { describe, expect, it } from "vitest";
import {
  asDate,
  commandFailureReason,
  commandStatusLabel,
  locationUrl,
  locationCardLabel,
  batteryLabel,
  lostPhoneCommands,
} from "./dashboard";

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

  it("labels the location card as live while Theft Mode is active", () => {
    expect(locationCardLabel({ isLostModeActive: true })).toBe("LIVE LOCATION · THEFT MODE ACTIVE");
    expect(locationCardLabel({ isLostModeActive: false })).toBe("LAST KNOWN LOCATION");
  });

  it("reports the device battery level reported by the phone", () => {
    expect(batteryLabel({ batteryLevel: 87 })).toBe("Battery 87%");
    expect(batteryLabel({ batteryLevel: null })).toBe("Battery unknown");
    expect(batteryLabel({ batteryLevel: Number.NaN })).toBe("Battery unknown");
  });

  it("only requests screen lock in the lost-phone flow when the owner enabled it", () => {
    expect(lostPhoneCommands({ remoteLockEnabled: false })).toEqual([
      "start_theft_mode",
    ]);
    expect(lostPhoneCommands({ remoteLockEnabled: true })).toEqual([
      "start_theft_mode",
      "lock_screen",
    ]);
  });
});
