package com.phoneguard.app.service

import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.phoneguard.app.data.dashboard.DeviceCommand
import com.phoneguard.app.data.dashboard.InstallationIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Checks Firestore for commands that were dispatched while the phone was offline
 * and executes any that have not yet been delivered.
 *
 * Call [recoverIfNeeded] once after the app comes online (app start, network
 * reconnect). It is idempotent — it reads up to [MAX_COMMANDS] recent commands,
 * skips anything already acknowledged, and executes the rest in issue order.
 *
 * This is the safety net that guarantees commands survive even if FCM drops the
 * message. The Worker sets FCM TTL to 4 weeks; Firestore has no expiry on these
 * documents, so a command issued while the phone was off for 3 days will still
 * be executed the moment the phone comes back online.
 */
object PendingCommandRecovery {

  private const val TAG = "PhoneGuardPendingCmds"
  private const val MAX_COMMANDS = 20
  private val LOOKBACK_MS = TimeUnit.DAYS.toMillis(28) // 4 weeks, matches FCM TTL

  suspend fun recoverIfNeeded(context: Context) {
    val appContext = context.applicationContext
    val auth = FirebaseAuth.getInstance()
    val user = auth.currentUser ?: return
    val ownerUid = user.uid
    val deviceId = InstallationIdentity.get(appContext)

    Log.d(TAG, "Checking for pending commands for device $deviceId")

    try {
      val firestore = FirebaseFirestore.getInstance()
      val cutoff = Date(System.currentTimeMillis() - LOOKBACK_MS)
      val cutoffTimestamp = com.google.firebase.Timestamp(cutoff)

      val snapshot = firestore
        .collection("users")
        .document(ownerUid)
        .collection("devices")
        .document(deviceId)
        .collection("commands")
        .whereIn("status", listOf("pending", "sent_to_fcm"))
        .whereGreaterThanOrEqualTo("issuedAt", cutoffTimestamp)
        .orderBy("issuedAt", Query.Direction.ASCENDING)
        .limit(MAX_COMMANDS.toLong())
        .get()
        .await()

      if (snapshot.isEmpty) {
        Log.d(TAG, "No pending commands found.")
        return
      }

      Log.i(TAG, "Found ${snapshot.size()} pending command(s) — executing now.")

      // Check device is still registered and protection enabled
      val deviceDoc = firestore
        .collection("users")
        .document(ownerUid)
        .collection("devices")
        .document(deviceId)
        .get()
        .await()

      if (!deviceDoc.exists() || deviceDoc.getString("installationId") != deviceId) {
        Log.w(TAG, "Device is no longer registered — skipping recovery.")
        return
      }

      val stopCommands = setOf(
        DeviceCommand.STOP_THEFT_MODE,
        DeviceCommand.STOP_LOST_MODE,
        DeviceCommand.STOP_ALARM,
      )

      for (doc in snapshot.documents) {
        val commandId = doc.id
        val wireValue = doc.getString("command") ?: continue
        val command = DeviceCommand.entries.firstOrNull { it.wireValue == wireValue } ?: continue

        val remoteProtectionEnabled = deviceDoc.getBoolean("remoteProtectionEnabled") == true
        if (command !in stopCommands && !remoteProtectionEnabled) {
          Log.w(TAG, "Skipping $wireValue — Remote Protection is not enabled.")
          acknowledgeRecovered(firestore, ownerUid, deviceId, commandId, "failed",
            "Remote protection is not enabled on this phone.")
          continue
        }

        Log.i(TAG, "Executing recovered command: $wireValue (id=$commandId)")
        try {
          executeCommand(appContext, ownerUid, command, deviceDoc)
          acknowledgeRecovered(firestore, ownerUid, deviceId, commandId, "delivered", null)
          Log.i(TAG, "Recovered command $wireValue executed successfully.")
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (exception: Exception) {
          Log.e(TAG, "Recovered command $wireValue failed: ${exception.message}", exception)
          acknowledgeRecovered(firestore, ownerUid, deviceId, commandId, "failed",
            exception.message?.takeIf(String::isNotBlank) ?: "Command failed on recovery.")
        }
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (exception: Exception) {
      // Never crash the app — recovery is best-effort.
      Log.e(TAG, "Pending command recovery check failed.", exception)
    }
  }

  private fun executeCommand(
    context: Context,
    ownerUid: String,
    command: DeviceCommand,
    deviceDoc: com.google.firebase.firestore.DocumentSnapshot,
  ) {
    when (command) {
      DeviceCommand.START_THEFT_MODE -> {
        LostModeLocationService.startFromRemote(context, ownerUid)
        AntiTheftAlarmService.start(context, ownerUid)
        if (deviceDoc.getBoolean("remoteLockEnabled") == true) {
          runCatching { RemoteScreenLock.lockNow(context) }
        }
      }
      DeviceCommand.STOP_THEFT_MODE -> {
        AntiTheftAlarmService.stop(context, ownerUid)
        LostModeLocationService.stop(context)
      }
      DeviceCommand.START_LOST_MODE -> LostModeLocationService.startFromRemote(context, ownerUid)
      DeviceCommand.STOP_LOST_MODE -> LostModeLocationService.stop(context)
      DeviceCommand.LOCK_SCREEN -> {
        if (deviceDoc.getBoolean("remoteLockEnabled") == true) {
          RemoteScreenLock.lockNow(context)
        }
      }
      DeviceCommand.TRIGGER_ALARM -> AntiTheftAlarmService.start(context, ownerUid)
      DeviceCommand.STOP_ALARM -> AntiTheftAlarmService.stop(context, ownerUid)
    }
  }

  private suspend fun acknowledgeRecovered(
    firestore: FirebaseFirestore,
    ownerUid: String,
    deviceId: String,
    commandId: String,
    status: String,
    failureReason: String?,
  ) {
    try {
      val update = mutableMapOf<String, Any>(
        "status" to status,
        "completedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
      )
      if (failureReason != null) update["failureReason"] = failureReason
      firestore
        .collection("users")
        .document(ownerUid)
        .collection("devices")
        .document(deviceId)
        .collection("commands")
        .document(commandId)
        .update(update)
        .await()
    } catch (exception: Exception) {
      Log.w(TAG, "Could not acknowledge recovered command $commandId.", exception)
    }
  }
}
