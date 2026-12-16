package com.phoneguard.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun LoginScreen(
  state: AuthUiState,
  onLogin: (String, String) -> Unit,
  onRegister: () -> Unit,
  onForgotPassword: () -> Unit,
) {
  var email by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }

  AuthPage(title = "Welcome back", subtitle = "Sign in to protect your devices.") {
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
      AuthPasswordField(
        value = password,
        onValueChange = { password = it },
        label = "Password",
        imeAction = ImeAction.Done,
      )
      AuthLink(label = "Forgot password?") { onForgotPassword() }
      AuthFeedback(state)
      AuthPrimaryButton(label = "Log in", loading = state.isLoading) {
        onLogin(email, password)
      }
      Spacer(Modifier.height(4.dp))
      Text("New to PhoneGuard?")
      AuthLink(label = "Create an account", onClick = onRegister)
    }
  }
}
