package com.phoneguard.app.data.dashboard

import android.content.Context
import java.io.File
import java.util.UUID

object InstallationIdentity {
  private const val INSTALLATION_ID_FILE = "phoneguard-installation-id"

  fun get(context: Context): String {
    val appContext = context.applicationContext
    val idFile = File(appContext.noBackupFilesDir, INSTALLATION_ID_FILE)
    if (idFile.exists()) {
      val existingId = idFile.readText().trim()
      if (existingId.isNotBlank()) return existingId
    }

    val newId = UUID.randomUUID().toString()
    val temporaryFile = File(appContext.noBackupFilesDir, "$INSTALLATION_ID_FILE.tmp")
    temporaryFile.writeText(newId)
    if (!temporaryFile.renameTo(idFile)) {
      temporaryFile.delete()
      error("Could not save this app installation's device identifier.")
    }
    return newId
  }
}
