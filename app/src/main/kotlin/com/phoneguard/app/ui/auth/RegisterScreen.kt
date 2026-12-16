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
import androidx.compose.ui.unit.dp

@Composable
fun RegisterScreen(
  state: AuthUiState,
  onRegister: (String, String, String, String) -> Unit,
  onLogin: () -> Unit,
) {
  var fullName by remember { mutableStateOf("") }
  var email by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }
  var confirmation by remember { mutableStateOf("") }

  AuthPage(title = "Create account", subtitle = "Start protecting your phone with PhoneGuard.") {
    Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      AuthTextField(value = fullName, onValueChange = { fullName = it }, label = "Full name")
      AuthTextField(
        value = email,
        onValueChange = { email = it },
        label = "Email address",
        keyboardType = androidx.compose.ui.text.input.KeyboardType.Email,
      )
      AuthPasswordField(value = password, onValueChange = { password = it }, label = "Password")
      AuthPasswordField(
        value = confirmation,
        onValueChange = { confirmation = it },
        label = "Confirm password",
      )
      Text(
        text = "Use at least 8 characters, including uppercase, lowercase, and a number.",
        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
      )
      AuthFeedback(state)
      AuthPrimaryButton(label = "Create account", loading = state.isLoading) {
        onRegister(fullName, email, password, confirmation)
      }
      Spacer(Modifier.height(4.dp))
      Text("Already have an account?")
      AuthLink(label = "Log in", onClick = onLogin)
    }
  }
}
