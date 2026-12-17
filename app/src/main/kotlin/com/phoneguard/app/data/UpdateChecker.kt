package com.phoneguard.app.data

import com.phoneguard.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
  val currentVersion: String,
  val latestVersion: String,
  val isUpdateRequired: Boolean,
  val isUpdateAvailable: Boolean,
  val downloadUrl: String,
)

object UpdateChecker {
  private val workerBase get() =
    BuildConfig.PHONEGUARD_COMMAND_WORKER_URL.trim().trimEnd('/')

  // This version string must match CURRENT_VERSION in the Worker when you release.
  const val APP_VERSION = "1.0.0"

  suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
    try {
      val conn = (URL("$workerBase/version").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 8_000
        readTimeout = 8_000
      }
      val code = conn.responseCode
      if (code != 200) return@withContext null
      val body = conn.inputStream.bufferedReader().use { it.readText() }
      val json = JSONObject(body)
      val latest = json.optString("version").takeIf(String::isNotBlank) ?: return@withContext null
      val min = json.optString("minVersion").takeIf(String::isNotBlank) ?: "1.0.0"
      UpdateInfo(
        currentVersion = APP_VERSION,
        latestVersion = latest,
        isUpdateRequired = compareVersions(APP_VERSION, min) < 0,
        isUpdateAvailable = compareVersions(APP_VERSION, latest) < 0,
        downloadUrl = "$workerBase/download/app",
      )
    } catch (_: Exception) {
      null
    }
  }

  private fun compareVersions(a: String, b: String): Int {
    val aParts = a.split(".").mapNotNull { it.toIntOrNull() }
    val bParts = b.split(".").mapNotNull { it.toIntOrNull() }
    val len = maxOf(aParts.size, bParts.size)
    for (i in 0 until len) {
      val av = aParts.getOrElse(i) { 0 }
      val bv = bParts.getOrElse(i) { 0 }
      if (av != bv) return av - bv
    }
    return 0
  }
}
