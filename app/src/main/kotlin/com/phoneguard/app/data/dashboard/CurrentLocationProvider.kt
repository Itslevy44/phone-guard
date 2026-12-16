package com.phoneguard.app.data.dashboard

import android.annotation.SuppressLint
import android.content.Context
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import java.util.Date

fun interface CurrentLocationProvider {
  suspend fun getCurrentLocation(): DeviceLocation?
}

class FusedCurrentLocationProvider(context: Context) : CurrentLocationProvider {
  private val fusedLocationClient =
    LocationServices.getFusedLocationProviderClient(context.applicationContext)

  @SuppressLint("MissingPermission")
  override suspend fun getCurrentLocation(): DeviceLocation? {
    val currentLocation =
      fusedLocationClient.getCurrentLocation(
        Priority.PRIORITY_HIGH_ACCURACY,
        CancellationTokenSource().token,
      ).await()
    val location = currentLocation ?: fusedLocationClient.lastLocation.await()

    return location?.let {
      DeviceLocation(
        latitude = it.latitude,
        longitude = it.longitude,
        capturedAt = Date(it.time),
      )
    }
  }
}
