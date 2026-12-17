package com.phoneguard.app.service

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.phoneguard.app.data.dashboard.DeviceCommand
import com.phoneguard.app.data.dashboard.FirebaseDashboardRepository
import com.phoneguard.app.data.dashboard.InstallationIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class PhoneGuardMessagingService : FirebaseMessagingService() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val firestore by lazy { FirebaseFirestore.getInstance() }

  override fun onNewToken(token: String) {
    serviceScope.launch {
      try {
        FirebaseDashboardRepository(applicationContext)
          .saveMessagingTokenForCurrentUser(token)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        Log.e(TAG, "Could not save refreshed messaging token; registration will retry.", exception)
      }
    }
  }

  override fun onMessageReceived(message: RemoteMessage) {
    val data = message.data
    val ownerUid = data[KEY_OWNER_UID] ?: return
    val deviceId = data[KEY_DEVICE_ID] ?: return
    val commandId = data[KEY_COMMAND_ID] ?: return
    val command = DeviceCommand.entries.firstOrNull { it.wireValue == data[KEY_COMMAND] }
    if (command == null) {
      serviceScope.launch {
        acknowledge(ownerUid, deviceId, commandId, "failed", "PhoneGuard does not support this command.")
      }
      return
    }

    serviceScope.launch {
      try {
        handleCommand(ownerUid, deviceId, commandId, command)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        Log.e(TAG, "Could not process remote device command.", exception)
        acknowledge(
          ownerUid,
          deviceId,
          commandId,
          "failed",
          exception.message?.takeIf(String::isNotBlank)
            ?: "The target phone could not process this command.",
        )
      }
    }
  }

  override fun onDestroy() {
    serviceScope.cancel()
    super.onDestroy()
  }

  private suspend fun handleCommand(
    ownerUid: String,
    deviceId: String,
    commandId: String,
    command: DeviceCommand,
  ) {
    // The FCM message was dispatched by the Worker only after it verified the owner's Firebase ID
    // token and confirmed device ownership in Firestore. We do not re-check FirebaseAuth here
    // because currentUser can be null when the app is backgrounded or the token has silently
    // expired — that check was wrongly blocking all remote commands on the enrolled phone.
    if (InstallationIdentity.get(applicationContext) != deviceId) {
      acknowledge(ownerUid, deviceId, commandId, "failed", "The command does not match this app installation.")
      return
    }

    val deviceRef = firestore.collection(USERS_COLLECTION)
      .document(ownerUid)
      .collection(DEVICES_COLLECTION)
      .document(deviceId)
    val device = deviceRef.get().await()
    if (!device.exists() || device.getString("installationId") != deviceId) {
      acknowledge(ownerUid, deviceId, commandId, "failed", "This installation is no longer registered.")
      return
    }
    if (
      command !in STOP_COMMANDS &&
        device.getBoolean("remoteProtectionEnabled") != true
    ) {
      acknowledge(ownerUid, deviceId, commandId, "failed", "Remote protection is not enabled on this phone.")
      return
    }
    if (command == DeviceCommand.LOCK_SCREEN && device.getBoolean("remoteLockEnabled") != true) {
      acknowledge(ownerUid, deviceId, commandId, "failed", "Remote screen lock is not enabled on this phone.")
      return
    }

    when (command) {
      DeviceCommand.START_THEFT_MODE -> {
        val startupFailures = mutableListOf<String>()
        var locationStarted = false
        var alarmStarted = false

        if (hasBackgroundLocationPermission()) {
          try {
            LostModeLocationService.startFromRemote(applicationContext, ownerUid)
            locationStarted = true
          } catch (exception: RuntimeException) {
            startupFailures +=
              "Location tracking could not start: " +
                (exception.message?.takeIf(String::isNotBlank) ?: "Android rejected the service start.")
          }
        } else {
          startupFailures +=
            "Allow all the time location access is required for remote location tracking."
        }

        try {
          AntiTheftAlarmService.start(applicationContext, ownerUid)
          alarmStarted = true
        } catch (exception: RuntimeException) {
          startupFailures +=
            "The alarm could not start: " +
              (exception.message?.takeIf(String::isNotBlank) ?: "Android rejected the service start.")
        }

        if (device.getBoolean("remoteLockEnabled") == true) {
          try {
            RemoteScreenLock.lockNow(applicationContext)
          } catch (exception: RuntimeException) {
            startupFailures +=
              "The screen lock could not run: " +
                (exception.message?.takeIf(String::isNotBlank)
                  ?: "PhoneGuard screen-lock access is not active on this phone.")
          }
        }

        if (startupFailures.isNotEmpty()) {
          val startedServices = mutableMapOf<String, Any>()
          if (locationStarted) startedServices["isLostModeActive"] = true
          if (alarmStarted) startedServices["isAlarmActive"] = true
          if (startedServices.isNotEmpty()) deviceRef.update(startedServices).await()
          acknowledge(
            ownerUid,
            deviceId,
            commandId,
            "failed",
            startupFailures.joinToString(" "),
          )
          return
        }
      }
      DeviceCommand.STOP_THEFT_MODE -> {
        AntiTheftAlarmService.stop(applicationContext, ownerUid)
        LostModeLocationService.stop(applicationContext)
      }
      DeviceCommand.START_LOST_MODE -> {
        if (!hasBackgroundLocationPermission()) {
          acknowledge(
            ownerUid,
            deviceId,
            commandId,
            "failed",
            "Allow all the time location access is required for remote Lost Mode.",
          )
          return
        }
        LostModeLocationService.startFromRemote(applicationContext, ownerUid)
      }
      DeviceCommand.STOP_LOST_MODE -> LostModeLocationService.stop(applicationContext)
      DeviceCommand.LOCK_SCREEN -> RemoteScreenLock.lockNow(applicationContext)
      DeviceCommand.TRIGGER_ALARM -> {
        AntiTheftAlarmService.start(applicationContext, ownerUid)
      }
      DeviceCommand.STOP_ALARM -> AntiTheftAlarmService.stop(applicationContext, ownerUid)
    }

    when (command) {
      DeviceCommand.START_THEFT_MODE -> deviceRef.update(
        mapOf(
          "isLostModeActive" to true,
          "isAlarmActive" to true,
        ),
      ).await()
      DeviceCommand.STOP_THEFT_MODE ->
        deviceRef.update(
          mapOf(
            "isLostModeActive" to false,
            "isAlarmActive" to false,
          ),
        ).await()
      DeviceCommand.START_LOST_MODE -> deviceRef.update("isLostModeActive", true).await()
      DeviceCommand.STOP_LOST_MODE -> deviceRef.update("isLostModeActive", false).await()
      DeviceCommand.LOCK_SCREEN -> Unit
      DeviceCommand.TRIGGER_ALARM -> Unit
      DeviceCommand.STOP_ALARM -> deviceRef.update("isAlarmActive", false).await()
    }
    acknowledge(ownerUid, deviceId, commandId, "delivered", null)
  }

  private suspend fun acknowledge(
    ownerUid: String,
    deviceId: String,
    commandId: String,
    status: String,
    failureReason: String?,
  ) {
    // Force-refresh the Firebase Auth token so the Firestore security rule passes even if the
    // token expired while the app was backgrounded. If the user is not signed in at all, skip.
    val auth = FirebaseAuth.getInstance()
    val user = auth.currentUser
    if (user == null || user.uid != ownerUid) {
      Log.w(TAG, "Cannot acknowledge command: no signed-in user matching $ownerUid")
      return
    }
    try {
      user.getIdToken(true).await() // force refresh
    } catch (exception: Exception) {
      Log.w(TAG, "Token refresh failed before acknowledge; proceeding anyway.", exception)
    }

    val commandRef =
      firestore.collection(USERS_COLLECTION)
        .document(ownerUid)
        .collection(DEVICES_COLLECTION)
        .document(deviceId)
        .collection(COMMANDS_COLLECTION)
        .document(commandId)
    val update = mutableMapOf<String, Any>(
      "status" to status,
      "completedAt" to FieldValue.serverTimestamp(),
    )
    if (failureReason != null) update["failureReason"] = failureReason
    commandRef.update(update).await()
  }

  private fun hasBackgroundLocationPermission(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
      checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

  private companion object {
    const val TAG = "PhoneGuardMessaging"
    const val KEY_OWNER_UID = "ownerUid"
    const val KEY_DEVICE_ID = "deviceId"
    const val KEY_COMMAND_ID = "commandId"
    const val KEY_COMMAND = "command"
    const val USERS_COLLECTION = "users"
    const val DEVICES_COLLECTION = "devices"
    const val COMMANDS_COLLECTION = "commands"
    val STOP_COMMANDS =
      setOf(
        DeviceCommand.STOP_THEFT_MODE,
        DeviceCommand.STOP_LOST_MODE,
        DeviceCommand.STOP_ALARM,
      )
  }
}
