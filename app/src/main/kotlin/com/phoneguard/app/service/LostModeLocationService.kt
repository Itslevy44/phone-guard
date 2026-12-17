package com.phoneguard.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.phoneguard.app.MainActivity
import com.phoneguard.app.R
import com.phoneguard.app.data.dashboard.DeviceLocation
import com.phoneguard.app.data.dashboard.FirebaseDashboardRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class LostModeLocationService : Service() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val locationWriteMutex = Mutex()
  private val fusedLocationClient by lazy {
    LocationServices.getFusedLocationProviderClient(this)
  }
  private val dashboardRepository by lazy { FirebaseDashboardRepository(applicationContext) }
  private var userId: String? = null
  private var explicitlyStopped = false

  private val locationCallback =
    object : LocationCallback() {
      override fun onLocationResult(result: LocationResult) {
        val ownerId = userId ?: return
        val location = result.lastLocation ?: return
        serviceScope.launch {
          locationWriteMutex.withLock {
            try {
              dashboardRepository.saveCurrentDeviceLocation(ownerId, location.toDeviceLocation())
              broadcastStatus(active = true)
            } catch (cancelled: CancellationException) {
              throw cancelled
            } catch (_: Exception) {
              updateNotification(getString(R.string.lost_mode_network_warning))
            }
          }
        }
      }
    }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      explicitlyStopped = true
      val ownerId = userId ?: getPreferences().getString(PREFERENCE_USER_ID, null)
      serviceScope.launch {
        try {
          if (!ownerId.isNullOrBlank()) dashboardRepository.setLostModeActive(ownerId, false)
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (exception: Exception) {
          Log.e(TAG, "Could not save Lost Mode stop status.", exception)
        }
        withContext(Dispatchers.Main.immediate) { stopTracking() }
      }
      return START_NOT_STICKY
    }

    val requestedUserId =
      intent?.getStringExtra(EXTRA_USER_ID)
        ?: getPreferences().getString(PREFERENCE_USER_ID, null)
    if (requestedUserId.isNullOrBlank() || !hasLocationPermission()) {
      explicitlyStopped = true
      stopTracking()
      broadcastStatus(active = false)
      return START_NOT_STICKY
    }

    userId = requestedUserId
    getPreferences().edit().putString(PREFERENCE_USER_ID, requestedUserId).apply()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.lost_mode_notification_text)), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    } else {
      startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.lost_mode_notification_text)))
    }
    beginLocationUpdates()
    return START_STICKY
  }

  override fun onDestroy() {
    removeLocationUpdates()
    serviceScope.cancel()
    if (explicitlyStopped) {
      getPreferences().edit().remove(PREFERENCE_USER_ID).apply()
      broadcastStatus(active = false)
    }
    super.onDestroy()
  }

  private fun beginLocationUpdates() {
    if (!hasLocationPermission()) {
      explicitlyStopped = true
      stopTracking()
      broadcastStatus(active = false)
      return
    }
    if (!isLocationServicesEnabled()) {
      updateNotification(getString(R.string.lost_mode_location_error))
      explicitlyStopped = true
      stopTracking()
      broadcastStatus(active = false)
      return
    }

    val request =
      LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, LOCATION_INTERVAL_MILLIS)
        .setMinUpdateIntervalMillis(MIN_LOCATION_INTERVAL_MILLIS)
        .build()

    try {
      fusedLocationClient
        .requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        .addOnFailureListener {
          updateNotification(getString(R.string.lost_mode_location_error))
          explicitlyStopped = true
          stopTracking()
        }
      broadcastStatus(active = true)
    } catch (_: SecurityException) {
      explicitlyStopped = true
      stopTracking()
      broadcastStatus(active = false)
    }
  }

  private fun stopTracking() {
    removeLocationUpdates()
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  private fun removeLocationUpdates() {
    if (userId != null) {
      fusedLocationClient.removeLocationUpdates(locationCallback)
    }
  }

  private fun hasLocationPermission(): Boolean =
    checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
      checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

  private fun isLocationServicesEnabled(): Boolean =
    runCatching {
      val locationManager =
        getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
      locationManager.allProviders.any { provider -> locationManager.isProviderEnabled(provider) }
    }.getOrDefault(true)

  private fun buildNotification(content: String): Notification {
    createNotificationChannel()
    val openAppIntent =
      PendingIntent.getActivity(
        this,
        OPEN_APP_REQUEST_CODE,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val builder =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
      } else {
        @Suppress("DEPRECATION")
        Notification.Builder(this)
      }

    return builder
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(getString(R.string.lost_mode_notification_title))
      .setContentText(content)
      .setContentIntent(openAppIntent)
      .setOngoing(true)
      .setCategory(Notification.CATEGORY_SERVICE)
      .build()
  }

  private fun updateNotification(content: String) {
    val manager = getSystemService(NotificationManager::class.java)
    manager.notify(NOTIFICATION_ID, buildNotification(content))
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
        NotificationChannel(
          NOTIFICATION_CHANNEL_ID,
          getString(R.string.lost_mode_notification_channel),
          NotificationManager.IMPORTANCE_LOW,
        )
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

  private fun Location.toDeviceLocation() =
    DeviceLocation(latitude = latitude, longitude = longitude, capturedAt = java.util.Date(time))

  companion object {
    const val ACTION_STATUS_CHANGED = "com.phoneguard.app.LOST_MODE_STATUS_CHANGED"
    const val EXTRA_ACTIVE = "lost_mode_active"
    const val PREFERENCES_NAME = "phoneguard_lost_mode"
    const val PREFERENCE_USER_ID = "user_id"
    private const val TAG = "PhoneGuardLostMode"

    private const val ACTION_START = "com.phoneguard.app.action.START_LOST_MODE"
    private const val ACTION_STOP = "com.phoneguard.app.action.STOP_LOST_MODE"
    private const val EXTRA_USER_ID = "lost_mode_user_id"
    private const val NOTIFICATION_CHANNEL_ID = "lost_mode_location"
    private const val NOTIFICATION_ID = 2301
    private const val OPEN_APP_REQUEST_CODE = 2302
    private const val LOCATION_INTERVAL_MILLIS = 5_000L
    private const val MIN_LOCATION_INTERVAL_MILLIS = 2_500L

    fun start(context: Context, userId: String) {
      val intent =
        Intent(context, LostModeLocationService::class.java)
          .setAction(ACTION_START)
          .putExtra(EXTRA_USER_ID, userId)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun startFromRemote(context: Context, userId: String) {
      if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
          context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
      ) {
        error("Allow all the time location access is required to start Lost Mode remotely.")
      }
      start(context, userId)
    }

    fun stop(context: Context) {
      context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        .edit()
        .remove(PREFERENCE_USER_ID)
        .apply()
      context.sendBroadcast(
        Intent(ACTION_STATUS_CHANGED)
          .setPackage(context.packageName)
          .putExtra(EXTRA_ACTIVE, false)
      )
      context.stopService(Intent(context, LostModeLocationService::class.java))
    }

    fun isActive(context: Context): Boolean =
      context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        .getString(PREFERENCE_USER_ID, null) != null
  }
}
