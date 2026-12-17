# PHONEGUARD
## Project Development Documentation & Implementation Guidelines

**Project:** PhoneGuard  
**Platform:** Android  
**Language:** Kotlin  
**UI Framework:** Jetpack Compose  
**IDE:** Visual Studio Code  
**Backend:** Firebase  
**Authentication:** Firebase Authentication (Email and Password)  
**Development approach:** Step-by-step, modular, free-first architecture  
**Application ID:** `com.phoneguard.app`

---

# 1. PROJECT OVERVIEW

PhoneGuard is an Android anti-theft and phone recovery application designed to help users protect, locate and recover their registered Android devices.

The application should allow a user to create an account, register multiple Android devices, monitor their protection status, locate a missing device when possible, and remotely trigger an alarm to help recover it.

The application should be designed with a modern, professional interface and reliable Android-native functionality.

Email/password authentication and email verification are complete. Development priority is now the recovery workflow: a multi-tab Android app for device enrollment and protection, plus a separate React web dashboard hosted on Vercel for owners to locate and manage a missing phone.

## Main objectives

1. Authenticate owners securely and associate each Android app installation with the correct account.
2. Show device enrollment, protection, location and command status in a three-tab Android experience.
3. Give owners a separate web dashboard to select a device and request Lost Mode, location updates and an alarm.
4. Keep location sharing explicit, visible, time-stamped and limited to the period the owner has activated Lost Mode.
5. Protect owner accounts and remote commands; never trust a device identifier or device password supplied by a client as proof of ownership.
6. Clearly communicate that standard Android apps cannot prevent power-off, volume changes, force-stop, uninstall or loss of network/GPS.

---

# 2. CURRENT DEVELOPMENT ENVIRONMENT

The project is being developed on Windows using Visual Studio Code.

### Hardware and software

- Operating system: Windows 11.
- RAM: 8 GB.
- Storage: 256 GB.
- Editor: Visual Studio Code.
- Java: Eclipse Temurin OpenJDK 17.
- Android SDK: `C:\android`.
- Android platform: API 36 installed.
- Android Build Tools: 36.1.0 installed.
- Android Platform Tools: 37.0.3 installed.
- Testing device: Infinix Hot 40i.
- USB debugging: Enabled.
- ADB device connection: Working.

The physical Android device should be used for testing whenever possible to conserve computer resources.

Do not unnecessarily require Android Studio installation.

---

# 3. EXISTING PROJECT STRUCTURE

Project location:

`C:\Users\Studyroom\Desktop\PhoneGuard`

Application ID:

`com.phoneguard.app`

Namespace:

`com.phoneguard.app`

Minimum SDK:

`26`

Target SDK currently configured:

`36`

Compile SDK currently configured:

`36`

Java version:

`17`

The project was generated using the Android command-line tools and already uses Jetpack Compose.

Existing project structure includes:

```text
PhoneGuard/
│
├── app/
│   ├── src/
│   │   └── main/
│   │       ├── kotlin/
│   │       │   └── com/
│   │       │       └── phoneguard/
│   │       │           └── app/
│   │       │               ├── MainActivity.kt
│   │       │               ├── Navigation.kt
│   │       │               ├── data/
│   │       │               │   └── DefaultDataRepository.kt
│   │       │               └── ui/
│   │       │                   └── main/
│   │       │                       ├── MainScreen.kt
│   │       │                       └── MainScreenViewModel.kt
│   │       │
│   │       ├── res/
│   │       └── AndroidManifest.xml
│   │
│   └── build.gradle.kts
│
├── gradle/
│   └── libs.versions.toml
│
├── build.gradle.kts
├── settings.gradle.kts
└── gradlew
```

This is an indicative structure. Inspect the actual project before creating, moving or deleting files.

---

# 4. EXISTING CONFIGURATION

## Top-level build.gradle.kts

The current top-level Gradle file is:

```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
```

## app/build.gradle.kts

