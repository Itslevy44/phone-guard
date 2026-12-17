import { useEffect, useState, type FormEvent } from "react";
import {
  onAuthStateChanged,
  sendEmailVerification,
  sendPasswordResetEmail,
  signInWithEmailAndPassword,
  signOut,
  type User,
} from "firebase/auth";
import {
  collection,
  limit,
  onSnapshot,
  orderBy,
  query,
  type DocumentData,
} from "firebase/firestore";
import {
  auth,
  commandWorkerUrl,
  db,
  getFirebaseConfigError,
} from "./firebase";
import {
  asDate,
  commandFailureReason,
  commandStatusLabel,
  errorMessage,
  formatDate,
  lostPhoneCommands,
  locationUrl,
  locationCardLabel,
  batteryLabel,
  type Device,
  type RemoteCommand,
} from "./dashboard";
import { Logo } from "./Logo";

const configError = getFirebaseConfigError();

function mapDevice(id: string, data: DocumentData): Device {
  const latitude = data.locationLatitude;
  const longitude = data.locationLongitude;
  return {
    id,
    deviceName: typeof data.deviceName === "string" ? data.deviceName : "PhoneGuard device",
    manufacturer: typeof data.manufacturer === "string" ? data.manufacturer : "",
    model: typeof data.model === "string" ? data.model : "",
    remoteProtectionEnabled: data.remoteProtectionEnabled === true,
    remoteLockEnabled: data.remoteLockEnabled === true,
    isLostModeActive: data.isLostModeActive === true,
    isAlarmActive: data.isAlarmActive === true,
    batteryLevel: typeof data.batteryLevel === "number" ? data.batteryLevel : null,
    locationLatitude: typeof latitude === "number" ? latitude : null,
    locationLongitude: typeof longitude === "number" ? longitude : null,
    locationUpdatedAt: asDate(data.locationUpdatedAt),
    lastSeen: asDate(data.lastSeen),
  };
}

function mapCommand(id: string, data: DocumentData): RemoteCommand {
  return {
    id,
    command: typeof data.command === "string" ? data.command : "Unknown command",
    status: typeof data.status === "string" ? data.status : "unknown",
    issuedAt: asDate(data.issuedAt),
    sentAt: asDate(data.sentAt),
    deliveredAt: asDate(data.deliveredAt),
    failedAt: asDate(data.failedAt),
    error: commandFailureReason({ error: data.error, failureReason: data.failureReason }),
  };
}

