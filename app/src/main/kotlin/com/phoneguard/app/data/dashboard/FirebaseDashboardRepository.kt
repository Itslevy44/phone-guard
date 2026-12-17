package com.phoneguard.app.data.dashboard

import android.content.Context
import android.os.Build
import com.phoneguard.app.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class FirebaseDashboardRepository(
  context: Context,
  private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
) : DashboardRepository {
  private val appContext = context.applicationContext
  private val installationId: String by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    InstallationIdentity.get(appContext)
  }

  override suspend fun getDevices(userId: String): List<RegisteredDevice> {
    val snapshot =
      firestore.collection(USERS_COLLECTION)
        .document(userId)
        .collection(DEVICES_COLLECTION)
        .get()
        .await()

    return snapshot.documents.map { document ->
      RegisteredDevice(
        id = document.id,
        name = document.getString("deviceName")?.takeIf(String::isNotBlank) ?: "Android device",
        manufacturer = document.getString("manufacturer"),
        model = document.getString("model"),
        isOnline = document.getBoolean("isOnline"),
        isProtected = document.getBoolean("isProtected"),
        lastSeen = document.getTimestamp("lastSeen")?.toDate(),
        isThisDevice = document.getString("installationId") == installationId,
        lastLocation =
          document.getDouble("locationLatitude")?.let { latitude ->
            document.getDouble("locationLongitude")?.let { longitude ->
              DeviceLocation(
                latitude = latitude,
                longitude = longitude,
                capturedAt = document.getTimestamp("locationUpdatedAt")?.toDate(),
              )
            }
          },
        locationUpdatedAt = document.getTimestamp("locationUpdatedAt")?.toDate(),
        remoteProtectionEnabled = document.getBoolean("remoteProtectionEnabled") == true,
        remoteLockEnabled = document.getBoolean("remoteLockEnabled") == true,
        isAlarmActive = document.getBoolean("isAlarmActive") == true,
        isLostModeActive = document.getBoolean("isLostModeActive") == true,
        batteryLevel = document.getLong("batteryLevel")?.toInt(),
      )
    }
  }

  override suspend fun registerThisDevice(
    userId: String,
    deviceName: String,
  ): RegisteredDevice {
    val ref =
      firestore.collection(USERS_COLLECTION)
        .document(userId)
        .collection(DEVICES_COLLECTION)
        .document(installationId)
    val manufacturer = Build.MANUFACTURER.orEmpty().trim()
    val model = Build.MODEL.orEmpty().trim()
    val displayName = deviceName.trim()
    val messagingToken = FirebaseMessaging.getInstance().token.await()
    // Also force a token refresh so the Worker always gets the latest FCM token.
    FirebaseMessaging.getInstance().deleteToken().await()
    val freshMessagingToken = FirebaseMessaging.getInstance().token.await()

    firestore.runTransaction { transaction ->
      val existing = transaction.get(ref)
      val existingInstallationId = existing.getString("installationId")
      if (existing.exists() && existingInstallationId != installationId) {
        error("This device record does not match this app installation.")
      }

      val data =
        mutableMapOf<String, Any?>(
          "installationId" to installationId,
          "deviceName" to displayName,
          "manufacturer" to manufacturer,
          "model" to model,
          "androidVersion" to Build.VERSION.RELEASE.orEmpty(),
          "isOnline" to true,
          "fcmToken" to freshMessagingToken,
          "batteryLevel" to readBatteryLevel(),
          "remoteProtectionEnabled" to (existing.getBoolean("remoteProtectionEnabled") == true),
          "remoteLockEnabled" to (existing.getBoolean("remoteLockEnabled") == true),
          "lastSeen" to FieldValue.serverTimestamp(),
        )
      if (!existing.exists()) {
        data["registeredAt"] = FieldValue.serverTimestamp()
        data["isProtected"] = false
      }
      transaction.set(ref, data, SetOptions.merge())
    }.await()

    return RegisteredDevice(
      id = installationId,
      name = displayName,
      manufacturer = manufacturer,
      model = model,
      isOnline = true,
      isProtected = false,
      lastSeen = null,
      isThisDevice = true,
    )
  }

  override suspend fun removeDevice(userId: String, deviceId: String) {
    firestore.collection(USERS_COLLECTION)
      .document(userId)
      .collection(DEVICES_COLLECTION)
      .document(deviceId)
      .delete()
      .await()
  }

  override suspend fun saveCurrentDeviceLocation(userId: String, location: DeviceLocation) {
    firestore.collection(USERS_COLLECTION)
      .document(userId)
      .collection(DEVICES_COLLECTION)
      .document(installationId)
      .update(
        mapOf(
          "locationLatitude" to location.latitude,
          "locationLongitude" to location.longitude,
          "batteryLevel" to readBatteryLevel(),
          "locationUpdatedAt" to (location.capturedAt?.let { com.google.firebase.Timestamp(it) }
            ?: FieldValue.serverTimestamp()),
        )
      )
      .await()
  }

  override suspend fun setRemoteProtectionEnabled(userId: String, enabled: Boolean) {
    val deviceRef =
      firestore.collection(USERS_COLLECTION)
        .document(userId)
        .collection(DEVICES_COLLECTION)
        .document(installationId)
    // Force a fresh FCM token so the Worker always has the current one.
    FirebaseMessaging.getInstance().deleteToken().await()
    val token = FirebaseMessaging.getInstance().token.await()
    val updates =
      mutableMapOf<String, Any>(
        "remoteProtectionEnabled" to enabled,
        "fcmToken" to token,
      )
    if (!enabled) updates["remoteLockEnabled"] = false
    deviceRef.update(updates).await()
  }

  override suspend fun setRemoteLockEnabled(userId: String, enabled: Boolean) {
    firestore.collection(USERS_COLLECTION)
      .document(userId)
      .collection(DEVICES_COLLECTION)
      .document(installationId)
      .update("remoteLockEnabled", enabled)
      .await()
  }

  override suspend fun sendDeviceCommand(deviceId: String, command: DeviceCommand): String {
    val endpoint = BuildConfig.PHONEGUARD_COMMAND_WORKER_URL.trim().trimEnd('/')
    check(endpoint.startsWith("https://")) {
      "Remote commands are not configured. Set PHONEGUARD_COMMAND_WORKER_URL when building the app."
    }
    val idToken =
      FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
        ?: error("Sign in again before sending a device command.")

    return withContext(Dispatchers.IO) {
      val connection =
        (URL("$endpoint/sendDeviceCommand").openConnection() as HttpURLConnection).apply {
          requestMethod = "POST"
          connectTimeout = COMMAND_REQUEST_TIMEOUT_MILLIS
          readTimeout = COMMAND_REQUEST_TIMEOUT_MILLIS
          doOutput = true
          setRequestProperty("Authorization", "Bearer $idToken")
          setRequestProperty("Content-Type", "application/json")
          setRequestProperty("Accept", "application/json")
        }

      try {
        val requestBody =
          JSONObject()
            .put("deviceId", deviceId)
            .put("command", command.wireValue)
            .toString()
        connection.outputStream.use { output ->
          output.write(requestBody.toByteArray(Charsets.UTF_8))
        }

        val statusCode = connection.responseCode
        val responseStream =
          if (statusCode in 200..299) connection.inputStream else connection.errorStream
        val responseBody = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val response = runCatching { JSONObject(responseBody) }.getOrNull()
        if (statusCode !in 200..299) {
          val message =
            response?.optString("message")
              ?.takeIf(String::isNotBlank)
              ?: "The command relay rejected the request (HTTP $statusCode)."
          error(message)
        }
        response?.optString("commandId")
          ?.takeIf(String::isNotBlank)
          ?: error("The command relay did not return an ID for the device command.")
      } finally {
        connection.disconnect()
      }
    }
  }

  override suspend fun saveMessagingTokenForCurrentUser(token: String) {
    val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
    firestore.collection(USERS_COLLECTION)
      .document(uid)
      .collection(DEVICES_COLLECTION)
      .document(installationId)
      .update("fcmToken", token)
      .await()
  }

  override suspend fun setAlarmActive(userId: String, isActive: Boolean) {
    firestore.collection(USERS_COLLECTION)
      .document(userId)
      .collection(DEVICES_COLLECTION)
      .document(installationId)
      .update("isAlarmActive", isActive)
      .await()
  }

  override suspend fun setLostModeActive(userId: String, isActive: Boolean) {
    firestore.collection(USERS_COLLECTION)
      .document(userId)
      .collection(DEVICES_COLLECTION)
      .document(installationId)
      .update("isLostModeActive", isActive)
      .await()
  }

  private fun readBatteryLevel(): Int? =
    runCatching {
      val batteryManager =
        appContext.getSystemService(android.content.Context.BATTERY_SERVICE)
          as android.os.BatteryManager
      batteryManager.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }.getOrNull()?.takeIf { it in 0..100 }

  private companion object {
    const val USERS_COLLECTION = "users"
    const val DEVICES_COLLECTION = "devices"
    const val COMMAND_REQUEST_TIMEOUT_MILLIS = 15_000
  }
}