The current application-level Gradle file is:

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.phoneguard.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.phoneguard.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        aidl = false
        buildConfig = false
        shaders = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)

    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    debugImplementation(libs.androidx.compose.ui.tooling)

    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)

    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
}
```

Do not replace this configuration blindly.

Inspect `gradle/libs.versions.toml`, `settings.gradle.kts` and the existing Gradle plugin versions before adding dependencies.

Preserve compatible existing dependencies.

---

# 5. EXISTING SOURCE CODE

## MainActivity.kt

```kotlin
package com.phoneguard.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.phoneguard.app.ui.theme.PhoneGuardTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        setContent {
            PhoneGuardTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainNavigation()
                }
            }
        }
    }
}
```

## Navigation.kt

```kotlin
package com.phoneguard.app

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.phoneguard.app.ui.main.MainScreen

@Composable
fun MainNavigation() {
    val backStack = rememberNavBackStack(Main)

    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryProvider = entryProvider {
            entry<Main> {
                MainScreen(
                    onItemClick = { navKey ->
                        backStack.add(navKey)
                    }
                )
            }
        }
    )
}
```

Check the actual definitions of `Main` and any navigation keys elsewhere in the project before modifying navigation.

## MainScreenViewModel.kt

```kotlin
package com.phoneguard.app.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phoneguard.app.data.DataRepository
import com.phoneguard.app.ui.main.MainScreenUiState.Success
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class MainScreenViewModel(dataRepository: DataRepository) : ViewModel() {

    val uiState: StateFlow<MainScreenUiState> =
        dataRepository.data
            .map<List<String>, MainScreenUiState>(::Success)
            .catch { emit(MainScreenUiState.Error(it)) }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                MainScreenUiState.Loading
            )
}

sealed interface MainScreenUiState {
    object Loading : MainScreenUiState

    data class Error(val throwable: Throwable) : MainScreenUiState

    data class Success(val data: List<String>) : MainScreenUiState
}
```

## DefaultDataRepository.kt

```kotlin
package com.phoneguard.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

interface DataRepository {
    val data: Flow<List<String>>
}

class DefaultDataRepository : DataRepository {
    override val data: Flow<List<String>> = flow {
        emit(listOf("Android"))
    }
}
```

The existing MainScreen is a generated placeholder that displays sample greeting text and an OK button.

It is not the final application interface.

You may replace the placeholder implementation when the authentication flow is ready. Preserve the existing project structure where practical.

---

# 6. DESIGN SYSTEM

PhoneGuard should have a modern, professional security-app appearance.

## Brand colors

| Purpose | Color |
|---|---|
| Primary green | `#087A3E` |
| Dark green | `#065F32` |
| Navy | `#14213D` |
| White | `#FFFFFF` |
| Background | `#F7F9F8` |
| Alarm red | `#DC2626` |
| Secondary text | `#64748B` |
| Borders | `#E2E8F0` |

## Design requirements

- Light theme as the default.
- White backgrounds.
- Green primary buttons.
- Navy headings.
- Rounded input fields and cards.
- Consistent spacing.
- Modern typography.
- Professional icons.
- Clear validation messages.
- Responsive layouts for different Android screen sizes.
- Proper keyboard handling.
- Avoid unnecessary visual clutter.

Use Jetpack Compose Material 3.

Do not use emojis as substitutes for important application icons.

The Login and Register screens must look like part of the same application.

---

# 7. AUTHENTICATION REQUIREMENTS

Authentication is the immediate development priority.

Use Firebase Authentication with email and password.

The initial architecture must avoid paid Firebase services.

## 7.1 Login screen

The Login screen must contain:

1. PhoneGuard logo or shield icon.
2. PhoneGuard application name.
3. Welcome-back heading.
4. Email address input.
5. Password input.
6. Show/hide password functionality.
7. Forgot password link.
8. Login button.
9. Link to the registration screen.
10. Loading indicator during authentication.
11. Clear error messages.

### Login behavior

When a user submits the form:

- Validate the email format.
- Ensure the password is not empty.
- Prevent repeated submissions while loading.
- Authenticate using Firebase Authentication.
- Display meaningful authentication errors.
- Check email verification status.
- If the email is not verified, show a verification message and provide an option to resend the verification email.
- Do not allow unverified users to access protected application features.
- Navigate to the dashboard after successful authentication and verification.

