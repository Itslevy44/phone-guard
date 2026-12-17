package com.phoneguard.app.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phoneguard.app.data.auth.AuthRepository
import com.phoneguard.app.data.dashboard.CurrentLocationProvider
import com.phoneguard.app.data.dashboard.DashboardRepository
import com.phoneguard.app.data.dashboard.DeviceLocation
import com.phoneguard.app.data.dashboard.DeviceCommand
import com.phoneguard.app.data.dashboard.LocationServicesDisabledException
import com.phoneguard.app.data.dashboard.RegisteredDevice
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface MainScreenUiState {
  data object Loading : MainScreenUiState
  data class Error(val message: String) : MainScreenUiState
  data class Success(val devices: List<RegisteredDevice>) : MainScreenUiState
}

class MainScreenViewModel(
  private val dashboardRepository: DashboardRepository,
  private val currentLocationProvider: CurrentLocationProvider,
  private val authRepository: AuthRepository,
) : ViewModel() {
  private val mutableUiState = MutableStateFlow<MainScreenUiState>(MainScreenUiState.Loading)
  val uiState: StateFlow<MainScreenUiState> = mutableUiState.asStateFlow()
  private val mutableActionState = MutableStateFlow(DeviceActionUiState())
  val actionState: StateFlow<DeviceActionUiState> = mutableActionState.asStateFlow()
  private var loadedUserId: String? = null

  fun loadDevices(userId: String, forceRefresh: Boolean = false) {
    if (
      !forceRefresh &&
        loadedUserId == userId &&
        mutableUiState.value !is MainScreenUiState.Error
    ) {
      return
    }

    loadedUserId = userId
    mutableUiState.value = MainScreenUiState.Loading
    viewModelScope.launch {
      try {
        mutableUiState.value = MainScreenUiState.Success(dashboardRepository.getDevices(userId))
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        mutableUiState.value =
          MainScreenUiState.Error(
            exception.message?.takeIf(String::isNotBlank)
              ?: "Could not load your devices. Check your connection and try again."
          )
      }
    }
  }

  fun registerThisDevice(userId: String, deviceName: String) {
    val name = deviceName.trim()
    when {
      name.isBlank() -> {
        mutableActionState.value =
          DeviceActionUiState(message = "Enter a name for this device.", isError = true)
        return
      }
      name.length > MAX_DEVICE_NAME_LENGTH -> {
        mutableActionState.value =
          DeviceActionUiState(
            message = "Device name must be $MAX_DEVICE_NAME_LENGTH characters or fewer.",
            isError = true,
          )
        return
      }
      mutableActionState.value.isBusy -> return
    }

    mutableActionState.value = DeviceActionUiState(isRegistering = true)
    viewModelScope.launch {
      try {
        dashboardRepository.registerThisDevice(userId, name)
        mutableActionState.value =
          DeviceActionUiState(message = "This device is registered to your account.")
        loadDevices(userId, forceRefresh = true)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        mutableActionState.value =
          DeviceActionUiState(
            message =
              exception.message?.takeIf(String::isNotBlank)
                ?: "Could not register this device. Check your connection and try again.",
            isError = true,
          )
      }
    }
  }

  fun removeDevice(userId: String, deviceId: String) {
    if (mutableActionState.value.isBusy) return

    mutableActionState.value = DeviceActionUiState(removingDeviceId = deviceId)
    viewModelScope.launch {
      try {
        dashboardRepository.removeDevice(userId, deviceId)
        mutableActionState.value = DeviceActionUiState(message = "Device removed from your account.")
        loadDevices(userId, forceRefresh = true)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        mutableActionState.value =
          DeviceActionUiState(
            message =
              exception.message?.takeIf(String::isNotBlank)
                ?: "Could not remove this device. Check your connection and try again.",
            isError = true,
          )
      }
    }
  }

  fun updateCurrentDeviceLocation(userId: String) {
    if (mutableActionState.value.isBusy) return

    mutableActionState.value = DeviceActionUiState(isUpdatingLocation = true)
    viewModelScope.launch {
      try {
        val location =
          currentLocationProvider.getCurrentLocation()
            ?: throw IllegalStateException(NO_LOCATION_FIX_MESSAGE)
        dashboardRepository.saveCurrentDeviceLocation(userId, location)
        mutableActionState.value =
          DeviceActionUiState(message = locationSavedMessage(location))
        loadDevices(userId, forceRefresh = true)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: SecurityException) {
        mutableActionState.value =
          DeviceActionUiState(
            message = "Location permission is needed to update this phone's location.",
            isError = true,
          )
      } catch (exception: LocationServicesDisabledException) {
        mutableActionState.value =
          DeviceActionUiState(
            message = exception.message ?: LOCATION_DISABLED_MESSAGE,
            isError = true,
            showLocationSettingsAction = true,
          )
      } catch (exception: Exception) {
        mutableActionState.value =
          DeviceActionUiState(
            message =
              exception.message?.takeIf(String::isNotBlank)
                ?: "Could not update this phone's location. Check your connection and try again.",
            isError = true,
          )
      }
    }
  }

  fun reportLocationPermissionDenied() {
    if (!mutableActionState.value.isBusy) {
      mutableActionState.value =
        DeviceActionUiState(
          message = "Location permission was not granted. Allow it in app settings to update location.",
          isError = true,
        )
    }
  }

  fun reportLostModePermissionDenied() {
    if (!mutableActionState.value.isBusy) {
      mutableActionState.value =
        DeviceActionUiState(
          message =
            "Lost Mode needs location permission and notification permission so tracking stays visible.",
          isError = true,
        )
    }
  }

  fun setRemoteProtectionEnabled(
    userId: String,
    enabled: Boolean,
    onSuccess: (() -> Unit)? = null,
  ) {
    if (mutableActionState.value.isBusy) return
    mutableActionState.value = DeviceActionUiState(isUpdatingRemoteProtection = true)
    viewModelScope.launch {
      try {
        dashboardRepository.setRemoteProtectionEnabled(userId, enabled)
        mutableActionState.value =
          DeviceActionUiState(
            message =
              if (enabled) "Remote protection is enabled on this phone."
              else "Remote protection is disabled on this phone.",
          )
        onSuccess?.invoke()
        loadDevices(userId, forceRefresh = true)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        mutableActionState.value =
          DeviceActionUiState(
            message =
              exception.message?.takeIf(String::isNotBlank)
                ?: "Could not update remote protection. Check your connection and try again.",
            isError = true,
          )
      }
    }
  }

  fun setRemoteLockEnabled(userId: String, enabled: Boolean) {
    if (mutableActionState.value.isBusy) return
    mutableActionState.value = DeviceActionUiState(isUpdatingRemoteProtection = true)
    viewModelScope.launch {
      try {
        dashboardRepository.setRemoteLockEnabled(userId, enabled)
        mutableActionState.value =
          DeviceActionUiState(
            message =
              if (enabled) "Remote screen lock is enabled on this phone."
              else "Remote screen lock requests are disabled.",
          )
        loadDevices(userId, forceRefresh = true)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        mutableActionState.value =
          DeviceActionUiState(
            message =
              exception.message?.takeIf(String::isNotBlank)
                ?: "Could not update remote screen lock. Check your connection and try again.",
            isError = true,
          )
      }
    }
  }

  fun reportScreenLockAdminDenied() {
    if (!mutableActionState.value.isBusy) {
      mutableActionState.value =
        DeviceActionUiState(
          message = "Android screen-lock administrator access was not enabled.",
          isError = true,
        )
    }
  }

  fun setCurrentDeviceLostModeActive(userId: String, isActive: Boolean) {
    viewModelScope.launch {
      try {
        dashboardRepository.setLostModeActive(userId, isActive)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        mutableActionState.value =
          DeviceActionUiState(
            message =
              exception.message?.takeIf(String::isNotBlank)
                ?: "Lost Mode is running, but its status could not be saved.",
            isError = true,
          )
      }
    }
  }

  fun setAlarmActive(userId: String, isActive: Boolean) {
    viewModelScope.launch {
      try {
        dashboardRepository.setAlarmActive(userId, isActive)
        loadDevices(userId, forceRefresh = true)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        mutableActionState.value =
          DeviceActionUiState(
            message =
              exception.message?.takeIf(String::isNotBlank)
                ?: "Alarm status changed, but its status could not be saved.",
            isError = true,
          )
      }
    }
  }

  fun sendDeviceCommand(deviceId: String, command: DeviceCommand) {
    if (mutableActionState.value.isBusy) return
    mutableActionState.value =
      DeviceActionUiState(sendingCommandDeviceId = deviceId, sendingCommand = command)
    viewModelScope.launch {
      try {
        dashboardRepository.sendDeviceCommand(deviceId, command)
        mutableActionState.value =
          DeviceActionUiState(
            message =
              "Firebase accepted the command. Waiting for the target phone; delivery is not guaranteed.",
          )
        loadedUserId?.let { loadDevices(it, forceRefresh = true) }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        mutableActionState.value =
          DeviceActionUiState(
            message =
              exception.message?.takeIf(String::isNotBlank)
                ?: "Could not send the command. Check your connection and try again.",
            isError = true,
          )
      }
    }
  }

  fun verifyOwnerAndRun(
    userId: String,
    email: String,
    password: String,
    actionLabel: String,
    onVerified: () -> Unit,
  ) {
    if (mutableActionState.value.isBusy) return

    val trimmedEmail = email.trim()
    if (trimmedEmail.isBlank() || password.isBlank()) {
      mutableActionState.value =
        DeviceActionUiState(
          message = "Enter this phone's PhoneGuard account email and password to continue.",
          isError = true,
        )
      return
    }

    mutableActionState.value = DeviceActionUiState(isVerifyingOwner = true)
    viewModelScope.launch {
      try {
        val account = authRepository.signIn(trimmedEmail, password)
        if (account.uid != userId) {
          error("Those credentials belong to a different PhoneGuard account.")
        }
        onVerified()
        mutableActionState.value = DeviceActionUiState(message = "Owner verified. $actionLabel")
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        mutableActionState.value =
          DeviceActionUiState(
            message =
              exception.message?.takeIf(String::isNotBlank)
                ?: "Could not verify the owner account. Check the email and password, then try again.",
            isError = true,
          )
      }
    }
  }

  fun clearActionMessage() {
    if (!mutableActionState.value.isBusy) mutableActionState.value = DeviceActionUiState()
  }

  data class DeviceActionUiState(
    val isRegistering: Boolean = false,
    val removingDeviceId: String? = null,
    val isUpdatingLocation: Boolean = false,
    val isUpdatingRemoteProtection: Boolean = false,
    val sendingCommandDeviceId: String? = null,
    val sendingCommand: DeviceCommand? = null,
    val message: String? = null,
    val isError: Boolean = false,
    val showLocationSettingsAction: Boolean = false,
    val isVerifyingOwner: Boolean = false,
  ) {
    val isBusy: Boolean
      get() =
        isRegistering ||
          removingDeviceId != null ||
          isUpdatingLocation ||
          isUpdatingRemoteProtection ||
          sendingCommandDeviceId != null ||
          isVerifyingOwner
  }

  private fun locationSavedMessage(location: DeviceLocation): String {
    val capturedAt = location.capturedAt ?: return "Location updated for this device."
    val ageMinutes = ((Date().time - capturedAt.time) / MILLIS_PER_MINUTE).coerceAtLeast(0)
    return if (ageMinutes <= RECENT_LOCATION_MAX_AGE_MINUTES) {
      "Location updated for this device."
    } else {
      "Location updated from the phone's last cached fix ($ageMinutes minutes old). " +
        "Stay outdoors or near a window and tap Update location again for a fresh GPS reading."
    }
  }

  private companion object {
    const val MAX_DEVICE_NAME_LENGTH = 40
    const val MILLIS_PER_MINUTE = 60_000L
    const val RECENT_LOCATION_MAX_AGE_MINUTES = 2L
    const val LOCATION_DISABLED_MESSAGE =
      "Location is turned off on this phone. Turn on Location in the phone's quick settings " +
        "or location settings, then tap Update location again."
    const val NO_LOCATION_FIX_MESSAGE =
      "PhoneGuard could not get a location yet. Keep Location on, allow PhoneGuard location " +
        "access, and try again outdoors or where the phone can reach a GPS or network signal."
  }
}
