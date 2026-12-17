package com.phoneguard.app.ui.main

import com.phoneguard.app.data.auth.AuthAccount
import com.phoneguard.app.data.auth.AuthRepository
import com.phoneguard.app.data.auth.RegistrationOutcome
import com.phoneguard.app.data.dashboard.DashboardRepository
import com.phoneguard.app.data.dashboard.CurrentLocationProvider
import com.phoneguard.app.data.dashboard.DeviceCommand
import com.phoneguard.app.data.dashboard.DeviceLocation
import com.phoneguard.app.data.dashboard.LocationServicesDisabledException
import com.phoneguard.app.data.dashboard.RegisteredDevice
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainScreenViewModelTest {
  private val dispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun viewModel(
    devices: suspend () -> List<RegisteredDevice> = { emptyList() },
    location: DeviceLocation? = null,
    authRepository: FakeAuthRepository = FakeAuthRepository(),
  ): MainScreenViewModel =
    MainScreenViewModel(
      FakeDashboardRepository(result = devices),
      CurrentLocationProvider { location ?: throw LocationServicesDisabledException("unused") },
      authRepository,
    )

  @Test
  fun loadDevices_emitsSuccess() = runTest(dispatcher) {
    val device = RegisteredDevice("phone-1", "My phone", "Infinix", "Hot 40i", true, true, null)
    val testViewModel = viewModel(devices = { listOf(device) })

    testViewModel.loadDevices("user-1")
    advanceUntilIdle()

    assertEquals(MainScreenUiState.Success(listOf(device)), testViewModel.uiState.value)
  }

  @Test
  fun loadDevices_emitsErrorWhenRepositoryFails() = runTest(dispatcher) {
    val testViewModel =
      viewModel(
        devices = { throw IllegalStateException("Firestore unavailable") },
        location = DeviceLocation(1.0, 1.0),
      )

    testViewModel.loadDevices("user-1")
    advanceUntilIdle()

    val state = testViewModel.uiState.value
    assertTrue(state is MainScreenUiState.Error)
    assertEquals("Firestore unavailable", (state as MainScreenUiState.Error).message)
  }

  @Test
  fun registerThisDevice_rejectsBlankName() = runTest(dispatcher) {
    val testViewModel = viewModel()

    testViewModel.registerThisDevice("user-1", "   ")

    assertTrue(testViewModel.actionState.value.isError)
    assertEquals("Enter a name for this device.", testViewModel.actionState.value.message)
  }

  @Test
  fun registerThisDevice_registersAndRefreshesDeviceList() = runTest(dispatcher) {
    val device = RegisteredDevice("phone-1", "My phone", "Infinix", "Hot 40i", true, false, null)
    val repository =
      FakeDashboardRepository(result = { listOf(device) }, registeredDevice = device)
    val testViewModel =
      MainScreenViewModel(
        repository,
        CurrentLocationProvider { DeviceLocation(1.0, 1.0) },
        FakeAuthRepository(),
      )

    testViewModel.registerThisDevice("user-1", "  My phone  ")
    advanceUntilIdle()

    assertEquals("user-1" to "My phone", repository.registeredWith)
    assertEquals(
      "This device is registered to your account.",
      testViewModel.actionState.value.message,
    )
    assertEquals(MainScreenUiState.Success(listOf(device)), testViewModel.uiState.value)
  }

  @Test
  fun removeDevice_removesAndRefreshesDeviceList() = runTest(dispatcher) {
    val repository = FakeDashboardRepository { emptyList() }
    val testViewModel =
      MainScreenViewModel(repository, CurrentLocationProvider { DeviceLocation(1.0, 1.0) }, FakeAuthRepository())

    testViewModel.removeDevice("user-1", "phone-1")
    advanceUntilIdle()

    assertEquals("user-1" to "phone-1", repository.removed)
    assertEquals(
      "Device removed from your account.",
      testViewModel.actionState.value.message,
    )
    assertEquals(MainScreenUiState.Success(emptyList()), testViewModel.uiState.value)
  }

  @Test
  fun updateCurrentDeviceLocation_savesAndRefreshesLocation() = runTest(dispatcher) {
    val location = DeviceLocation(37.421998, -122.084, Date(System.currentTimeMillis() - 1_000L))
    val repository = FakeDashboardRepository { emptyList() }
    val testViewModel =
      MainScreenViewModel(repository, CurrentLocationProvider { location }, FakeAuthRepository())

    testViewModel.updateCurrentDeviceLocation("user-1")
    advanceUntilIdle()

    assertEquals("user-1" to location, repository.savedLocation)
    assertEquals("Location updated for this device.", testViewModel.actionState.value.message)
    assertEquals(MainScreenUiState.Success(emptyList()), testViewModel.uiState.value)
  }

  @Test
  fun updateCurrentDeviceLocation_labelsCachedFixWithItsAge() = runTest(dispatcher) {
    val staleLocation =
      DeviceLocation(37.421998, -122.084, Date(System.currentTimeMillis() - 31 * 60_000L))
    val repository = FakeDashboardRepository { emptyList() }
    val testViewModel =
      MainScreenViewModel(repository, CurrentLocationProvider { staleLocation }, FakeAuthRepository())

    testViewModel.updateCurrentDeviceLocation("user-1")
    advanceUntilIdle()

    assertEquals("user-1" to staleLocation, repository.savedLocation)
    val message = testViewModel.actionState.value.message.orEmpty()
    assertTrue(message.startsWith("Location updated from the phone's last cached fix ("))
    assertTrue(message.contains("minutes old)."))
    assertTrue(message.contains("tap Update location again"))
  }

  @Test
  fun updateCurrentDeviceLocation_reportsLocationServicesDisabledWithSettingsAction() =
    runTest(dispatcher) {
      val testViewModel =
        MainScreenViewModel(
          FakeDashboardRepository { emptyList() },
          CurrentLocationProvider {
            throw LocationServicesDisabledException("Location is turned off on this phone.")
          },
          FakeAuthRepository(),
        )

      testViewModel.updateCurrentDeviceLocation("user-1")
      advanceUntilIdle()

      assertTrue(testViewModel.actionState.value.isError)
      assertTrue(testViewModel.actionState.value.showLocationSettingsAction)
      assertEquals(
        "Location is turned off on this phone.",
        testViewModel.actionState.value.message,
      )
    }

  @Test
  fun updateCurrentDeviceLocation_reportsUnavailableLocation() = runTest(dispatcher) {
    val testViewModel =
      MainScreenViewModel(
        FakeDashboardRepository { emptyList() },
        CurrentLocationProvider { null },
        FakeAuthRepository(),
      )

    testViewModel.updateCurrentDeviceLocation("user-1")
    advanceUntilIdle()

    assertTrue(testViewModel.actionState.value.isError)
    assertEquals(
      "PhoneGuard could not get a location yet. Keep Location on, allow PhoneGuard location " +
        "access, and try again outdoors or where the phone can reach a GPS or network signal.",
      testViewModel.actionState.value.message,
    )
  }

  @Test
  fun verifyOwnerAndRun_rejectsBlankCredentials() = runTest(dispatcher) {
    val testViewModel = viewModel()
    var ran = false

    testViewModel.verifyOwnerAndRun("user-1", "  ", "", "Lost Mode is stopping.") { ran = true }

    assertTrue(!ran)
    assertTrue(testViewModel.actionState.value.isError)
    assertEquals(
      "Enter this phone's PhoneGuard account email and password to continue.",
      testViewModel.actionState.value.message,
    )
  }

  @Test
  fun verifyOwnerAndRun_runsProtectedActionAfterMatchingAccount() = runTest(dispatcher) {
    val authRepository = FakeAuthRepository(signedInUid = "user-1")
    val testViewModel =
      MainScreenViewModel(
        FakeDashboardRepository { emptyList() },
        CurrentLocationProvider { DeviceLocation(1.0, 1.0) },
        authRepository,
      )
    var ran = false

    testViewModel.verifyOwnerAndRun(
      "user-1",
      " owner@example.com ",
      "secret",
      "The alarm on this phone is stopping.",
    ) { ran = true }
    advanceUntilIdle()

    assertTrue(ran)
    assertEquals("owner@example.com" to "secret", authRepository.signedInWith)
    assertEquals(
      "Owner verified. The alarm on this phone is stopping.",
      testViewModel.actionState.value.message,
    )
  }

  @Test
  fun verifyOwnerAndRun_rejectsCredentialsFromAnotherAccount() = runTest(dispatcher) {
    val testViewModel =
      MainScreenViewModel(
        FakeDashboardRepository { emptyList() },
        CurrentLocationProvider { DeviceLocation(1.0, 1.0) },
        FakeAuthRepository(signedInUid = "user-2"),
      )
    var ran = false

    testViewModel.verifyOwnerAndRun("user-1", "other@example.com", "secret", "Stopping.") { ran = true }
    advanceUntilIdle()

    assertTrue(!ran)
    assertTrue(testViewModel.actionState.value.isError)
    assertEquals(
      "Those credentials belong to a different PhoneGuard account.",
      testViewModel.actionState.value.message,
    )
  }

  @Test
  fun verifyOwnerAndRun_reportsSignInFailure() = runTest(dispatcher) {
    val testViewModel =
      MainScreenViewModel(
        FakeDashboardRepository { emptyList() },
        CurrentLocationProvider { DeviceLocation(1.0, 1.0) },
        FakeAuthRepository(signInError = IllegalStateException("The password is invalid.")),
      )
    var ran = false

    testViewModel.verifyOwnerAndRun("user-1", "owner@example.com", "wrong", "Stopping.") { ran = true }
    advanceUntilIdle()

    assertTrue(!ran)
    assertTrue(testViewModel.actionState.value.isError)
    assertEquals("The password is invalid.", testViewModel.actionState.value.message)
  }

  @Test
  fun setRemoteProtectionEnabled_persistsAndRefreshes() = runTest(dispatcher) {
    val repository = FakeDashboardRepository { emptyList() }
    val testViewModel =
      MainScreenViewModel(repository, CurrentLocationProvider { DeviceLocation(1.0, 1.0) }, FakeAuthRepository())
    var succeeded = false

    testViewModel.setRemoteProtectionEnabled("user-1", true) { succeeded = true }
    advanceUntilIdle()

    assertEquals("user-1" to true, repository.remoteProtection)
    assertTrue(succeeded)
    assertEquals(MainScreenUiState.Success(emptyList()), testViewModel.uiState.value)
  }

  @Test
  fun setRemoteLockEnabled_persistsAndRefreshes() = runTest(dispatcher) {
    val repository = FakeDashboardRepository { emptyList() }
    val testViewModel =
      MainScreenViewModel(repository, CurrentLocationProvider { DeviceLocation(1.0, 1.0) }, FakeAuthRepository())

    testViewModel.setRemoteLockEnabled("user-1", true)
    advanceUntilIdle()

    assertEquals("user-1" to true, repository.remoteLock)
    assertEquals(
      "Remote screen lock is enabled on this phone.",
      testViewModel.actionState.value.message,
    )
  }

  @Test
  fun sendDeviceCommand_reportsFcmAcceptance() = runTest(dispatcher) {
    val repository = FakeDashboardRepository { emptyList() }
    val testViewModel =
      MainScreenViewModel(repository, CurrentLocationProvider { DeviceLocation(1.0, 1.0) }, FakeAuthRepository())

    testViewModel.sendDeviceCommand("phone-2", DeviceCommand.TRIGGER_ALARM)
    advanceUntilIdle()

    assertEquals("phone-2" to DeviceCommand.TRIGGER_ALARM, repository.sentCommand)
    assertEquals(
      "Firebase accepted the command. Waiting for the target phone; delivery is not guaranteed.",
      testViewModel.actionState.value.message,
    )
  }
}