Do not store passwords locally.

## 7.2 Registration screen

The registration screen must contain:

1. PhoneGuard branding.
2. Full name input.
3. Email address input.
4. Password input.
5. Confirm password input.
6. Show/hide password functionality.
7. Create Account button.
8. Link to Login.

### Registration validation

Validate:

- Full name is not empty.
- Email format is valid.
- Password meets the configured security requirements.
- Password confirmation matches.
- Required fields are completed.

Prevent duplicate submissions.

### Registration behavior

1. Create a Firebase Authentication account.
2. Send an email verification message.
3. Create a user profile document in Firestore.
4. Store the user's UID, name, email and account creation timestamp.
5. Display a message asking the user to verify their email.
6. Do not open the dashboard until verification is successful.

If profile creation fails after account creation, handle the partially completed registration safely and provide a recoverable retry path. Do not silently leave inconsistent account data.

## 7.3 Forgot password

Implement Firebase's password reset email functionality.

The user should enter their email address and receive a password reset message.

Display clear success and failure messages without exposing sensitive account information.

## 7.4 Logout

Users must be able to log out securely.

Clear local authentication state and return to the Login screen.

## 7.5 Session management

When the application starts:

- Check the current Firebase Authentication session.
- Check whether the current user's email is verified.
- If the user is authenticated and verified, open the dashboard.
- If the user is unauthenticated, open Login.
- If the account is unverified, show the verification flow.

Do not show the Login screen unnecessarily on every app launch.

---

# 8. FIREBASE CONFIGURATION

Use Firebase Authentication and Cloud Firestore.

Firebase Cloud Messaging is used for remote device commands through a trusted Cloudflare Worker relay.

### Initial Firebase services

| Service | Purpose |
|---|---|
| Firebase Authentication | Email/password login and registration |
| Cloud Firestore | User profiles and device records |
| Firebase Cloud Messaging | Targeted remote commands and notifications |

### Important restrictions

- Use Firebase's free-first approach.
- Do not require paid Cloud Functions or a Firebase Blaze upgrade for the core command path. Review any alternative relay's plan limits, quotas and costs before deploying it.
- Do not require a Blaze billing upgrade for the initial implementation.
- Do not use SMS authentication.
- Never expose service-account credentials in the Android application or source control. The relay's key is stored only as an encrypted Cloudflare Worker secret.
- Do not rely on insecure Firestore rules.

Use the official Firebase Android SDK and a compatible Firebase dependency-management approach.

Inspect the current Gradle version catalog before modifying Gradle files.

Use compatible dependency versions instead of guessing.

### Firebase setup instructions

If Firebase has not been configured:

1. Explain how to create a Firebase project.
2. Explain how to register the Android application using `com.phoneguard.app`.
3. Explain how to download `google-services.json`.
4. Explain exactly where to place the file.
5. Explain how to enable Email/Password authentication.
6. Explain how to create a Firestore database.
7. Explain how to configure secure Firestore rules.

Do not assume the user has already completed these steps.

Never commit `google-services.json` or other configuration files containing sensitive project information to a public repository without considering their security implications.

The Android client stores each profile at `users/{Firebase Authentication UID}`.
Before testing registration, publish the ownership rules in the root
`firestore.rules` file from Firebase Console's Firestore Rules editor. The rules
must restrict profile and device access to the authenticated owner.

---

# 9. FIRESTORE DATA STRUCTURE

Use the Firebase Authentication UID as the owner identifier.

Suggested structure:

```text
users/
    {uid}/
        fullName
        email
        createdAt
        accountStatus

        devices/
            {deviceId}/
                deviceName
                manufacturer
                model
                androidVersion
                deviceId
                registeredAt
                lastSeen
                isProtected
                isOnline
                locationLatitude
                locationLongitude
                locationUpdatedAt
                locationPermissionGranted
                notificationPermissionGranted
                fcmToken
```

The structure may be refined during implementation.

### Security rules

A user must only access their own profile and registered devices.

Do not trust a device ID supplied by the client as proof of ownership.

