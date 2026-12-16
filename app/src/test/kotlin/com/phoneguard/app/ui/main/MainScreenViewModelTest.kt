package com.phoneguard.app.ui.main

import com.phoneguard.app.data.dashboard.DashboardRepository
import com.phoneguard.app.data.dashboard.CurrentLocationProvider
import com.phoneguard.app.data.dashboard.DeviceCommand
import com.phoneguard.app.data.dashboard.DeviceLocation
import com.phoneguard.app.data.dashboard.RegisteredDevice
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

  @Test
  fun loadDevices_emitsSuccess() = runTest(dispatcher) {
    val device = RegisteredDevice("phone-1", "My phone", "Infinix", "Hot 40i", true, true, null)
    val viewModel =
      MainScreenViewModel(FakeDashboardRepository { listOf(device) }, CurrentLocationProvider { null })

    viewModel.loadDevices("user-1")
    advanceUntilIdle()

    assertEquals(MainScreenUiState.Success(listOf(device)), viewModel.uiState.value)
  }

  @Test
  fun loadDevices_emitsErrorWhenRepositoryFails() = runTest(dispatcher) {
    val viewModel =
      MainScreenViewModel(
        FakeDashboardRepository { throw IllegalStateException("Firestore unavailable") },
        CurrentLocationProvider { null },
      )

    viewModel.loadDevices("user-1")
    advanceUntilIdle()

    val state = viewModel.uiState.value
    assertTrue(state is MainScreenUiState.Error)
    assertEquals("Firestore unavailable", (state as MainScreenUiState.Error).message)
  }

  @Test
  fun registerThisDevice_rejectsBlankName() = runTest(dispatcher) {
    val viewModel =
      MainScreenViewModel(FakeDashboardRepository { emptyList() }, CurrentLocationProvider { null })

    viewModel.registerThisDevice("user-1", "   ")

    assertTrue(viewModel.actionState.value.isError)
    assertEquals("Enter a name for this device.", viewModel.actionState.value.message)
  }

  @Test
  fun registerThisDevice_registersAndRefreshesDeviceList() = runTest(dispatcher) {
    val device = RegisteredDevice("phone-1", "My phone", "Infinix", "Hot 40i", true, false, null)
    val repository =
      FakeDashboardRepository(result = { listOf(device) }, registeredDevice = device)
    val viewModel = MainScreenViewModel(repository, CurrentLocationProvider { null })

    viewModel.registerThisDevice("user-1", "  My phone  ")
    advanceUntilIdle()

    assertEquals("user-1" to "My phone", repository.registeredWith)
    assertEquals("This device is registered to your account.", viewModel.actionState.value.message)
    assertEquals(MainScreenUiState.Success(listOf(device)), viewModel.uiState.value)
  }

  @Test
  fun removeDevice_removesAndRefreshesDeviceList() = runTest(dispatcher) {
    val repository = FakeDashboardRepository { emptyList() }
    val viewModel = MainScreenViewModel(repository, CurrentLocationProvider { null })

    viewModel.removeDevice("user-1", "phone-1")
    advanceUntilIdle()

    assertEquals("user-1" to "phone-1", repository.removed)
    assertEquals("Device removed from your account.", viewModel.actionState.value.message)
    assertEquals(MainScreenUiState.Success(emptyList()), viewModel.uiState.value)
  }

  @Test
  fun updateCurrentDeviceLocation_savesAndRefreshesLocation() = runTest(dispatcher) {
    val location = DeviceLocation(37.421998, -122.084)
    val repository = FakeDashboardRepository { emptyList() }
    val viewModel = MainScreenViewModel(repository, CurrentLocationProvider { location })

    viewModel.updateCurrentDeviceLocation("user-1")
    advanceUntilIdle()

    assertEquals("user-1" to location, repository.savedLocation)
    assertEquals(
      "Saved the latest available location. Check its timestamp; it may be cached.",
      viewModel.actionState.value.message,
    )
    assertEquals(MainScreenUiState.Success(emptyList()), viewModel.uiState.value)
  }

  @Test
  fun updateCurrentDeviceLocation_reportsUnavailableLocation() = runTest(dispatcher) {
    val viewModel = MainScreenViewModel(FakeDashboardRepository { emptyList() }, CurrentLocationProvider { null })

    viewModel.updateCurrentDeviceLocation("user-1")
    advanceUntilIdle()

    assertTrue(viewModel.actionState.value.isError)
    assertEquals(
      "No location fix is available yet. Turn on Location, allow PhoneGuard location access, and try again where the phone can receive a GPS or network signal.",
      viewModel.actionState.value.message,
    )
  }

  @Test
  fun setRemoteProtectionEnabled_persistsAndRefreshes() = runTest(dispatcher) {
    val repository = FakeDashboardRepository { emptyList() }
    val viewModel = MainScreenViewModel(repository, CurrentLocationProvider { null })
    var succeeded = false

    viewModel.setRemoteProtectionEnabled("user-1", true) { succeeded = true }
    advanceUntilIdle()

    assertEquals("user-1" to true, repository.remoteProtection)
    assertTrue(succeeded)
    assertEquals(MainScreenUiState.Success(emptyList()), viewModel.uiState.value)
  }

  @Test
  fun setRemoteLockEnabled_persistsAndRefreshes() = runTest(dispatcher) {
    val repository = FakeDashboardRepository { emptyList() }
    val viewModel = MainScreenViewModel(repository, CurrentLocationProvider { null })

    viewModel.setRemoteLockEnabled("user-1", true)
    advanceUntilIdle()

    assertEquals("user-1" to true, repository.remoteLock)
    assertEquals("Remote screen lock is enabled on this phone.", viewModel.actionState.value.message)
  }

  @Test
  fun sendDeviceCommand_reportsFcmAcceptance() = runTest(dispatcher) {
    val repository = FakeDashboardRepository { emptyList() }
    val viewModel = MainScreenViewModel(repository, CurrentLocationProvider { null })

    viewModel.sendDeviceCommand("phone-2", DeviceCommand.TRIGGER_ALARM)
    advanceUntilIdle()

    assertEquals("phone-2" to DeviceCommand.TRIGGER_ALARM, repository.sentCommand)
    assertEquals(
      "Firebase accepted the command. Waiting for the target phone; delivery is not guaranteed.",
      viewModel.actionState.value.message,
    )
  }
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
