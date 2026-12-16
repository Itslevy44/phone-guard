package com.phoneguard.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun ForgotPasswordScreen(
  state: AuthUiState,
  onSendReset: (String) -> Unit,
  onBackToLogin: () -> Unit,
) {
  var email by remember { mutableStateOf("") }
  AuthPage(
    title = "Reset password",
    subtitle = "Enter your email and we’ll send password reset instructions.",
  ) {
    Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      AuthTextField(
        value = email,
        onValueChange = { email = it },
        label = "Email address",
        keyboardType = KeyboardType.Email,
      )
      AuthFeedback(state)
      AuthPrimaryButton(label = "Send reset email", loading = state.isLoading) {
        onSendReset(email)
      }
      AuthLink(label = "Back to login", onClick = onBackToLogin)
      Text("We won’t reveal whether an email address is registered.")
    }
  }
}