Validate ownership through Firebase Authentication and secure Firestore rules.

Remote device commands must later be protected against unauthorized access and replay.

---

# 10. MULTIPLE DEVICE SUPPORT

One account must support multiple registered Android devices.

For example:

- Phone 1: Infinix Hot 40i.
- Phone 2: Samsung Galaxy.
- Phone 3: Tecno device.

The account owner should be able to see all registered devices.

Each device must have its own:

- Unique device record.
- Device name.
- Manufacturer and model.
- Registration timestamp.
- Last-seen timestamp.
- Protection status.
- Location status.
- Notification token where available.

Users must be able to select a device before issuing remote commands.

Never assume that a command should target every registered device.

The device identity design must prevent accidental registration collisions and unauthorized device takeover.

### Current implementation

- The signed-in user can register the current app installation, choose a device name, and remove linked devices from the dashboard.
- PhoneGuard stores a random installation UUID in the app's no-backup storage; it does not use an IMEI, serial number, or hardware identifier.
- Device records are scoped to `users/{uid}/devices/{installationId}` and the existing owner-only Firestore rules apply.
- Online status is not shown because background heartbeats are not implemented; `lastSeen` currently reflects the last registration.
- Location updates are user-triggered while the app is open. The app explains the purpose before asking for coarse or fine location permission. It first checks whether Android's Location setting is on; when it is off, the update stops with an explicit "Location is turned off" message and an on-card action that opens the phone's location settings. When Location is on, it requests a high-accuracy fix, retries with balanced power accuracy, then falls back to Android's cached last-known fix, always preserving the original capture time. Saved fixes older than two minutes are reported as cached with their age in minutes.
- The Lost Mode foreground service performs the same Location-setting check before requesting updates. When Location is off it stops tracking, keeps the error visible in the notification, and reports Lost Mode inactive to the dashboard instead of silently never reporting.
- The dashboard labels saved coordinates as a last known location and shows when they were recorded.
- The Android dashboard has Home, Devices and Account tabs. Lost Mode can share location from an explicitly opted-in device through a visible foreground service.
- The Cloudflare Worker relay is deployed at `https://phoneguard-command-relay.kiprotichlevy0.workers.dev`; the Android debug APK has been built with this exact URL. Browser CORS is configured for local Vite development only. Real phone delivery still requires an enrolled, online test device.

---

# 11. DEVELOPMENT ROADMAP

Authentication is complete. Continue with the recovery workflow in small, testable phases.

## Phase 1: Android device setup and protection

- Keep the three-tab Android navigation: Home, Devices and Account.
- On enrollment, show the phone manufacturer and model and let the owner assign a recognizable device name.
- Continue using the random app-installation UUID. Do not promise or collect IMEI/serial numbers as they are restricted or unavailable to ordinary apps on modern Android.
- Add device-level opt-in and explain required location, notification and background-location permissions before activation.
- Do not add a separate device password as the authorization mechanism. The signed-in owner account and server-side ownership checks authorize management. If a separate device credential is later required, design secure server-side verification and rate limiting first; never store or transmit a plaintext password.

## Phase 2: Location reliability and Lost Mode

