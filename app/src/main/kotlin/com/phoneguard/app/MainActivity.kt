package com.phoneguard.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.phoneguard.app.service.PendingCommandRecovery
import com.phoneguard.app.ui.theme.PhoneGuardTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

  private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // Check for commands that arrived while the phone was offline.
    // This runs every time the app opens so a command issued 3 days ago
    // is executed as soon as the owner opens the app on a connected phone.
    activityScope.launch {
      PendingCommandRecovery.recoverIfNeeded(applicationContext)
    }

    enableEdgeToEdge()
    setContent {
      PhoneGuardTheme(darkTheme = false) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          MainNavigation()
        }
      }
    }
  }
}
