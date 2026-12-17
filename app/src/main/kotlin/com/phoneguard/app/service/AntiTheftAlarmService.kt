package com.phoneguard.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import com.phoneguard.app.MainActivity
import com.phoneguard.app.R
import com.phoneguard.app.data.dashboard.FirebaseDashboardRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground service that plays the PhoneGuard signature alarm tone.
 *
 * The tone is synthesised entirely in-process by [PhoneGuardAlarmTone] — a two-frequency
 * warble (1050 Hz / 700 Hz, 300 ms each) that is identical on every device regardless of
 * system ringtone settings. Volume is raised to the system alarm-stream maximum at start and
 * a [ContentObserver] resets it back to maximum any time it is lowered while the alarm runs.
 */
class AntiTheftAlarmService : Service() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val dashboardRepository by lazy { FirebaseDashboardRepository(applicationContext) }
  private val audioManager by lazy { getSystemService(AudioManager::class.java) }
  private val volumeHandler by lazy { Handler(Looper.getMainLooper()) }
  private var ownerUid: String? = null
  private var explicitlyStopped = false
  private val alarmTone = PhoneGuardAlarmTone()
  private var volumeGuard: ContentObserver? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    ownerUid = intent?.getStringExtra(EXTRA_OWNER_UID)
      ?: getPreferences().getString(PREFERENCE_OWNER_UID, null)

    if (intent?.action == ACTION_STOP) {
      explicitlyStopped = true
      val uid = ownerUid
      serviceScope.launch {
        try {
          if (!uid.isNullOrBlank()) dashboardRepository.setAlarmActive(uid, false)
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (exception: Exception) {
          Log.e(TAG, "Could not save alarm stop status.", exception)
        }
        withContext(Dispatchers.Main.immediate) { stopAlarm() }
      }
      return START_NOT_STICKY
    }

    val uid = ownerUid
    if (uid.isNullOrBlank()) {
      explicitlyStopped = true
      stopAlarm()
      return START_NOT_STICKY
    }

    getPreferences().edit().putString(PREFERENCE_OWNER_UID, uid).apply()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        buildNotification(),
        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
      )
    } else {
      startForeground(NOTIFICATION_ID, buildNotification())
    }
    startAlarmTone()
    broadcastStatus(active = true)
    return START_STICKY
  }

  override fun onDestroy() {
    stopToneAndGuard()
    serviceScope.cancel()
    if (explicitlyStopped) {
      getPreferences().edit().remove(PREFERENCE_OWNER_UID).apply()
      broadcastStatus(active = false)
    }
    super.onDestroy()
  }

  // ── Tone playback ─────────────────────────────────────────────────────────

  private fun startAlarmTone() {
    raiseAlarmVolumeToMax()
    registerVolumeGuard()
    alarmTone.start(onError = { onToneError() })
    saveAlarmActive(true)
  }

  private fun onToneError() {
    getSystemService(NotificationManager::class.java).notify(
      NOTIFICATION_ID,
      buildNotification(getString(R.string.alarm_playback_error)),
    )
    explicitlyStopped = true
    val uid = ownerUid
    if (uid.isNullOrBlank()) {
      stopAlarm()
      return
    }
    serviceScope.launch {
      try {
        dashboardRepository.setAlarmActive(uid, false)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        Log.e(TAG, "Could not save alarm playback failure status.", exception)
      } finally {
        withContext(Dispatchers.Main.immediate) { stopAlarm() }
      }
    }
  }

  private fun saveAlarmActive(isActive: Boolean) {
    val uid = ownerUid ?: return
    serviceScope.launch {
      try {
        dashboardRepository.setAlarmActive(uid, isActive)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        Log.e(TAG, "Could not save alarm active status.", exception)
      }
    }
  }

  private fun stopAlarm() {
    stopToneAndGuard()
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  private fun stopToneAndGuard() {
    alarmTone.stop()
    unregisterVolumeGuard()
  }

  // ── Volume guard ──────────────────────────────────────────────────────────

  private fun raiseAlarmVolumeToMax() {
    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
    if (max <= 0) return
    runCatching { audioManager.setStreamVolume(AudioManager.STREAM_ALARM, max, 0) }
  }

  private fun registerVolumeGuard() {
    if (volumeGuard != null) return
    val observer = object : ContentObserver(volumeHandler) {
      override fun onChange(selfChange: Boolean) {
        if (!explicitlyStopped) raiseAlarmVolumeToMax()
      }
    }
    contentResolver.registerContentObserver(
      Settings.System.getUriFor(VOLUME_ALARM_SETTING_KEY),
      false,
      observer,
    )
    volumeGuard = observer
  }

  private fun unregisterVolumeGuard() {
    volumeGuard?.let { runCatching { contentResolver.unregisterContentObserver(it) } }
    volumeGuard = null
  }

  // ── Notification ──────────────────────────────────────────────────────────

  private fun buildNotification(
    content: String = getString(R.string.alarm_notification_text),
  ): Notification {
    createNotificationChannel()
    val openAppIntent = PendingIntent.getActivity(
      this,
      OPEN_APP_REQUEST_CODE,
      Intent(this, MainActivity::class.java),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    return Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(getString(R.string.alarm_notification_title))
      .setContentText(content)
      .setContentIntent(openAppIntent)
      .setOngoing(true)
      .setCategory(Notification.CATEGORY_ALARM)
      .build()
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        NOTIFICATION_CHANNEL_ID,
        getString(R.string.alarm_notification_channel),
        NotificationManager.IMPORTANCE_HIGH,
      ).apply {
        description = getString(R.string.alarm_notification_channel_description)
        setSound(null, null)
      }
      getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
  }

  // ── Broadcast ─────────────────────────────────────────────────────────────

  private fun broadcastStatus(active: Boolean) {
    sendBroadcast(
      Intent(ACTION_STATUS_CHANGED)
        .setPackage(packageName)
        .putExtra(EXTRA_ACTIVE, active),
    )
  }

  private fun getPreferences() =
    getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

  // ── Static helpers ────────────────────────────────────────────────────────

  companion object {
    const val ACTION_STATUS_CHANGED = "com.phoneguard.app.ALARM_STATUS_CHANGED"
    const val EXTRA_ACTIVE = "alarm_active"
    const val PREFERENCES_NAME = "phoneguard_alarm"
    const val PREFERENCE_OWNER_UID = "owner_uid"

    private const val TAG = "PhoneGuardAlarm"
    private const val ACTION_START = "com.phoneguard.app.action.START_ALARM"
    private const val ACTION_STOP = "com.phoneguard.app.action.STOP_ALARM"
    private const val EXTRA_OWNER_UID = "owner_uid"
    private const val VOLUME_ALARM_SETTING_KEY = "volume_alarm"
    private const val NOTIFICATION_CHANNEL_ID = "anti_theft_alarm"
    private const val NOTIFICATION_ID = 2304
    private const val OPEN_APP_REQUEST_CODE = 2305

    fun start(context: Context, ownerUid: String) {
      val intent = Intent(context, AntiTheftAlarmService::class.java)
        .setAction(ACTION_START)
        .putExtra(EXTRA_OWNER_UID, ownerUid)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stop(context: Context, ownerUid: String?) {
      context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        .edit().remove(PREFERENCE_OWNER_UID).apply()
      context.sendBroadcast(
        Intent(ACTION_STATUS_CHANGED)
          .setPackage(context.packageName)
          .putExtra(EXTRA_ACTIVE, false),
      )
      context.stopService(
        Intent(context, AntiTheftAlarmService::class.java)
          .setAction(ACTION_STOP)
          .putExtra(EXTRA_OWNER_UID, ownerUid),
      )
    }

    fun isActive(context: Context): Boolean =
      context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        .getString(PREFERENCE_OWNER_UID, null) != null
  }
}