- DONE: When the user requests location, try for a fresh high-accuracy fix; retry balanced power accuracy; then use a cached fix only when available and preserve its original capture time. Detect the Android Location toggle being off and route the owner to the phone's location settings.
- DONE: Theft Mode (`start_theft_mode`) starts location tracking at roughly 5-second intervals, starts the alarm at maximum alarm-stream volume, and also locks the screen when remote screen lock is enabled. Each component failure is acknowledged with its own reason so the dashboard shows exactly what ran.
- DONE: While the alarm sounds, PhoneGuard raises the alarm stream to its maximum and watches Android's volume setting; any alarm-volume reduction is reset to maximum for as long as the alarm plays.
- DONE: The Lost Mode and alarm notifications no longer offer a stop action. Stopping Lost Mode, the alarm or Remote Protection, or signing out while either is active on the phone requires re-entering this PhoneGuard account's email and password, which must resolve to the same owner UID.
- DONE: A boot receiver resumes the alarm and location tracking after the phone restarts while Theft Mode is active, retrying briefly if Android defers foreground service starts. Force-stopped apps cannot resume; document that limitation.
- DONE: The Android Devices tab separates roles. This phone's card keeps only owner actions (update location, Theft Mode toggle, Remote Protection and screen-lock setup, verified alarm stop). Other enrolled phones show consolidated remote actions: report lost (`start_theft_mode`), mark recovered (`stop_theft_mode`) and an optional screen lock. The app sends only consolidated Theft Mode commands; granular Lost Mode/alarm commands remain supported by the relay for compatibility.
- DONE: Devices report battery level (`batteryLevel`, 0-100) at registration and with every location write, including Lost Mode pings. Both the Android device card and the web dashboard show it.
- Display the timestamp and identify old coordinates as last known, never as live.
- Keep Lost Mode location sharing visible, opt-in and active only while Lost Mode is enabled. Android, GPS, permissions, power and connectivity can interrupt updates.
- Test on the Infinix Hot 40i with Location enabled, app permissions granted, and both indoor/outdoor conditions. Verify the timestamp reflects the actual fix time.

## Phase 3: Deploy and verify the command relay

- The Android app's target-specific alarm and Lost Mode command controls and the Cloudflare Worker relay are implemented and deployed. Its endpoint is `https://phoneguard-command-relay.kiprotichlevy0.workers.dev`.
- Worker tests and type checking pass. The deployed endpoint rejects unsigned requests; actual authenticated FCM delivery and phone acknowledgment still require an enrolled online test device.
- Keep the dedicated service-account credentials only in Wrangler secrets. Never paste or commit a private key. The previously exposed key must be revoked; do not use or share it again.
- Android builds default to the deployed HTTPS Worker origin. Override it only when building against a different relay:

  ```powershell
  .\gradlew.bat assembleDebug "-PPHONEGUARD_COMMAND_WORKER_URL=https://your-worker.example.workers.dev"
  ```

- The URL is non-secret public configuration. An APK installed before this default was added must be rebuilt and reinstalled; deploying the Worker alone does not update an already installed APK.
- Browser requests require the exact web origin to be included in `WEB_ALLOWED_ORIGINS` in `worker/wrangler.toml`; local Vite development origins have been deployed. Add the final Vercel domain and redeploy after the dashboard domain exists.
- Install the configured APK on an enrolled target device and test command recording, FCM delivery, device acknowledgment and failure cases. FCM acceptance does not guarantee delivery.

## Phase 4: React web dashboard on Vercel

- A separate React/Vite web client now exists in `web/`. It supports verified account sign-in, owner-scoped device listing, last-known location with timestamp, Lost Mode/alarm requests, recovery requests and recent command-state updates.
- Use Firebase Authentication for owner identity and call a trusted server endpoint/Worker for commands. Enforce ownership and protection opt-in on the server for every command; never put service-account secrets in React/Vercel client-side environment variables.
- The owner signs in and selects one device; reporting it lost requests Lost Mode and alarm sequentially. On recovery, the owner requests alarm and Lost Mode stop. Partial failures are reported. Do not submit a raw device password to the web app. Require deliberate confirmation before these multi-action operations.
- DONE: The dashboard subscribes to live device and command documents, so Theft Mode location pings appear without a refresh. While Theft Mode is active the location card is labeled `LIVE LOCATION · THEFT MODE ACTIVE`; otherwise it stays `LAST KNOWN LOCATION` with its timestamp.
- Show command status as queued, sent to FCM, delivered/failed when acknowledged, and distinguish command acceptance from device execution.
- Configure Vercel environment variables only for public Firebase client configuration and the Worker URL. Keep privileged credentials in Wrangler secrets. Vercel project/domain configuration remains to be completed.

## Phase 5: Optional managed-device research

The current target is ordinary, personally owned Android phones. Do not promise that PhoneGuard can prevent shutdown, volume changes, force-stop, uninstall, permission revocation or network/GPS loss. Consumer apps cannot reliably override those operating-system controls. A separate Android Enterprise/device-owner product would require managed-device provisioning and explicit user approval; do not silently change the target or introduce kiosk/device-admin behavior.

