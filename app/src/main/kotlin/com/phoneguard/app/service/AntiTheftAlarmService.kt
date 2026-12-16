package com.phoneguard.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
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

class AntiTheftAlarmService : Service() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val dashboardRepository by lazy { FirebaseDashboardRepository(applicationContext) }
  private var ownerUid: String? = null
  private var explicitlyStopped = false
  private var mediaPlayer: MediaPlayer? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    ownerUid = intent?.getStringExtra(EXTRA_OWNER_UID) ?: getPreferences().getString(PREFERENCE_OWNER_UID, null)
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
    startForeground(NOTIFICATION_ID, buildNotification())
    startSound()
    broadcastStatus(active = true)
    return START_STICKY
  }

  override fun onDestroy() {
    releasePlayer()
    serviceScope.cancel()
    if (explicitlyStopped) {
      getPreferences().edit().remove(PREFERENCE_OWNER_UID).apply()
      broadcastStatus(active = false)
    }
    super.onDestroy()
  }

  private fun startSound() {
    releasePlayer()
    val alarmUri =
      RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    if (alarmUri == null) {
      reportPlaybackFailure()
      return
    }

    try {
      val player = MediaPlayer()
      mediaPlayer = player
      player.setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_ALARM)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build()
      )
      player.setDataSource(this, alarmUri)
      player.isLooping = true
      player.setOnPreparedListener {
        try {
          it.start()
          saveAlarmActive(true)
        } catch (exception: Exception) {
          Log.e(TAG, "Could not start alarm playback.", exception)
          reportPlaybackFailure()
        }
      }
      player.setOnErrorListener { _, _, _ ->
        reportPlaybackFailure()
        true
      }
      player.prepareAsync()
    } catch (_: Exception) {
      reportPlaybackFailure()
    }
  }

  private fun reportPlaybackFailure() {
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
        Log.e(TAG, "Could not save alarm playback status.", exception)
      }
    }
  }

  private fun stopAlarm() {
    releasePlayer()
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  private fun releasePlayer() {
    mediaPlayer?.let { player ->
      runCatching { player.stop() }
      player.release()
    }
    mediaPlayer = null
  }

  private fun buildNotification(
    content: String = getString(R.string.alarm_notification_text)
  ): Notification {
    createNotificationChannel()
    val stopIntent =
      PendingIntent.getForegroundService(
        this,
        STOP_REQUEST_CODE,
        Intent(this, AntiTheftAlarmService::class.java)
          .setAction(ACTION_STOP)
          .putExtra(EXTRA_OWNER_UID, ownerUid),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val openAppIntent =
      PendingIntent.getActivity(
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
      .addAction(
        Notification.Action.Builder(
          android.graphics.drawable.Icon.createWithResource(this, R.mipmap.ic_launcher),
          getString(R.string.alarm_stop),
          stopIntent,
        ).build()
      )
      .build()
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
        NotificationChannel(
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

  private fun broadcastStatus(active: Boolean) {
    sendBroadcast(
      Intent(ACTION_STATUS_CHANGED)
        .setPackage(packageName)
        .putExtra(EXTRA_ACTIVE, active)
    )
  }

  private fun getPreferences() = getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

  companion object {
    const val ACTION_STATUS_CHANGED = "com.phoneguard.app.ALARM_STATUS_CHANGED"
    const val EXTRA_ACTIVE = "alarm_active"
    private const val TAG = "PhoneGuardAlarm"

    private const val ACTION_START = "com.phoneguard.app.action.START_ALARM"
    private const val ACTION_STOP = "com.phoneguard.app.action.STOP_ALARM"
    private const val EXTRA_OWNER_UID = "owner_uid"
    private const val PREFERENCES_NAME = "phoneguard_alarm"
    private const val PREFERENCE_OWNER_UID = "owner_uid"
    private const val NOTIFICATION_CHANNEL_ID = "anti_theft_alarm"
    private const val NOTIFICATION_ID = 2304
    private const val OPEN_APP_REQUEST_CODE = 2305
    private const val STOP_REQUEST_CODE = 2306

    fun start(context: Context, ownerUid: String) {
      val intent =
        Intent(context, AntiTheftAlarmService::class.java)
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
        .edit()
        .remove(PREFERENCE_OWNER_UID)
        .apply()
      context.sendBroadcast(
        Intent(ACTION_STATUS_CHANGED)
          .setPackage(context.packageName)
          .putExtra(EXTRA_ACTIVE, false)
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
