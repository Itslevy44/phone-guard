package com.phoneguard.app.service

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.phoneguard.app.R

object RemoteScreenLock {
  private fun adminComponent(context: Context) =
    ComponentName(context, PhoneGuardDeviceAdminReceiver::class.java)

  fun isAdminActive(context: Context): Boolean =
    context.getSystemService(DevicePolicyManager::class.java)
      .isAdminActive(adminComponent(context))

  fun activationIntent(context: Context): Intent =
    Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
      .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent(context))
      .putExtra(
        DevicePolicyManager.EXTRA_ADD_EXPLANATION,
        context.getString(R.string.remote_lock_admin_explanation),
      )

  fun lockNow(context: Context) {
    val devicePolicyManager = context.getSystemService(DevicePolicyManager::class.java)
    check(devicePolicyManager.isAdminActive(adminComponent(context))) {
      "Enable PhoneGuard screen-lock access on the phone before requesting a remote lock."
    }
    val keyguardManager = context.getSystemService(KeyguardManager::class.java)
    check(keyguardManager.isDeviceSecure) {
      "Set a PIN, pattern, or password in Android settings before using remote screen lock."
    }
    devicePolicyManager.lockNow()
  }
}
