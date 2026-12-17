export interface Device {
  id: string;
  deviceName: string;
  manufacturer: string;
  model: string;
  remoteProtectionEnabled: boolean;
  remoteLockEnabled: boolean;
  isLostModeActive: boolean;
  isAlarmActive: boolean;
  batteryLevel: number | null;
  locationLatitude: number | null;
  locationLongitude: number | null;
  locationUpdatedAt: Date | null;
  lastSeen: Date | null;
}

export interface RemoteCommand {
  id: string;
  command: string;
  status: string;
  issuedAt: Date | null;
  sentAt: Date | null;
  deliveredAt: Date | null;
  failedAt: Date | null;
  error: string | null;
}

export function asDate(value: unknown): Date | null {
  if (value instanceof Date) return value;
  if (typeof value === "string" || typeof value === "number") {
    const parsed = new Date(value);
    return Number.isNaN(parsed.getTime()) ? null : parsed;
  }
  if (value && typeof value === "object" && "toDate" in value) {
    const toDate = value.toDate;
    if (typeof toDate === "function") {
      const parsed: unknown = toDate.call(value);
      return parsed instanceof Date && !Number.isNaN(parsed.getTime()) ? parsed : null;
    }
  }
  return null;
}

export function formatDate(value: Date | null): string {
  if (!value) return "Not available";
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(value);
}

export function locationUrl(device: Pick<Device, "locationLatitude" | "locationLongitude">): string | null {
  const { locationLatitude: latitude, locationLongitude: longitude } = device;
  if (latitude === null || longitude === null) return null;
  if (!Number.isFinite(latitude) || !Number.isFinite(longitude)) return null;
  if (Math.abs(latitude) > 90 || Math.abs(longitude) > 180) return null;
  return `https://www.google.com/maps/search/?api=1&query=${latitude},${longitude}`;
}

export function commandStatusLabel(status: string): string {
  switch (status) {
    case "pending":
      return "Queued";
    case "sent_to_fcm":
      return "Sent to phone service";
    case "delivered":
      return "Delivered to phone";
    case "failed":
      return "Failed";
    default:
      return status.replaceAll("_", " ") || "Unknown";
  }
}

export function commandFailureReason(data: { error?: unknown; failureReason?: unknown }): string | null {
  if (typeof data.error === "string") return data.error;
  return typeof data.failureReason === "string" ? data.failureReason : null;
}

export function lostPhoneCommands(device: Pick<Device, "remoteLockEnabled">): string[] {
  return [
    "start_theft_mode",
    ...(device.remoteLockEnabled ? ["lock_screen"] : []),
  ];
}

export function batteryLabel(device: Pick<Device, "batteryLevel">): string {
  const level = device.batteryLevel;
  return typeof level === "number" && Number.isFinite(level)
    ? `Battery ${Math.round(level)}%`
    : "Battery unknown";
}

export function locationCardLabel(device: Pick<Device, "isLostModeActive">): string {
  return device.isLostModeActive ? "LIVE LOCATION · THEFT MODE ACTIVE" : "LAST KNOWN LOCATION";
}

export function errorMessage(error: unknown): string {
  if (error instanceof Error) return error.message;
  return "An unexpected error occurred.";
}