PhoneGuard's optional consumer screen lock uses Android's force-lock device-administrator policy only. The owner must explicitly activate it in Android, set a secure PIN/pattern/password, and separately enable remote screen lock in PhoneGuard. Remote lock may lock the screen; it cannot change credentials, unlock the phone, prevent shutdown, or guarantee recovery. Explain how to disable the feature and revoke the Android administrator permission. Do not implement kiosk/device-owner controls for this consumer-phone target.

## Phase 6: Security, reliability and release checks

Test:

- Owner authentication and verified sessions on Android and web.
- Multiple devices.
- Device ownership.
- Remote command authorization, acknowledgement and duplicate/replay handling.
- Location permissions.
- Alarm behavior, including full alarm volume and the volume-reset guard during Theft Mode.
- Owner email-and-password verification before any phone-side stop of Lost Mode, the alarm, Remote Protection or sign-out.
- Reboot resume of the alarm and location tracking while Theft Mode is active.
- Lost/recovered transitions.
- Network interruptions.
- Firebase security rules.

Use WorkManager for deferrable work. Use foreground services only when justified and compliant with Android requirements. Respect battery restrictions, notification permissions, background execution limits and user consent.

---

# 12. ANDROID PLATFORM LIMITATIONS

PhoneGuard must be designed around real Android operating-system restrictions.

Never promise functionality Android does not allow.

Examples:

1. A fully powered-off device cannot provide live GPS updates.
2. A device without network connectivity cannot receive ordinary remote commands.
3. Android may restrict background execution.
4. Users may force-stop or uninstall the application.
5. System permissions can be revoked.
6. Battery exhaustion prevents the app from running.
7. Some device manufacturers impose aggressive battery optimization.
8. An application cannot guarantee that its alarm will bypass every system-level restriction.
9. Boot receivers and foreground services must comply with current Android platform policies.

Do not attempt to bypass Android security, user consent or device-owner restrictions.

If a requested feature is technically restricted, explain the limitation and propose a legitimate alternative.

---

# 13. ARCHITECTURE AND CODE QUALITY

Use a maintainable architecture.

Recommended separation:

```text
com.phoneguard.app/
│
├── MainActivity.kt
├── Navigation.kt
│
├── core/
│   ├── common/
│   ├── security/
│   └── util/
│
├── data/
│   ├── model/
│   ├── repository/
│   ├── local/
│   └── remote/
│
├── domain/
│   ├── model/
│   └── usecase/
│
├── ui/
│   ├── theme/
│   ├── components/
│   ├── auth/
│   │   ├── login/
│   │   ├── register/
│   │   └── verification/
│   ├── dashboard/
│   ├── devices/
│   ├── location/
│   └── settings/
│
├── service/
│
└── receiver/
```

This is a target architecture, not a reason to reorganize everything immediately.

### Development requirements

- Use Kotlin.
- Use Jetpack Compose.
- Use Material 3.
- Use Kotlin coroutines and Flow where appropriate.
- Use ViewModels for UI state.
- Use repositories for data access.
- Use dependency injection only when it provides a clear benefit.
- Avoid putting all application logic inside Composable functions.
- Avoid unnecessarily complicated abstractions.
- Keep files organized.
- Use meaningful names.
- Handle exceptions.
- Include loading, success and error states.
- Keep authentication logic separate from UI code.
- Use secure data access patterns.

---

# 14. NAVIGATION REQUIREMENTS

Implement navigation for:

1. Login.
2. Registration.
3. Email verification.
4. Forgot password.
5. Signed-in Android shell with Home, Devices and Account tabs.
6. Device details/actions within the Devices tab.
7. Account settings.
8. A separate React web dashboard on Vercel (not an Android navigation route).

Use the existing Navigation 3 setup if compatible.

Inspect existing navigation key definitions before changing navigation.

Authentication routes must not be accessible as protected screens after successful authentication unless intentionally requested.

The user should not be able to access the dashboard without a valid verified account.

---

