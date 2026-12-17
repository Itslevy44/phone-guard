package com.phoneguard.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Listens for network connectivity changes and triggers pending-command recovery
 * the moment the phone regains internet access.
 *
 * Registered in the manifest so it fires even when the app is not in the foreground.
 */
class NetworkReconnectReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != ConnectivityManager.CONNECTIVITY_ACTION) return
    if (!isConnected(context)) return

    Log.d(TAG, "Network reconnected — checking for pending commands.")
    val pendingResult = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
      try {
        PendingCommandRecovery.recoverIfNeeded(context)
      } finally {
        pendingResult.finish()
      }
    }
  }

  private fun isConnected(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
  }

  private companion object {
    const val TAG = "PhoneGuardNetRecv"
  }
}
