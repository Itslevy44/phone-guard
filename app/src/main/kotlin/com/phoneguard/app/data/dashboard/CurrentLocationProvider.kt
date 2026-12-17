package com.phoneguard.app.data.dashboard

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.Date

class LocationServicesDisabledException(message: String) : Exception(message)

fun interface CurrentLocationProvider {
  suspend fun getCurrentLocation(): DeviceLocation?
}

class FusedCurrentLocationProvider(context: Context) : CurrentLocationProvider {
  private val appContext = context.applicationContext
  private val fusedLocationClient =
    LocationServices.getFusedLocationProviderClient(appContext)
  private val locationManager =
    appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

  @SuppressLint("MissingPermission")
  override suspend fun getCurrentLocation(): DeviceLocation? {
    if (!isLocationServicesEnabled()) {
      throw LocationServicesDisabledException(
        "Location is turned off on this phone. Turn on Location in the phone's quick settings " +
          "or location settings, then tap Update location again."
      )
    }

    val location =
      requestCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY)
        ?: requestCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
        ?: requestLastKnownLocation()

    return location?.let {
      DeviceLocation(
        latitude = it.latitude,
        longitude = it.longitude,
        capturedAt = Date(it.time),
      )
    }
  }

  private fun isLocationServicesEnabled(): Boolean =
    runCatching {
      val providers = locationManager.allProviders
      providers.any { provider -> locationManager.isProviderEnabled(provider) }
    }.fold(
      onSuccess = { it },
      onFailure = { true },
    )

  @SuppressLint("MissingPermission")
  private suspend fun requestCurrentLocation(priority: Int) =
    foldToNullableLocation {
      fusedLocationClient.getCurrentLocation(priority, null).await()
    }

  @SuppressLint("MissingPermission")
  private suspend fun requestLastKnownLocation() =
    foldToNullableLocation {
      fusedLocationClient.lastLocation.await()
    }

  private inline fun <T> foldToNullableLocation(block: () -> T): T? =
    try {
      block()
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (denied: SecurityException) {
      throw denied
    } catch (_: Exception) {
      null
    }
}