# 15. DEVELOPMENT WORKFLOW FOR CLAUDE CODE

This section is particularly important.

The project owner is learning Android development and wants clear, controlled implementation.

Claude Code must follow these rules:

### Rule 1: Inspect before changing

Before making modifications:

- Inspect the project directory.
- Inspect the Gradle files.
- Inspect `libs.versions.toml`.
- Inspect existing Kotlin files.
- Inspect navigation definitions.
- Inspect AndroidManifest.xml.
- Identify existing dependencies.

Do not assume the project is identical to a standard Android Studio template.

### Rule 2: Work in small phases

Authentication is complete. Continue with the recovery workflow in the order documented in Section 11. Do not claim cloud commands work until the Worker is deployed and an APK has been built with its URL.

### Rule 3: Preserve working code

Do not delete or rewrite existing project files unnecessarily.

When changing a file, understand its existing purpose and dependencies.

### Rule 4: Provide complete files

Whenever providing a replacement Kotlin file, provide the entire file.

Do not provide disconnected snippets that require the beginner to guess where they belong.

### Rule 5: Explain file locations

For every new or modified file, state its exact project-relative location.

Example:

`app/src/main/kotlin/com/phoneguard/app/ui/auth/login/LoginScreen.kt`

### Rule 6: Explain commands

When giving terminal commands:

- State which terminal to use.
- State the project directory.
- Give the exact command.
- Explain what successful output should look like.

Prefer Windows-compatible commands.

### Rule 7: Test after each meaningful change

After completing a phase:

1. Run Gradle build.
2. Resolve compilation errors.
3. Install the APK on the connected Infinix Hot 40i.
4. Test the feature.
5. Confirm the feature works before continuing.

Do not claim a feature is working merely because code has been generated.

### Rule 8: Avoid unnecessary dependencies

The laptop has limited RAM and storage.

Use lightweight dependencies and avoid unnecessary libraries.

Do not introduce a complicated architecture or dependency injection framework without a clear reason.

### Rule 9: Ask for configuration when needed

If Firebase configuration is missing, explain the required steps.

Do not fabricate Firebase project IDs, API keys, service credentials or configuration files.

### Rule 10: Maintain documentation

Maintain a `PROJECT_STATUS.md` file documenting:

- Completed features.
- Current implementation phase.
- Files created.
- Files modified.
- Dependencies added.
- Outstanding issues.
- Commands used.
- Next development step.

Update it after each completed phase.

---

# 16. CURRENT DEVELOPMENT PRIORITY

Authentication, device registration, explicit location updates, Lost Mode/alarm services, the Android three-tab shell, the deployed command relay and the first web dashboard implementation are present.

The next step is to configure the dashboard's Firebase Authorized Domain, add its final domain to the Worker CORS allowlist, and deploy to Vercel. Then validate with a physical enrolled phone. Do not ask the owner to share service-account keys in chat or commit them.

---

# 17. COMPLETION CRITERIA FOR PHASE 1

**Status: Complete.** The criteria below record the authentication milestone; they are not the current development task.

Authentication is complete only when:

- A new user can register.
- A verification email is sent.
- User profile data is saved.
- The user can verify their email.
- A verified user can log in.
- An unverified user cannot access the dashboard.
- An existing user can log in again.
- Password reset works.
- Logout works.
- Authentication state survives application restarts.
- The application builds successfully.
- The application runs on the physical Infinix Hot 40i.

---

# 18. FINAL INSTRUCTIONS

Claude Code should act as a careful Android development partner.

Prioritize correctness, maintainability, security and working functionality over speed.

Do not generate the entire application in one attempt.

Do not skip Firebase configuration.

Do not invent successful test results.

Do not introduce paid Firebase services without first explaining the cost and obtaining approval.

Do not change the application ID or package namespace.

Do not replace Kotlin with Java, Flutter or React Native.

Do not start with debugging unrelated problems.

Authentication and email verification are complete. Continue developing the core PhoneGuard recovery workflow and keep the Android and web command paths owner-authenticated.

**Project owner requirement:** Provide clear explanations, complete replacement files, exact file locations and one manageable development step at a time.
