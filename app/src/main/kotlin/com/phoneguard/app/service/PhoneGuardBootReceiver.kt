package com.phoneguard.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Resumes an active Theft Mode after the phone restarts. The alarm and location services persist
 * their owner ID while they run; only an owner-verified stop clears it. If Android blocks the
 * foreground service start right after boot, this receiver retries briefly before giving up.
 */
class PhoneGuardBootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

    val alarmUid =
      context
        .getSharedPreferences(AntiTheftAlarmService.PREFERENCES_NAME, Context.MODE_PRIVATE)
        .getString(AntiTheftAlarmService.PREFERENCE_OWNER_UID, null)
    val lostModeUid =
      context
        .getSharedPreferences(LostModeLocationService.PREFERENCES_NAME, Context.MODE_PRIVATE)
        .getString(LostModeLocationService.PREFERENCE_USER_ID, null)
    if (alarmUid == null && lostModeUid == null) return

    val pendingResult = goAsync()
    val retryHandler = Handler(Looper.getMainLooper())
    var attemptsRemaining = RESUME_ATTEMPTS

    fun tryResume() {
      var startedAlarm = false
      alarmUid?.let { uid ->
        runCatching { AntiTheftAlarmService.start(context, uid) }
          .onFailure { exception -> Log.w(TAG, "Could not resume the alarm after boot.", exception) }
          .onSuccess { startedAlarm = true }
      }
      var startedTracking = false
      lostModeUid?.let { uid ->
        runCatching { LostModeLocationService.start(context, uid) }
          .onFailure { exception -> Log.w(TAG, "Could not resume location tracking after boot.", exception) }
          .onSuccess { startedTracking = true }
      }
      attemptsRemaining -= 1
      if ((startedAlarm || startedTracking) || attemptsRemaining <= 0) {
        pendingResult.finish()
        return
      }
      retryHandler.postDelayed({ tryResume() }, RESUME_RETRY_DELAY_MILLIS)
    }

    tryResume()
  }

  private companion object {
    const val TAG = "PhoneGuardBootResume"
    const val RESUME_ATTEMPTS = 4
    const val RESUME_RETRY_DELAY_MILLIS = 10_000L
  }
}
