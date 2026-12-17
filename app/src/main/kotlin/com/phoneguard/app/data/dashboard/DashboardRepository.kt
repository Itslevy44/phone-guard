package com.phoneguard.app.data.dashboard

import java.util.Date

data class RegisteredDevice(
  val id: String,
  val name: String,
  val manufacturer: String?,
  val model: String?,
  val isOnline: Boolean?,
  val isProtected: Boolean?,
  val lastSeen: Date?,
  val isThisDevice: Boolean = false,
  val lastLocation: DeviceLocation? = null,
  val locationUpdatedAt: Date? = null,
  val remoteProtectionEnabled: Boolean = false,
  val remoteLockEnabled: Boolean = false,
  val isAlarmActive: Boolean = false,
  val isLostModeActive: Boolean = false,
  val batteryLevel: Int? = null,
)

data class DeviceLocation(
  val latitude: Double,
  val longitude: Double,
  val capturedAt: Date? = null,
)

enum class DeviceCommand(val wireValue: String) {
  START_THEFT_MODE("start_theft_mode"),
  STOP_THEFT_MODE("stop_theft_mode"),
  START_LOST_MODE("start_lost_mode"),
  STOP_LOST_MODE("stop_lost_mode"),
  LOCK_SCREEN("lock_screen"),
  TRIGGER_ALARM("trigger_alarm"),
  STOP_ALARM("stop_alarm"),
}

interface DashboardRepository {
  suspend fun getDevices(userId: String): List<RegisteredDevice>

  suspend fun registerThisDevice(userId: String, deviceName: String): RegisteredDevice

  suspend fun removeDevice(userId: String, deviceId: String)

  suspend fun saveCurrentDeviceLocation(userId: String, location: DeviceLocation)

  suspend fun setRemoteProtectionEnabled(userId: String, enabled: Boolean)

  suspend fun setRemoteLockEnabled(userId: String, enabled: Boolean)

  suspend fun sendDeviceCommand(
    deviceId: String,
    command: DeviceCommand,
  ): String

  suspend fun saveMessagingTokenForCurrentUser(token: String)

  suspend fun setAlarmActive(userId: String, isActive: Boolean)

  suspend fun setLostModeActive(userId: String, isActive: Boolean)
}
