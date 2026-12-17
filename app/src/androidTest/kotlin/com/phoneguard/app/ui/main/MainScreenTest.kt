package com.phoneguard.app.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.phoneguard.app.data.auth.AuthAccount
import com.phoneguard.app.data.auth.AuthRepository
import com.phoneguard.app.data.dashboard.CurrentLocationProvider
import com.phoneguard.app.data.dashboard.DashboardRepository
import com.phoneguard.app.data.dashboard.DeviceCommand
import com.phoneguard.app.data.dashboard.DeviceLocation
import com.phoneguard.app.data.dashboard.RegisteredDevice
import kotlinx.coroutines.delay
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** UI tests for [com.phoneguard.app.ui.main.MainScreen]. */
class MainScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Before
  fun setup() {
    val account = AuthAccount("test-user", "user@example.com", "Test User", emailVerified = true)
    composeTestRule.setContent {
      MainScreen(
        account = account,
        onLogout = {},
        viewModel = MainScreenViewModel(
          FakeDashboardRepository(),
          CurrentLocationProvider { null },
          FakeAuthRepository(),
        ),
      )
    }
  }

  @Test
  fun dashboardShowsProtectionAndEmptyDeviceState() {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithText("Protection not set up").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithText("Protection not set up").assertExists()
    composeTestRule.onNodeWithText("Hello, Test").assertExists()
    composeTestRule.onNodeWithText("Devices").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithText("No devices registered").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithText("My devices").assertExists()
    composeTestRule.onNodeWithText("No devices registered").assertExists()
    composeTestRule.onNodeWithText("Account").performClick()
    composeTestRule.onNodeWithText("user@example.com").assertExists()
  }
}

private class FakeDashboardRepository : DashboardRepository {
  override suspend fun getDevices(userId: String): List<RegisteredDevice> {
    delay(10)
    return emptyList()
  }

  override suspend fun registerThisDevice(
    userId: String,
    deviceName: String,
  ): RegisteredDevice = error("Not used by this test")

  override suspend fun removeDevice(userId: String, deviceId: String) {
    error("Not used by this test")
  }

  override suspend fun saveCurrentDeviceLocation(userId: String, location: DeviceLocation) {
    error("Not used by this test")
  }

  override suspend fun setRemoteProtectionEnabled(userId: String, enabled: Boolean) {
    error("Not used by this test")
  }

  override suspend fun setRemoteLockEnabled(userId: String, enabled: Boolean) {
    error("Not used by this test")
  }

  override suspend fun sendDeviceCommand(deviceId: String, command: DeviceCommand): String {
    error("Not used by this test")
  }

  override suspend fun saveMessagingTokenForCurrentUser(token: String) {
    error("Not used by this test")
  }

  override suspend fun setAlarmActive(userId: String, isActive: Boolean) {
    error("Not used by this test")
  }

  override suspend fun setLostModeActive(userId: String, isActive: Boolean) {
    error("Not used by this test")
  }
}

private class FakeAuthRepository : AuthRepository {
  override suspend fun currentAccount(): AuthAccount =
    AuthAccount("test-user", "user@example.com", "Test User", emailVerified = true)

  override suspend fun signIn(email: String, password: String): AuthAccount =
    currentAccount()

  override suspend fun register(
    fullName: String,
    email: String,
    password: String,
  ): com.phoneguard.app.data.auth.RegistrationOutcome =
    error("Not used by this test")

  override suspend fun saveProfile(fullName: String): AuthAccount =
    error("Not used by this test")

  override suspend fun updateProfile(fullName: String): AuthAccount =
    AuthAccount("test-user", "user@example.com", fullName.trim(), emailVerified = true)

  override suspend fun changePassword(currentPassword: String, newPassword: String) = Unit

  override suspend fun resendVerification() = Unit

  override suspend fun sendPasswordReset(email: String) = Unit

  override suspend fun signOut() = Unit
}