function App() {
  const [user, setUser] = useState<User | null>(null);
  const [authLoading, setAuthLoading] = useState(true);
  const [emailVerified, setEmailVerified] = useState(false);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [authError, setAuthError] = useState("");
  const [devices, setDevices] = useState<Device[]>([]);
  const [selectedId, setSelectedId] = useState("");
  const [commands, setCommands] = useState<RemoteCommand[]>([]);
  const [loadingDevices, setLoadingDevices] = useState(false);
  const [dataError, setDataError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const [verificationSent, setVerificationSent] = useState(false);
  const [passwordResetSent, setPasswordResetSent] = useState(false);
  const [showLogin, setShowLogin] = useState(false);
  const [authFailures, setAuthFailures] = useState(0);
  const [lockedUntil, setLockedUntil] = useState(0);
  const isAuthLocked = Date.now() < lockedUntil;
  const lockoutSeconds = Math.ceil((lockedUntil - Date.now()) / 1000);

  useEffect(() => {
    if (!auth) {
      setAuthLoading(false);
      return;
    }
    return onAuthStateChanged(auth, (nextUser) => {
      setUser(nextUser);
      setEmailVerified(nextUser?.emailVerified === true);
      setDevices([]);
      setSelectedId("");
      setCommands([]);
      setAuthLoading(false);
    });
  }, []);

  useEffect(() => {
    if (!user || !emailVerified || !db) {
      setDevices([]);
      setSelectedId("");
      setLoadingDevices(false);
      return;
    }
    setLoadingDevices(true);
    setDataError("");
    const devicesQuery = query(collection(db, "users", user.uid, "devices"));
    return onSnapshot(
      devicesQuery,
      (snapshot) => {
        const nextDevices = snapshot.docs
          .map((document) => mapDevice(document.id, document.data()))
          .sort((left, right) => left.deviceName.localeCompare(right.deviceName));
        setDevices(nextDevices);
        setSelectedId((current) =>
          nextDevices.some((device) => device.id === current) ? current : nextDevices[0]?.id ?? "",
        );
        setLoadingDevices(false);
      },
      (error) => {
        setDataError(`Could not load your devices: ${error.message}`);
        setLoadingDevices(false);
      },
    );
  }, [emailVerified, user]);

  useEffect(() => {
    if (!user || !emailVerified || !db || !selectedId) {
      setCommands([]);
      return;
    }
    const commandsQuery = query(
      collection(db, "users", user.uid, "devices", selectedId, "commands"),
      orderBy("issuedAt", "desc"),
      limit(8),
    );
    return onSnapshot(
      commandsQuery,
      (snapshot) => setCommands(snapshot.docs.map((document) => mapCommand(document.id, document.data()))),
      (error) => setDataError(`Could not load command updates: ${error.message}`),
    );
  }, [emailVerified, selectedId, user]);

  const selectedDevice = devices.find((device) => device.id === selectedId) ?? null;

  async function handleSignIn(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setAuthError("");
    if (isAuthLocked) { setAuthError(`Too many failed attempts. Wait ${lockoutSeconds}s.`); return; }
    try {
      if (!auth) throw new Error("Firebase is not configured for this dashboard.");
      await signInWithEmailAndPassword(auth, email.trim(), password);
      setAuthFailures(0);
    } catch (error) {
      const failures = authFailures + 1;
      setAuthFailures(failures);
      if (failures >= 5) {
        setLockedUntil(Date.now() + 60_000);
        setAuthError("Too many failed attempts. Please wait 60 seconds before trying again.");
      } else {
        setAuthError(errorMessage(error));
      }
    }
  }

  async function handlePasswordReset() {
    setAuthError("");
    setPasswordResetSent(false);
    try {
      if (!auth) throw new Error("Firebase is not configured for this dashboard.");
      const cleanEmail = email.trim();
      if (!cleanEmail) throw new Error("Enter your account email first.");
      await sendPasswordResetEmail(auth, cleanEmail);
      setPasswordResetSent(true);
    } catch (error) {
      setAuthError(errorMessage(error));
    }
  }

  async function handleVerificationEmail() {
    if (!user) return;
    setAuthError("");
    try {
      if (!user) throw new Error("Sign in before requesting a verification email.");
      await sendEmailVerification(user);
      setVerificationSent(true);
    } catch (error) {
      setAuthError(errorMessage(error));
    }
  }

  async function refreshVerification() {
    if (!user) return;
    setAuthError("");
    try {
      if (!user || !auth) throw new Error("Sign in before refreshing email verification.");
      await user.reload();
      setEmailVerified(auth.currentUser?.emailVerified === true);
    } catch (error) {
      setAuthError(errorMessage(error));
    }
  }

  async function handleSignOut() {
    setAuthError("");
    try {
      if (!auth) throw new Error("Firebase is not configured for this dashboard.");
      await signOut(auth);
    } catch (error) {
      setAuthError(errorMessage(error));
    }
  }

  async function sendCommand(command: string): Promise<void> {
    if (!user || !selectedDevice) throw new Error("Select an enrolled device first.");
    if (!commandWorkerUrl) throw new Error("Remote commands are not configured for this dashboard.");
    const requiresProtection =
      command === "start_theft_mode" ||
      command === "start_lost_mode" ||
      command === "trigger_alarm";
    if (requiresProtection && !selectedDevice.remoteProtectionEnabled) {
      throw new Error("Remote Protection is not enabled on this device. Enable it in the Android app first.");
    }
    const token = await user.getIdToken();
    const response = await fetch(commandWorkerUrl.replace(/\/$/, "") + "/sendDeviceCommand", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ deviceId: selectedDevice.id, command }),
    });
    const body: unknown = await response.json().catch(() => null);
    if (!response.ok) {
      const message =
        body && typeof body === "object" && "message" in body && typeof body.message === "string"
          ? body.message
          : `Command request failed (HTTP ${response.status}).`;
      throw new Error(message);
    }
    setNotice(`${command.replaceAll("_", " ")} request accepted by the relay. Check command status below; this does not confirm the phone has executed it.`);
  }

  async function runCommands(commandsToSend: string[], label: string) {
    if (!selectedDevice) return;
    setBusy(true);
    setNotice("");
    setDataError("");
    let completed = 0;
    try {
      for (const command of commandsToSend) {
        await sendCommand(command);
        completed += 1;
      }
      setNotice(`${label} requests sent. Track each result below; delivery does not guarantee execution.`);
    } catch (error) {
      const detail = errorMessage(error);
      setDataError(
        completed > 0
          ? `${label}: ${completed} request(s) were accepted before an error: ${detail}`
          : detail,
      );
    } finally {
      setBusy(false);
    }
  }

  function reportLost() {
    if (!selectedDevice) return;
    if (window.confirm(`Report ${selectedDevice.deviceName} as lost? PhoneGuard will start Theft Mode, location tracking, and the alarm${selectedDevice.remoteLockEnabled ? ", then lock the screen" : ""}.`)) {
      void runCommands(lostPhoneCommands(selectedDevice), "Lost phone response");
    }
  }

  function markRecovered() {
    if (window.confirm(`Mark ${selectedDevice?.deviceName ?? "this phone"} as recovered? PhoneGuard will stop Theft Mode, location tracking, and the alarm.`)) {
      void runCommands(["stop_theft_mode"], "Recovery");
    }
  }

  if (configError) return <SetupRequired message={configError} />;
  if (authLoading) return <div className="screen-center"><span className="spinner" />Checking session…</div>;
  if (!user && !showLogin) {
    return <LandingPage onSignIn={() => setShowLogin(true)} />;
  }

  if (!user) {
    return (
      <main className="login-layout">
        <section className="login-brand">
          <Logo size={48} />
          <span className="eyebrow">PERSONAL DEVICE RECOVERY</span>
          <h1>Your phone.<br />Back in your hands.</h1>
          <p>Use your PhoneGuard account to check your enrolled devices and request a recovery response.</p>
          <div className="trust-note"><span className="status-dot" /> Owner access protected by Firebase sign-in</div>
        </section>
        <section className="login-panel">
          <div className="panel-kicker">PHONEGUARD DASHBOARD</div>
          <h2>Welcome back</h2>
          <p className="muted">Sign in with the account you use in the PhoneGuard app.</p>
          <form onSubmit={handleSignIn} className="form-stack">
            <label>Email address<input type="email" autoComplete="email" required value={email} onChange={(event) => setEmail(event.target.value)} /></label>
            <label>Password<input type="password" autoComplete="current-password" required value={password} onChange={(event) => setPassword(event.target.value)} /></label>
            {authError && <p className="inline-error" role="alert">{authError}</p>}
            {passwordResetSent && <p className="inline-success" role="status">If that account exists, Firebase has sent a password reset email.</p>}
            <button className="button button-primary full-width" type="submit" disabled={isAuthLocked}>Sign in securely <span aria-hidden="true">→</span></button>
          </form>
          <button className="text-button" type="button" onClick={() => void handlePasswordReset()}>Forgot password?</button>
          <p className="login-footnote">New accounts are created in the PhoneGuard app.</p>
        </section>
      </main>
    );
  }

  if (!emailVerified) {
    return (
      <main className="verify-panel">
        <Logo size={48} />
        <span className="eyebrow">ACCOUNT SECURITY</span>
        <h1>Verify your email</h1>
        <p className="muted">Please verify {user.email ?? "your email address"} before accessing device information.</p>
        {authError && <p className="inline-error" role="alert">{authError}</p>}
        {verificationSent && <p className="inline-success">Verification email sent. Check your inbox.</p>}
        <div className="button-row">
          <button className="button button-primary" onClick={() => void handleVerificationEmail()}>Send verification email</button>
          <button className="button button-secondary" onClick={() => void refreshVerification()}>I’ve verified</button>
          <button className="button button-quiet" onClick={() => void handleSignOut()}>Sign out</button>
        </div>
      </main>
    );
  }

  return (
    <div className="app-shell">
      <header className="topbar">
        <a className="brand" href="#" aria-label="PhoneGuard home"><Logo size={30} /><span>phoneguard<span className="brand-period">.</span></span></a>
        <div className="topbar-right">
          <span className="account-email">{user.email}</span>
          <button className="button button-quiet" onClick={() => void handleSignOut()}>Sign out</button>
        </div>
      </header>
      <main className="dashboard-main">
        <section className="welcome-row">
          <div><span className="eyebrow">RECOVERY DASHBOARD</span><h1>Good to have you here.</h1><p className="muted">Your enrolled devices, in one place.</p></div>
          <div className="secure-pill"><span className="status-dot" /> Secure owner session</div>
        </section>
        {(dataError || authError) && <div className="alert alert-error" role="alert">{dataError || authError}</div>}
        {notice && <div className="alert alert-info" role="status">{notice}</div>}
        <section className="device-section">
          <div className="section-heading"><div><span className="eyebrow">YOUR DEVICES</span><h2>Device overview</h2></div><span className="count-pill">{devices.length} {devices.length === 1 ? "device" : "devices"}</span></div>
          {loadingDevices ? <div className="empty-card"><span className="spinner" /> Loading enrolled devices…</div> : devices.length === 0 ? (
            <div className="empty-card"><div className="empty-icon">⌕</div><h3>No devices enrolled yet</h3><p>Sign in to the PhoneGuard Android app and register this phone to see it here.</p></div>
          ) : (
            <div className="dashboard-grid">
              <aside className="device-list" aria-label="Enrolled devices">
                {devices.map((device) => (
                  <button className={`device-list-item ${device.id === selectedId ? "selected" : ""}`} key={device.id} onClick={() => setSelectedId(device.id)}>
                    <span className="phone-icon">▯</span>
                    <span className="device-list-copy"><strong>{device.deviceName}</strong><small>{[device.manufacturer, device.model].filter(Boolean).join(" ") || "Android device"}</small></span>
                    <span className={`mini-dot ${device.remoteProtectionEnabled ? "green" : "gray"}`} title={device.remoteProtectionEnabled ? "Remote Protection enabled" : "Remote Protection disabled"} />
                  </button>
                ))}
              </aside>
              {selectedDevice && (
                <article className="device-card">
                  <div className="device-card-header">
                    <div className="device-title"><div className="device-illustration">▯</div><div><span className="eyebrow">REGISTERED PHONE</span><h2>{selectedDevice.deviceName}</h2><p>{[selectedDevice.manufacturer, selectedDevice.model].filter(Boolean).join(" · ") || "Android device"}</p></div></div>
                    <span className={`protection-badge ${selectedDevice.remoteProtectionEnabled ? "enabled" : "disabled"}`}><span className="mini-dot" />{selectedDevice.remoteProtectionEnabled ? "Protection enabled" : "Protection off"}</span>
                  </div>
                  <div className="state-strip">
                    <State value={selectedDevice.isLostModeActive} label="Lost Mode" />
                    <State value={selectedDevice.isAlarmActive} label="Alarm" />
                  </div>
                  <div className="location-card">
                    <div className="location-icon">⌖</div>
                    <div className="location-copy"><span className="eyebrow">{locationCardLabel(selectedDevice)}</span><strong>{selectedDevice.locationLatitude !== null && selectedDevice.locationLongitude !== null ? `${selectedDevice.locationLatitude.toFixed(5)}, ${selectedDevice.locationLongitude.toFixed(5)}` : "No location shared yet"}</strong><small>{selectedDevice.isLostModeActive ? "Live · updated " : "Updated "}{formatDate(selectedDevice.locationUpdatedAt)}</small></div>
                    {locationUrl(selectedDevice) && <a className="button button-secondary map-button" href={locationUrl(selectedDevice)!} target="_blank" rel="noreferrer">Open map <span aria-hidden="true">↗</span></a>}
                  </div>
                  <p className="last-seen">{batteryLabel(selectedDevice)} · Last registered with PhoneGuard: {formatDate(selectedDevice.lastSeen)}</p>
                  <div className="control-section">
                    <div className="control-heading"><div><h3>Recovery actions</h3><p>Requests are sent securely to the enrolled phone.</p></div><span className="relay-note">PHONE MUST BE ONLINE</span></div>
                    <div className="action-grid">
                      <button className="button button-danger" disabled={busy || !selectedDevice.remoteProtectionEnabled} onClick={reportLost}><span className="action-icon">!</span><span><strong>Report phone lost</strong><small>Theft Mode + location + alarm{selectedDevice.remoteLockEnabled ? " + screen lock" : ""}</small></span></button>
                      <button className="button button-secondary" disabled={busy} onClick={markRecovered}><span className="action-icon">✓</span><span><strong>Phone recovered</strong><small>Stop Theft Mode + alarm</small></span></button>
                      <button className="button button-secondary" disabled={busy || !selectedDevice.remoteProtectionEnabled} onClick={() => void runCommands(["trigger_alarm"], "Alarm")}><span className="action-icon">♫</span><span><strong>Trigger alarm</strong><small>Ring this phone</small></span></button>
                      {selectedDevice.remoteLockEnabled && <button className="button button-secondary" disabled={busy || !selectedDevice.remoteProtectionEnabled} onClick={() => void runCommands(["lock_screen"], "Screen lock")}><span className="action-icon">▣</span><span><strong>Lock screen</strong><small>Lock this phone now</small></span></button>}
                      <button className="button button-secondary" disabled={busy} onClick={() => void runCommands(["stop_alarm"], "Stop alarm")}><span className="action-icon">◼</span><span><strong>Stop alarm</strong><small>Silence the PhoneGuard alarm</small></span></button>
                    </div>
                    {!selectedDevice.remoteProtectionEnabled && <p className="hint">Enable Remote Protection in the PhoneGuard Android app before sending commands.</p>}
                    {!selectedDevice.remoteLockEnabled && <p className="hint">Remote screen lock is not configured. Enable it from the Android app first; it requires Android administrator consent and a secure screen PIN, pattern, or password.</p>}
                    {!commandWorkerUrl && <p className="hint">Set VITE_COMMAND_WORKER_URL to enable remote actions.</p>}
                  </div>
                  <div className="command-section">
                    <div className="control-heading"><div><h3>Recent command requests</h3><p>FCM acceptance is not proof of phone execution.</p></div><span className="count-pill">{commands.length}</span></div>
                    {commands.length === 0 ? <p className="no-commands">No remote commands recorded for this device.</p> : (
                      <ul className="command-list">
                        {commands.map((command) => (
                          <li key={command.id}><div><strong>{command.command.replaceAll("_", " ")}</strong><small>{formatDate(command.issuedAt)}</small>{command.error && <small className="command-error">{command.error}</small>}</div><span className={`command-status status-${command.status}`}>{commandStatusLabel(command.status)}</span></li>
                        ))}
                      </ul>
                    )}
                  </div>
                </article>
              )}
            </div>
          )}
        </section>
        <p className="safety-note"><strong>Android limitation:</strong> On ordinary phones, Android does not allow PhoneGuard to prevent power-off, volume changes, force-stop, or permission changes. Remote actions depend on network access, permissions, and the PhoneGuard service running.</p>
      </main>
      <footer className="footer"><span>PHONEGUARD <span className="brand-period">•</span> PERSONAL RECOVERY TOOLS</span><span>Location is shared by the enrolled device.</span></footer>
    </div>
  );
}

