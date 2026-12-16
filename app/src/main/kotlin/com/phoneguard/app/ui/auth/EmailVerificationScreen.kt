package com.phoneguard.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
fun EmailVerificationScreen(
  state: AuthUiState,
  session: AuthSession.VerificationRequired,
  onRetryProfile: (String) -> Unit,
  onResend: () -> Unit,
  onRefresh: () -> Unit,
  onSignOut: () -> Unit,
) {
  val lifecycleOwner = LocalLifecycleOwner.current
  val refreshVerification by rememberUpdatedState(onRefresh)
  var fullName by remember(session.fullName) { mutableStateOf(session.fullName) }

  LaunchedEffect(session.email, session.profileNeedsSetup) {
    if (!session.profileNeedsSetup) onRefresh()
  }

  DisposableEffect(lifecycleOwner, session.profileNeedsSetup) {
    if (session.profileNeedsSetup) {
      onDispose {}
    } else {
      val observer =
        LifecycleEventObserver { _, event ->
          if (event == Lifecycle.Event.ON_RESUME) {
            refreshVerification()
          }
        }
      lifecycleOwner.lifecycle.addObserver(observer)
      onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
  }

  AuthPage(
    title = if (session.profileNeedsSetup) "Finish account setup" else "Verify your email",
    subtitle =
      if (session.profileNeedsSetup) {
        "Your account exists, but its profile needs to be saved before you can continue."
      } else {
        "Open the verification link sent to ${session.email}, then return here."
      },
  ) {
    Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (session.profileNeedsSetup) {
        AuthTextField(
          value = fullName,
          onValueChange = { fullName = it },
          label = "Full name",
        )
        AuthPrimaryButton(label = "Retry account setup", loading = state.isLoading) {
          onRetryProfile(fullName)
        }
      } else {
        Text("Verification link sent to ${session.email}")
        Text("We’ll check automatically when you return to PhoneGuard.")
        AuthPrimaryButton(label = "Resend verification email", loading = state.isLoading) {
          onResend()
        }
      }
      AuthFeedback(state)
      AuthPrimaryButton(
        label = "Check verification status",
        loading = state.isLoading,
        enabled = !session.profileNeedsSetup,
        onClick = onRefresh,
      )
      AuthLink(label = "Sign out", onClick = onSignOut)
    }
  }
}
