package com.phoneguard.app.ui.main

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.clickable
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel as lifecycleViewModel
import com.phoneguard.app.data.auth.AuthAccount
import com.phoneguard.app.data.auth.FirebaseAuthRepository
import com.phoneguard.app.data.dashboard.FusedCurrentLocationProvider
import com.phoneguard.app.data.dashboard.FirebaseDashboardRepository
import com.phoneguard.app.data.dashboard.DeviceCommand
import com.phoneguard.app.data.dashboard.RegisteredDevice
import com.phoneguard.app.service.AntiTheftAlarmService
import com.phoneguard.app.service.LostModeLocationService
import com.phoneguard.app.service.RemoteScreenLock
import com.phoneguard.app.ui.theme.PhoneGuardTheme
import java.text.DateFormat
import java.util.Locale

private enum class DashboardTab(val label: String) {
  OVERVIEW("Home"),
  DEVICES("Devices"),
  ACCOUNT("Account"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
  account: AuthAccount,
  onLogout: () -> Unit,
  onAccountUpdated: (AuthAccount) -> Unit = {},
  modifier: Modifier = Modifier,
  viewModel: MainScreenViewModel? = null,
  authViewModel: com.phoneguard.app.ui.auth.AuthViewModel? = null,
) {
  val appContext = LocalContext.current.applicationContext
  val screenViewModel =
    viewModel ?: lifecycleViewModel {
      MainScreenViewModel(
        FirebaseDashboardRepository(appContext),
        FusedCurrentLocationProvider(appContext),
        FirebaseAuthRepository(),
      )
    }
  val uiState by screenViewModel.uiState.collectAsStateWithLifecycle()
  val actionState by screenViewModel.actionState.collectAsStateWithLifecycle()
  var selectedTab by remember(account.uid) { mutableStateOf(DashboardTab.OVERVIEW) }
  var showAccountSettings by remember { mutableStateOf(false) }
  var showRegisterDialog by remember { mutableStateOf(false) }
  var showLocationDisclosure by remember { mutableStateOf(false) }
  var showRemoteProtectionDisclosure by remember { mutableStateOf(false) }
  var showScreenLockDisclosure by remember { mutableStateOf(false) }
  var isScreenLockAdminActive by remember {
    mutableStateOf(RemoteScreenLock.isAdminActive(appContext))
  }
  var showBackgroundLocationSettingsDisclosure by remember { mutableStateOf(false) }
  var startLostModeAfterPermission by remember { mutableStateOf(false) }
  var isLostModeActive by remember { mutableStateOf(LostModeLocationService.isActive(appContext)) }
  var isAlarmActive by remember { mutableStateOf(AntiTheftAlarmService.isActive(appContext)) }
  var deviceToRemove by remember { mutableStateOf<RegisteredDevice?>(null) }
  var pendingRemoteCommand by remember { mutableStateOf<Pair<RegisteredDevice, DeviceCommand>?>(null) }
  var newDeviceName by remember(account.uid) {
    mutableStateOf("${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim().take(40))
  }
  var pendingProtectedActionLabel by remember { mutableStateOf("") }
  var pendingProtectedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
  var recoveryEmail by remember(account.uid) { mutableStateOf(account.email) }
  var recoveryPassword by remember { mutableStateOf("") }
  val isTheftResponseActive = isLostModeActive || isAlarmActive

  // Update checker
  var updateInfo by remember { mutableStateOf<com.phoneguard.app.data.UpdateInfo?>(null) }
  LaunchedEffect(Unit) {
    updateInfo = com.phoneguard.app.data.UpdateChecker.check()
  }

  // Profile editing state
  var showEditProfileDialog by remember { mutableStateOf(false) }
  var showChangePasswordDialog by remember { mutableStateOf(false) }
  var editName by remember(account.uid) { mutableStateOf(account.fullName) }
  var editCurrentPassword by remember { mutableStateOf("") }
  var editNewPassword by remember { mutableStateOf("") }
  var editConfirmPassword by remember { mutableStateOf("") }
  var profileMessage by remember { mutableStateOf<String?>(null) }
  var profileError by remember { mutableStateOf(false) }
  var profileBusy by remember { mutableStateOf(false) }
  val uiScope = rememberCoroutineScope()

  fun requestOwnerVerification(actionLabel: String, action: () -> Unit) {
    screenViewModel.clearActionMessage()
    recoveryPassword = ""
    pendingProtectedActionLabel = actionLabel
    pendingProtectedAction = action
  }

  fun completeRemoteProtectionOptIn() {
    screenViewModel.setRemoteProtectionEnabled(account.uid, true) {
      showRemoteProtectionDisclosure = false
      if (startLostModeAfterPermission) {
        LostModeLocationService.start(appContext, account.uid)
        isLostModeActive = true
        screenViewModel.setCurrentDeviceLostModeActive(account.uid, true)
      }
      startLostModeAfterPermission = false
    }
  }
  val backgroundLocationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        completeRemoteProtectionOptIn()
      } else {
        screenViewModel.reportLostModePermissionDenied()
      }
    }
  val backgroundLocationSettingsLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
      if (
        appContext.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
          PackageManager.PERMISSION_GRANTED
      ) {
        completeRemoteProtectionOptIn()
      } else {
        screenViewModel.reportLostModePermissionDenied()
      }
    }
  val screenLockAdminLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
      isScreenLockAdminActive = RemoteScreenLock.isAdminActive(appContext)
      if (isScreenLockAdminActive) {
        screenViewModel.setRemoteLockEnabled(account.uid, true)
      } else {
        screenViewModel.reportScreenLockAdminDenied()
      }
    }
  val locationPermissionLauncher =
    rememberLauncherForActivityResult(
      ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
      if (
        permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
          permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
      ) {
        screenViewModel.updateCurrentDeviceLocation(account.uid)
      } else {
        screenViewModel.reportLocationPermissionDenied()
      }
    }
  val lostModePermissionLauncher =
    rememberLauncherForActivityResult(
      ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
      val locationGranted =
        permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
          permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
      val notificationsGranted =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
          permissions[Manifest.permission.POST_NOTIFICATIONS] == true
      if (locationGranted && notificationsGranted) {
        if (
          Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            appContext.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) !=
              PackageManager.PERMISSION_GRANTED
        ) {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            showBackgroundLocationSettingsDisclosure = true
          } else {
            backgroundLocationPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
          }
        } else {
          completeRemoteProtectionOptIn()
        }
      } else {
        screenViewModel.reportLostModePermissionDenied()
      }
    }
  DisposableEffect(appContext, account.uid) {
    val receiver =
      object : BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
          if (intent?.action == LostModeLocationService.ACTION_STATUS_CHANGED) {
            val active = intent.getBooleanExtra(LostModeLocationService.EXTRA_ACTIVE, false)
            val changed = isLostModeActive != active
            isLostModeActive = active
            if (changed) {
              screenViewModel.setCurrentDeviceLostModeActive(account.uid, active)
              screenViewModel.loadDevices(account.uid, forceRefresh = true)
            }
          } else if (intent?.action == AntiTheftAlarmService.ACTION_STATUS_CHANGED) {
            val active = intent.getBooleanExtra(AntiTheftAlarmService.EXTRA_ACTIVE, false)
            val changed = isAlarmActive != active
            isAlarmActive = active
            if (changed) {
              screenViewModel.setAlarmActive(account.uid, active)
            }
          }
        }
      }
    val filter =
      IntentFilter(LostModeLocationService.ACTION_STATUS_CHANGED).apply {
        addAction(AntiTheftAlarmService.ACTION_STATUS_CHANGED)
      }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      appContext.registerReceiver(receiver, filter, android.content.Context.RECEIVER_NOT_EXPORTED)
    } else {
      @Suppress("DEPRECATION")
      appContext.registerReceiver(receiver, filter)
    }
    onDispose { appContext.unregisterReceiver(receiver) }
  }

  LaunchedEffect(account.uid) {
    screenViewModel.loadDevices(account.uid)
  }
  LaunchedEffect(actionState.message) {
    if (
      showRegisterDialog &&
        actionState.message == "This device is registered to your account."
    ) {
      showRegisterDialog = false
    }
  }

  Scaffold(
    modifier = modifier,
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.surface,
          titleContentColor = MaterialTheme.colorScheme.onSurface,
        ),
        title = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.primary,
            ) {
              Text(
                "P",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
            }
            Column {
              Text("PhoneGuard", fontWeight = FontWeight.Bold)
              Text(
                "Your personal security",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        },
      )
    },
    bottomBar = {
      NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
      ) {
        DashboardTab.entries.forEach { tab ->
          NavigationBarItem(
            selected = selectedTab == tab,
            onClick = { selectedTab = tab },
            icon = {
              Text(
                when (tab) {
                  DashboardTab.OVERVIEW -> "�"
                  DashboardTab.DEVICES -> "?"
                  DashboardTab.ACCOUNT -> "?"
                },
                style = MaterialTheme.typography.titleMedium,
              )
            },
            label = { Text(tab.label) },
          )
        }
      }
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentPadding = androidx.compose.foundation.layout.PaddingValues(
        start = 20.dp,
        top = 8.dp,
        end = 20.dp,
        bottom = 28.dp,
      ),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Update banner — shown on every tab when a new version is available
      updateInfo?.let { info ->
        if (info.isUpdateAvailable) {
          item {
            UpdateBanner(
              isRequired = info.isUpdateRequired,
              downloadUrl = info.downloadUrl,
              appContext = appContext,
            )
          }
        }
      }
      if (selectedTab == DashboardTab.OVERVIEW) {
        item {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Hello, ${account.fullName.substringBefore(' ').ifBlank { "there" }}",
              style = MaterialTheme.typography.headlineMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "Here�s the security status of your devices.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        item {
          when (val state = uiState) {
            MainScreenUiState.Loading -> LoadingCard()
            is MainScreenUiState.Error -> ErrorCard(
              message = state.message,
              onRetry = { screenViewModel.loadDevices(account.uid, forceRefresh = true) },
            )
            is MainScreenUiState.Success -> ProtectionOverview(state.devices)
          }
        }

        item {
          Text("Quick actions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        }

        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(
              modifier = Modifier.weight(1f).clickable { selectedTab = DashboardTab.DEVICES },
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("🔴", style = MaterialTheme.typography.headlineSmall)
                Text("Report lost", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
                Text("Go to Devices to trigger Theft Mode", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
              }
            }
            Card(
              modifier = Modifier.weight(1f).clickable {
                if (appContext.hasLocationPermission()) {
                  screenViewModel.updateCurrentDeviceLocation(account.uid)
                } else {
                  showLocationDisclosure = true
                }
              },
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("📍", style = MaterialTheme.typography.headlineSmall)
                Text("Update location", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("Save this phone�s current position", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
              }
            }
          }
        }

        item {
          Text("How it works", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        }

        item {
          Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
              listOf("Register your device", "Enable Remote Protection", "Report lost from phone-guard-lovat.vercel.app").forEachIndexed { index, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                  Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(32.dp)) {
                    Box(contentAlignment = Alignment.Center) { Text("${index + 1}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
                  }
                  Text(step, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
              }
            }
          }
        }
      }

      if (selectedTab == DashboardTab.DEVICES) {
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              "My devices",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Row {
              TextButton(
                onClick = { screenViewModel.loadDevices(account.uid, forceRefresh = true) },
                enabled = uiState !is MainScreenUiState.Loading,
              ) {
                Text("Refresh")
              }
            }
          }
        }

        item {
          val currentDeviceRegistered =
            (uiState as? MainScreenUiState.Success)?.devices?.any(RegisteredDevice::isThisDevice) == true
          Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              if (currentDeviceRegistered) {
                Text("This phone is registered", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
              } else {
                Button(
                  onClick = {
                    screenViewModel.clearActionMessage()
                    showRegisterDialog = true
                  },
                  enabled = uiState !is MainScreenUiState.Loading && !actionState.isBusy,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(if (actionState.isRegistering) "Registering�" else "Register this device")
                }
              }
              actionState.message?.let {
                Text(
                  it,
                  color = if (actionState.isError) MaterialTheme.colorScheme.error
                  else MaterialTheme.colorScheme.primary,
                  style = MaterialTheme.typography.bodyMedium,
                )
              }
            }
          }
        }
        when (val state = uiState) {
          MainScreenUiState.Loading -> item { LoadingCard() }
          is MainScreenUiState.Error -> item {
            Text(
              "Device list unavailable. Use the retry option above.",
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = MaterialTheme.typography.bodyMedium,
            )
          }
          is MainScreenUiState.Success ->
            if (state.devices.isEmpty()) {
              item { EmptyDevicesCard() }
            } else {
              items(state.devices, key = RegisteredDevice::id) { device ->
                DeviceCard(
                  device = device,
                  isBusy = actionState.isBusy,
                  isRemoving = actionState.removingDeviceId == device.id,
                  isUpdatingLocation =
                    actionState.isUpdatingLocation && device.isThisDevice,
                  showLocationSettingsAction = actionState.showLocationSettingsAction,
                  onOpenLocationSettings = {
                    appContext.startActivity(
                      Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                  },
                  onRemove = { deviceToRemove = device },
                  onUpdateLocation = {
                    if (appContext.hasLocationPermission()) {
                      screenViewModel.updateCurrentDeviceLocation(account.uid)
                    } else {
                      showLocationDisclosure = true
                    }
                  },
                  isLostModeActive = isLostModeActive && device.isThisDevice,
                  onLostModeClick = {
                    if (isLostModeActive) {
                      requestOwnerVerification("Lost Mode is stopping on this phone.") {
                        LostModeLocationService.stop(appContext)
                        isLostModeActive = false
                        screenViewModel.setCurrentDeviceLostModeActive(account.uid, false)
                      }
                    } else if (device.remoteProtectionEnabled) {
                      LostModeLocationService.start(appContext, account.uid)
                      isLostModeActive = true
                      screenViewModel.setCurrentDeviceLostModeActive(account.uid, true)
                    } else {
                      startLostModeAfterPermission = true
                      showRemoteProtectionDisclosure = true
                    }
                  },
                  isAlarmActive = isAlarmActive && device.isThisDevice,
                  isScreenLockAdminActive = isScreenLockAdminActive,
                  onRemoteProtectionClick = {
                    if (device.remoteProtectionEnabled) {
                      val disableProtection = {
                        screenViewModel.setRemoteProtectionEnabled(account.uid, false) {
                          LostModeLocationService.stop(appContext)
                          AntiTheftAlarmService.stop(appContext, account.uid)
                          isLostModeActive = false
                          isAlarmActive = false
                          screenViewModel.setCurrentDeviceLostModeActive(account.uid, false)
                          screenViewModel.setAlarmActive(account.uid, false)
                        }
                      }
                      if (isTheftResponseActive) {
                        requestOwnerVerification(
                          "Lost Mode, the alarm, and Remote Protection are stopping on this phone.",
                        ) { disableProtection() }
                      } else {
                        disableProtection()
                      }
                    } else {
                      startLostModeAfterPermission = false
                      showRemoteProtectionDisclosure = true
                    }
                  },
                  onRemoteCommand = { command ->
                    pendingRemoteCommand = device to command
                  },
                  onStopLocalAlarm = {
                    requestOwnerVerification("The alarm on this phone is stopping.") {
                      AntiTheftAlarmService.stop(appContext, account.uid)
                      isAlarmActive = false
                      screenViewModel.setAlarmActive(account.uid, false)
                    }
                  },
                  onScreenLockClick = {
                    if (device.remoteLockEnabled) {
                      screenViewModel.setRemoteLockEnabled(account.uid, false)
                    } else if (isScreenLockAdminActive) {
                      screenViewModel.setRemoteLockEnabled(account.uid, true)
                    } else {
                      showScreenLockDisclosure = true
                    }
                  },
                )
              }
            }
        }

        item {
          Text(
            "Enable Remote Protection on each phone you want to locate or alarm remotely. Theft Mode stops only after owner verification.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (selectedTab == DashboardTab.ACCOUNT) {
        item {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Account", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(account.fullName.ifBlank { "PhoneGuard user" })
            Text(account.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
              "Email verified",
              color = MaterialTheme.colorScheme.primary,
              style = MaterialTheme.typography.labelLarge,
            )
            OutlinedButton(onClick = { showAccountSettings = true }) {
              Text("Manage account")
            }
          }
        }
      }
    }
  }

  if (showAccountSettings) {
    AlertDialog(
      onDismissRequest = { showAccountSettings = false },
      title = { Text("Account") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(account.fullName.ifBlank { "PhoneGuard user" }, fontWeight = FontWeight.SemiBold)
          Text(account.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text(
            "Email verified",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            val signOutNow = {
              showAccountSettings = false
              LostModeLocationService.stop(appContext)
              AntiTheftAlarmService.stop(appContext, account.uid)
              isLostModeActive = false
              isAlarmActive = false
              onLogout()
            }
            if (isTheftResponseActive) {
              showAccountSettings = false
              requestOwnerVerification(
                "Lost Mode, the alarm, and Remote Protection are stopping before signing out.",
              ) { signOutNow() }
            } else {
              signOutNow()
            }
          }
        ) {
          Text("Log out")
        }
      },
      dismissButton = {
        TextButton(onClick = { showAccountSettings = false }) { Text("Close") }
      },
    )
  }

  if (showScreenLockDisclosure) {
    AlertDialog(
      onDismissRequest = { showScreenLockDisclosure = false },
      title = { Text("Set up remote screen lock?") },
      text = {
        Text(
          "Android will ask you to activate PhoneGuard as a screen-lock administrator. " +
            "This permission can only lock the screen; it cannot change your PIN, unlock the phone, " +
            "or prevent shutdown. Set a PIN, pattern, or password first. You can revoke this " +
            "permission in Android security settings. Continue only on a device you own or manage.",
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showScreenLockDisclosure = false
            screenLockAdminLauncher.launch(RemoteScreenLock.activationIntent(appContext))
          },
        ) {
          Text("Continue to Android")
        }
      },
      dismissButton = {
        TextButton(onClick = { showScreenLockDisclosure = false }) { Text("Cancel") }
      },
    )
  }

  if (showRegisterDialog) {
    AlertDialog(
      onDismissRequest = {
        if (!actionState.isBusy) showRegisterDialog = false
      },
      title = { Text("Register this device") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(
            "This phone will be linked to ${account.email}. You can change its name later.",
            style = MaterialTheme.typography.bodyMedium,
          )
          OutlinedTextField(
            value = newDeviceName,
            onValueChange = { newDeviceName = it.take(40) },
            label = { Text("Device name") },
            singleLine = true,
            enabled = !actionState.isBusy,
          )
          Text(
            "PhoneGuard uses a random app installation ID, not your IMEI or serial number.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          actionState.message?.let {
            Text(
              it,
              color = if (actionState.isError) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.primary,
            )
          }
        }
      },
      confirmButton = {
        TextButton(
          enabled = !actionState.isBusy,
          onClick = { screenViewModel.registerThisDevice(account.uid, newDeviceName) },
        ) {
          Text(if (actionState.isRegistering) "Registering�" else "Register")
        }
      },
      dismissButton = {
        TextButton(
          enabled = !actionState.isBusy,
          onClick = { showRegisterDialog = false },
        ) {
          Text("Cancel")
        }
      },
    )
  }

  if (showLocationDisclosure) {
    AlertDialog(
      onDismissRequest = { showLocationDisclosure = false },
      title = { Text("Allow location access?") },
      text = {
        Text(
          "PhoneGuard uses this phone's location only when you tap Update location. " +
            "The last known coordinates and update time are saved to your account so you can view them here. " +
            "Location is not collected in the background.",
          style = MaterialTheme.typography.bodyMedium,
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showLocationDisclosure = false
            locationPermissionLauncher.launch(
              arrayOf(
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION,
              )
            )
          }
        ) {
          Text("Continue")
        }
      },
      dismissButton = {
        TextButton(onClick = { showLocationDisclosure = false }) {
          Text("Not now")
        }
      },
    )
  }

  if (showRemoteProtectionDisclosure) {
    AlertDialog(
      onDismissRequest = {
        showRemoteProtectionDisclosure = false
        startLostModeAfterPermission = false
      },
      title = { Text("Enable Remote Protection?") },
      text = {
        Text(
          "This explicitly opts this phone in to remote Lost Mode and alarm commands from your PhoneGuard account. " +
            "Android will ask for location and notifications. On Android 10 and later, background location is also " +
              "required so Lost Mode can continue visibly when the app is not open; newer Android versions send you to " +
              "App Settings to grant that separately. " +
              "Location is sent only while Lost Mode is active, about every 10 seconds, with " +
            "an ongoing notification and Stop control. Alarm playback is visible and can be stopped on the phone. " +
            "Remote commands use Firebase Cloud Messaging; delivery is not guaranteed.",
          style = MaterialTheme.typography.bodyMedium,
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showRemoteProtectionDisclosure = false
            val requestedPermissions =
              buildList {
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                  add(Manifest.permission.POST_NOTIFICATIONS)
                }
              }
            lostModePermissionLauncher.launch(requestedPermissions.toTypedArray())
          }
        ) {
          Text("Continue")
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            showRemoteProtectionDisclosure = false
            startLostModeAfterPermission = false
          }
        ) {
          Text("Not now")
        }
      },
    )
  }

  if (showBackgroundLocationSettingsDisclosure) {
    AlertDialog(
      onDismissRequest = {
        showBackgroundLocationSettingsDisclosure = false
        startLostModeAfterPermission = false
        screenViewModel.reportLostModePermissionDenied()
      },
      title = { Text("Allow location all the time") },
      text = {
        Text(
          "Android requires a separate App Settings change before PhoneGuard can activate Lost Mode while this phone is in the background. " +
            "Choose Location, then Allow all the time. PhoneGuard will still share location only while Lost Mode is active.",
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showBackgroundLocationSettingsDisclosure = false
            backgroundLocationSettingsLauncher.launch(
              Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", appContext.packageName, null),
              )
            )
          }
        ) {
          Text("Open App Settings")
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            showBackgroundLocationSettingsDisclosure = false
            startLostModeAfterPermission = false
            screenViewModel.reportLostModePermissionDenied()
          }
        ) {
          Text("Not now")
        }
      },
    )
  }

  if (showEditProfileDialog) {
    AlertDialog(
      onDismissRequest = { if (!profileBusy) { showEditProfileDialog = false; profileMessage = null } },
      title = { Text("Edit display name") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          OutlinedTextField(
            value = editName,
            onValueChange = { editName = it.take(60) },
            label = { Text("Full name") },
            singleLine = true,
            enabled = !profileBusy,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
          )
          if (profileBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
          profileMessage?.let { Text(it, color = if (profileError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        }
      },
      confirmButton = {
        TextButton(
          enabled = !profileBusy,
          onClick = {
            val trimmed = editName.trim()
            if (trimmed.isBlank()) { profileMessage = "Name cannot be blank."; profileError = true; return@TextButton }
            profileBusy = true; profileMessage = null
            uiScope.launch {
              try {
                val updated = FirebaseAuthRepository().updateProfile(trimmed)
                profileMessage = "Name updated successfully."
                profileError = false
                showEditProfileDialog = false
                profileBusy = false
                onAccountUpdated(updated)
              } catch (e: Exception) {
                profileMessage = e.message ?: "Could not update name."
                profileError = true
                profileBusy = false
              }
            }
          },
        ) { Text(if (profileBusy) "Saving…" else "Save") }
      },
      dismissButton = {
        TextButton(enabled = !profileBusy, onClick = { showEditProfileDialog = false; profileMessage = null }) { Text("Cancel") }
      },
    )
  }

  if (showChangePasswordDialog) {
    AlertDialog(
      onDismissRequest = { if (!profileBusy) { showChangePasswordDialog = false; profileMessage = null; editCurrentPassword = ""; editNewPassword = ""; editConfirmPassword = "" } },
      title = { Text("Change password") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          com.phoneguard.app.ui.auth.AuthPasswordField(value = editCurrentPassword, onValueChange = { editCurrentPassword = it }, label = "Current password", enabled = !profileBusy)
          com.phoneguard.app.ui.auth.AuthPasswordField(value = editNewPassword, onValueChange = { editNewPassword = it }, label = "New password (8+ characters)", enabled = !profileBusy)
          com.phoneguard.app.ui.auth.AuthPasswordField(value = editConfirmPassword, onValueChange = { editConfirmPassword = it }, label = "Confirm new password", enabled = !profileBusy)
          if (profileBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
          profileMessage?.let { Text(it, color = if (profileError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        }
      },
      confirmButton = {
        TextButton(
          enabled = !profileBusy,
          onClick = {
            when {
              editCurrentPassword.isBlank() -> { profileMessage = "Enter your current password."; profileError = true; return@TextButton }
              editNewPassword.length < 8 -> { profileMessage = "New password must be at least 8 characters."; profileError = true; return@TextButton }
              editNewPassword != editConfirmPassword -> { profileMessage = "New passwords do not match."; profileError = true; return@TextButton }
              editNewPassword == editCurrentPassword -> { profileMessage = "New password must differ from current."; profileError = true; return@TextButton }
            }
            profileBusy = true; profileMessage = null
            uiScope.launch {
              try {
                FirebaseAuthRepository().changePassword(editCurrentPassword, editNewPassword)
                profileMessage = "Password changed successfully."
                profileError = false
                showChangePasswordDialog = false
                editCurrentPassword = ""; editNewPassword = ""; editConfirmPassword = ""
                profileBusy = false
              } catch (e: Exception) {
                profileMessage = e.message ?: "Could not change password. Check your current password."
                profileError = true
                profileBusy = false
              }
            }
          },
        ) { Text(if (profileBusy) "Saving…" else "Change password") }
      },
      dismissButton = {
        TextButton(enabled = !profileBusy, onClick = { showChangePasswordDialog = false; profileMessage = null; editCurrentPassword = ""; editNewPassword = ""; editConfirmPassword = "" }) { Text("Cancel") }
      },
    )
  }

  pendingProtectedAction?.let {
    AlertDialog(
      onDismissRequest = {
        if (!actionState.isBusy) {
          pendingProtectedAction = null
          pendingProtectedActionLabel = ""
        }
      },
      title = { Text("Verify this phone's owner") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(
            "Stopping Lost Mode, the alarm, Remote Protection, or signing out while PhoneGuard is " +
              "responding to a lost phone requires this PhoneGuard account's email and password. " +
              "Action: ${pendingProtectedActionLabel.ifBlank { "stop the lost-phone response" }}.",
            style = MaterialTheme.typography.bodyMedium,
          )
          OutlinedTextField(
            value = recoveryEmail,
            onValueChange = { recoveryEmail = it },
            label = { Text("Account email") },
            singleLine = true,
            enabled = !actionState.isBusy,
          )
          OutlinedTextField(
            value = recoveryPassword,
            onValueChange = { recoveryPassword = it },
            label = { Text("Account password") },
            singleLine = true,
            enabled = !actionState.isBusy,
          )
          actionState.message?.let {
            Text(
              it,
              color = if (actionState.isError) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.primary,
            )
          }
        }
      },
      confirmButton = {
        TextButton(
          enabled = !actionState.isBusy,
          onClick = {
            screenViewModel.verifyOwnerAndRun(
              account.uid,
              recoveryEmail,
              recoveryPassword,
              pendingProtectedActionLabel.ifBlank { "The lost-phone response is stopping." },
            ) {
              pendingProtectedAction?.invoke()
              pendingProtectedAction = null
              pendingProtectedActionLabel = ""
            }
          },
        ) {
          Text(if (actionState.isVerifyingOwner) "Verifying�" else "Verify and continue")
        }
      },
      dismissButton = {
        TextButton(
          enabled = !actionState.isBusy,
          onClick = {
            pendingProtectedAction = null
            pendingProtectedActionLabel = ""
          }
        ) {
          Text("Cancel")
        }
      },
    )
  }

  pendingRemoteCommand?.let { (device, command) ->
    val commandLabel =
      when (command) {
        DeviceCommand.START_LOST_MODE -> "start Lost Mode"
        DeviceCommand.STOP_LOST_MODE -> "stop Lost Mode"
        DeviceCommand.LOCK_SCREEN -> "lock the screen"
        DeviceCommand.TRIGGER_ALARM -> "trigger the alarm"
        DeviceCommand.STOP_ALARM -> "stop the alarm"
        else -> command.wireValue.replace('_', ' ')
      }
    AlertDialog(
      onDismissRequest = { pendingRemoteCommand = null },
      title = { Text("Send remote command?") },
      text = {
        Text(
          "Send a request to ${device.name} to $commandLabel? The phone must be online and have Remote Protection enabled. " +
            "Firebase acceptance does not confirm delivery.",
        )
      },
      confirmButton = {
        TextButton(
          enabled = !actionState.isBusy,
          onClick = {
            screenViewModel.sendDeviceCommand(device.id, command)
            pendingRemoteCommand = null
          },
        ) {
          Text("Send")
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingRemoteCommand = null }) { Text("Cancel") }
      },
    )
  }

  deviceToRemove?.let { device ->
    AlertDialog(
      onDismissRequest = {
        if (!actionState.isBusy) deviceToRemove = null
      },
      title = { Text("Remove ${device.name}?") },
      text = {
        Text("This only unlinks the device from your PhoneGuard account. It does not uninstall the app.")
      },
      confirmButton = {
        TextButton(
          enabled = !actionState.isBusy,
          onClick = {
            if (device.isThisDevice) {
              LostModeLocationService.stop(appContext)
              isLostModeActive = false
            }
            screenViewModel.removeDevice(account.uid, device.id)
            deviceToRemove = null
          },
        ) {
          Text(if (actionState.removingDeviceId == device.id) "Removing�" else "Remove")
        }
      },
      dismissButton = {
        TextButton(
          enabled = !actionState.isBusy,
          onClick = { deviceToRemove = null },
        ) {
          Text("Cancel")
        }
      },
    )
  }
}

@Composable
private fun UpdateBanner(
  isRequired: Boolean,
  downloadUrl: String,
  appContext: android.content.Context,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(
      containerColor = if (isRequired) MaterialTheme.colorScheme.errorContainer
      else MaterialTheme.colorScheme.primaryContainer,
    ),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          if (isRequired) "Update required" else "Update available",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
          color = if (isRequired) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
          if (isRequired) "You must update PhoneGuard to continue using remote features."
          else "A new version of PhoneGuard is available.",
          style = MaterialTheme.typography.bodySmall,
          color = if (isRequired) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
        )
      }
      TextButton(
        onClick = {
          appContext.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl))
              .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          )
        },
      ) {
        Text(
          "Update",
          fontWeight = FontWeight.Bold,
          color = if (isRequired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}

@Composable
private fun ProtectionOverview(devices: List<RegisteredDevice>) {
  val protectedCount = devices.count(RegisteredDevice::remoteProtectionEnabled)
  val title =
    when {
      devices.isEmpty() -> "Protection not set up"
      protectedCount == devices.size -> "Remote Protection is enabled"
      protectedCount > 0 -> "Protection needs attention"
      else -> "Protection not set up"
    }
  val description =
    if (devices.isEmpty()) {
      "0 devices registered. Register a device to start your protection overview."
    } else {
      "$protectedCount of ${devices.size} devices have Remote Protection enabled"
    }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(24.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(20.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Surface(
        modifier = Modifier.size(52.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
      ) {
        Box(contentAlignment = Alignment.Center) {
          Text(
            "PG",
            color = MaterialTheme.colorScheme.onPrimary,
            fontWeight = FontWeight.Bold,
          )
        }
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          title,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.secondary,
        )
        Spacer(Modifier.height(4.dp))
        Text(description, style = MaterialTheme.typography.bodyMedium)
      }
    }
  }
}

@Composable
private fun EmptyDevicesCard() {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        "No devices registered",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        "Your account is ready. Device registration is the next setup step.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun DeviceCard(
  device: RegisteredDevice,
  isBusy: Boolean,
  isRemoving: Boolean,
  isUpdatingLocation: Boolean,
  showLocationSettingsAction: Boolean,
  onOpenLocationSettings: () -> Unit,
  isLostModeActive: Boolean,
  isAlarmActive: Boolean,
  isScreenLockAdminActive: Boolean,
  onRemove: () -> Unit,
  onUpdateLocation: () -> Unit,
  onLostModeClick: () -> Unit,
  onRemoteProtectionClick: () -> Unit,
  onRemoteCommand: (DeviceCommand) -> Unit,
  onStopLocalAlarm: () -> Unit,
  onScreenLockClick: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      val modelName = listOfNotNull(device.manufacturer, device.model).joinToString(" ")
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(15.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
        ) {
          Box(
            modifier = Modifier.size(54.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              "?",
              color = MaterialTheme.colorScheme.primary,
              style = MaterialTheme.typography.headlineSmall,
            )
          }
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(device.name, style = MaterialTheme.typography.titleMedium)
          if (modelName.isNotBlank()) {
            Text(modelName, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          device.batteryLevel?.let {
            Text(
              "Battery $it%",
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = MaterialTheme.typography.labelMedium,
            )
          }
        }
        if (device.isThisDevice) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
          ) {
            Text(
              "THIS DEVICE",
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
              color = MaterialTheme.colorScheme.primary,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
      Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
      ) {
        Column(
          modifier = Modifier.padding(15.dp),
          verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Text(
            "LAST KNOWN LOCATION",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
          )
          device.lastLocation?.let { location ->
            Text(
              String.format(Locale.US, "%.5f, %.5f", location.latitude, location.longitude),
              style = MaterialTheme.typography.titleMedium,
            )
            device.locationUpdatedAt?.let { updatedAt ->
              Text(
                "Updated ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(updatedAt)}" +
                  if (device.isLostModeActive) " � Live" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          } ?: Text(
            "No location shared yet",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      HorizontalDivider()
      if (device.isLostModeActive || device.isAlarmActive) {
        Row(
          modifier = Modifier.padding(top = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (device.isLostModeActive) {
            StatusChip(label = "Lost Mode active", color = MaterialTheme.colorScheme.tertiary)
          }
          if (device.isAlarmActive) {
            StatusChip(label = "Alarm active", color = MaterialTheme.colorScheme.tertiary)
          }
        }
      }
      if (device.isThisDevice) {
        OutlinedButton(
          onClick = onUpdateLocation,
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(if (isUpdatingLocation) "Updating location�" else "Update location")
        }
        if (showLocationSettingsAction) {
          TextButton(
            onClick = onOpenLocationSettings,
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Open this phone's location settings")
          }
        }
        Button(
          onClick = onLostModeClick,
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(if (isLostModeActive) "Stop Lost Mode" else "Enable Lost Mode")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = onRemoteProtectionClick,
            enabled = !isBusy,
            modifier = Modifier.weight(1f),
          ) {
            Text(
              if (device.remoteProtectionEnabled) "Protection on"
              else "Enable protection",
            )
          }
          OutlinedButton(
            onClick = onScreenLockClick,
            enabled = !isBusy,
            modifier = Modifier.weight(1f),
          ) {
            Text(if (device.remoteLockEnabled) "Screen lock on" else "Set up screen lock")
          }
        }
        Text(
          when {
            device.remoteLockEnabled && !isScreenLockAdminActive ->
              "Screen lock is enabled, but Android admin access is off on this phone. Re-enable it here."
            device.remoteLockEnabled ->
              "Screen lock is enabled. Keep a secure PIN, pattern, or password set."
            else -> ""
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isAlarmActive) {
          OutlinedButton(
            onClick = onStopLocalAlarm,
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Stop alarm on this phone")
          }
        }
      }
      StatusChip(
        label = if (device.remoteProtectionEnabled) "Remote Protection enabled" else "Remote Protection off",
        color = if (device.remoteProtectionEnabled) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (!device.isThisDevice && device.remoteProtectionEnabled) {
        Button(
          onClick = { onRemoteCommand(DeviceCommand.START_THEFT_MODE) },
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Report this phone lost")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          if (device.remoteLockEnabled) {
            OutlinedButton(
              onClick = { onRemoteCommand(DeviceCommand.LOCK_SCREEN) },
              enabled = !isBusy,
              modifier = Modifier.weight(1f),
            ) {
              Text("Lock screen")
            }
          }
          OutlinedButton(
            onClick = { onRemoteCommand(DeviceCommand.STOP_THEFT_MODE) },
            enabled = !isBusy,
            modifier = Modifier.weight(1f),
          ) {
            Text("Mark recovered")
          }
        }
      }
      device.lastSeen?.let {
        Text(
          "Last seen ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(it)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      TextButton(onClick = onRemove, enabled = !isBusy) {
        Text(if (isRemoving) "Removing�" else "Remove device")
      }
    }
  }
}

@Composable
private fun StatusChip(
  label: String,
  color: androidx.compose.ui.graphics.Color,
) {
  Surface(
    shape = CircleShape,
    color = color.copy(alpha = 0.1f),
  ) {
    Text(
      label,
      modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
      color = color,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
    )
  }
}

private fun android.content.Context.hasLocationPermission(): Boolean =
  checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
    checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

@Composable
private fun LoadingCard() {
  Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
    CircularProgressIndicator()
  }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(message, color = MaterialTheme.colorScheme.onErrorContainer)
      TextButton(onClick = onRetry) { Text("Retry") }
    }
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun DashboardPreview() {
  PhoneGuardTheme(darkTheme = false) {
    ProtectionOverview(devices = emptyList())
  }
}