function State({ value, label }: { value: boolean; label: string }) {
  return <div className="state-cell"><span className={`mini-dot ${value ? "amber" : "gray"}`} /><span><small>{label}</small><strong>{value ? "Active" : "Inactive"}</strong></span></div>;
}

function SetupRequired({ message }: { message: string }) {
  return <main className="verify-panel"><Logo size={48} /><span className="eyebrow">SETUP REQUIRED</span><h1>Connect the dashboard</h1><p className="muted">{message}</p><p className="muted">See <code>web/README.md</code> for Firebase and Vercel configuration.</p></main>;
}

function LandingPage({ onSignIn }: { onSignIn: () => void }) {
  return (
    <div style={{ minHeight: "100vh", background: "#f5f6f4" }}>
      <header className="landing-topbar">
        <a className="brand" href="#" aria-label="PhoneGuard">
          <Logo size={30} />
          <span>phoneguard<span className="brand-period">.</span></span>
        </a>
        <button className="btn-signin" onClick={onSignIn}>Sign in</button>
      </header>

      <div className="landing">
        {/* Hero */}
        <section className="landing-hero">
          <Logo size={48} />
          <h1>Your phone.<br />Protected.</h1>
          <p>Free anti-theft protection for Android. Set up once, recover fast.</p>
        </section>

        {/* Download */}
        <section className="landing-section">
          <h2>Get the app</h2>
          <div className="download-box">
            <a
              className="button-download"
              href="https://github.com/itslevy44/phone-guard/releases/latest/download/app-debug.apk"
              target="_blank"
              rel="noreferrer"
            >
              ⬇ Download PhoneGuard APK
            </a>
            <p>Android 8.0 and above · Free · No subscription</p>
          </div>
        </section>

        {/* Setup steps */}
        <section className="landing-section">
          <h2>How to set up</h2>
          <div className="steps-list">
            {[
              { title: "Download and install the APK", detail: "Transfer to your Android phone and install it. You may need to allow installs from unknown sources." },
              { title: "Create an account and register your device", detail: "Open PhoneGuard, sign up, go to Devices and register this phone. Enable Remote Protection." },
              { title: "If your phone is stolen, come back here", detail: "Sign in to this dashboard and click Report phone lost. That's it." },
            ].map((s, i) => (
              <div className="step-row" key={i}>
                <div className="step-num">{i + 1}</div>
                <div className="step-text">
                  <strong>{s.title}</strong>
                  <p>{s.detail}</p>
                </div>
              </div>
            ))}
          </div>
        </section>

        {/* Recovery */}
        <section className="landing-section">
          <h2>If your phone is stolen</h2>
          <div className="recovery-list">
            {[
              { icon: "🌐", text: "Visit this website and sign in with your PhoneGuard account email and password." },
              { icon: "🚨", text: 'Click "Report phone lost" — the alarm starts immediately at full volume, the screen locks, and location tracking begins.' },
              { icon: "📍", text: "Watch the live location update every 5 seconds. Share it with the police to recover your phone." },
              { icon: "✅", text: 'Once recovered, click "Phone recovered" and enter your credentials on the phone to stop the alarm.' },
            ].map((item, i) => (
              <div className="recovery-item" key={i}>
                <span className="ri-icon">{item.icon}</span>
                <p>{item.text}</p>
              </div>
            ))}
          </div>
        </section>

        {/* Sign-in CTA */}
        <section className="signin-cta">
          <h2>Already registered?</h2>
          <p>Sign in to your owner dashboard to manage your devices and send recovery commands.</p>
          <button className="button-cta" onClick={onSignIn}>
            Sign in to dashboard →
          </button>
        </section>
      </div>
    </div>
  );
}

export default App;