private class FakeAuthRepository(
  private val signedInUid: String = "user-1",
  private val signInError: Exception? = null,
) : AuthRepository {
  var signedInWith: Pair<String, String>? = null
    private set

  override suspend fun currentAccount(): AuthAccount =
    AuthAccount(signedInUid, "owner@example.com", "Owner", emailVerified = true)

  override suspend fun signIn(email: String, password: String): AuthAccount {
    signedInWith = email to password
    signInError?.let { throw it }
    return AuthAccount(signedInUid, email, "Owner", emailVerified = true)
  }

  override suspend fun register(
    fullName: String,
    email: String,
    password: String,
  ): RegistrationOutcome = error("Registration is not used by these tests.")

  override suspend fun saveProfile(fullName: String): AuthAccount =
    error("Profile saving is not used by these tests.")

  override suspend fun updateProfile(fullName: String): AuthAccount =
    AuthAccount(signedInUid, "owner@example.com", fullName.trim(), emailVerified = true)

  override suspend fun changePassword(currentPassword: String, newPassword: String) = Unit

  override suspend fun resendVerification() = Unit

  override suspend fun sendPasswordReset(email: String) = Unit

  override suspend fun signOut() = Unit
}

private class FakeDashboardRepository(
  private val registeredDevice: RegisteredDevice? = null,
  private val result: suspend () -> List<RegisteredDevice>,
) : DashboardRepository {
  var registeredWith: Pair<String, String>? = null
    private set
  var removed: Pair<String, String>? = null
    private set
  var savedLocation: Pair<String, DeviceLocation>? = null
    private set
  var remoteProtection: Pair<String, Boolean>? = null
    private set
  var remoteLock: Pair<String, Boolean>? = null
    private set
  var sentCommand: Pair<String, DeviceCommand>? = null
    private set

  override suspend fun getDevices(userId: String): List<RegisteredDevice> = result()

  override suspend fun registerThisDevice(
    userId: String,
    deviceName: String,
  ): RegisteredDevice {
    registeredWith = userId to deviceName
    return checkNotNull(registeredDevice)
  }

  override suspend fun removeDevice(userId: String, deviceId: String) {
    removed = userId to deviceId
  }

  override suspend fun saveCurrentDeviceLocation(userId: String, location: DeviceLocation) {
    savedLocation = userId to location
  }

  override suspend fun setRemoteProtectionEnabled(userId: String, enabled: Boolean) {
    remoteProtection = userId to enabled
  }

  override suspend fun setRemoteLockEnabled(userId: String, enabled: Boolean) {
    remoteLock = userId to enabled
  }

  override suspend fun sendDeviceCommand(deviceId: String, command: DeviceCommand): String {
    sentCommand = deviceId to command
    return "sent"
  }

  override suspend fun saveMessagingTokenForCurrentUser(token: String) = Unit

  override suspend fun setAlarmActive(userId: String, isActive: Boolean) = Unit

  override suspend fun setLostModeActive(userId: String, isActive: Boolean) = Unit
}
