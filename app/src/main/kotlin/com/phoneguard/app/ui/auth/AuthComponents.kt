package com.phoneguard.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
internal fun AuthPage(
  title: String,
  subtitle: String,
  content: @Composable () -> Unit,
) {
  Column(
    modifier =
      Modifier.fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.padding(bottom = 16.dp),
    ) {
      Text(
        text = "PG",
        color = MaterialTheme.colorScheme.onPrimary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 19.dp, vertical = 15.dp),
      )
    }
    Text(
      text = "PhoneGuard",
      style = MaterialTheme.typography.headlineSmall,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.secondary,
    )
    Spacer(Modifier.height(24.dp))
    Text(
      text = title,
      style = MaterialTheme.typography.headlineMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.secondary,
    )
    Spacer(Modifier.height(8.dp))
    Text(
      text = subtitle,
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(24.dp))
    content()
  }
}

@Composable
internal fun AuthTextField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  modifier: Modifier = Modifier,
  keyboardType: KeyboardType = KeyboardType.Text,
  imeAction: ImeAction = ImeAction.Next,
  enabled: Boolean = true,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    singleLine = true,
    enabled = enabled,
    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
      keyboardType = keyboardType,
      imeAction = imeAction,
    ),
    shape = RoundedCornerShape(14.dp),
    modifier = modifier.fillMaxWidth(),
  )
}

@Composable
internal fun AuthPasswordField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  imeAction: ImeAction = ImeAction.Done,
) {
  val visible = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    singleLine = true,
    enabled = enabled,
    visualTransformation = if (visible.value) VisualTransformation.None else PasswordVisualTransformation(),
    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
      keyboardType = KeyboardType.Password,
      imeAction = imeAction,
    ),
    trailingIcon = {
      TextButton(onClick = { visible.value = !visible.value }, contentPadding = PaddingValues(4.dp)) {
        Text(if (visible.value) "Hide" else "Show")
      }
    },
    shape = RoundedCornerShape(14.dp),
    modifier = modifier.fillMaxWidth(),
  )
}

@Composable
internal fun AuthPrimaryButton(
  label: String,
  loading: Boolean,
  enabled: Boolean = true,
  onClick: () -> Unit,
) {
  Button(
    onClick = onClick,
    enabled = enabled && !loading,
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier.fillMaxWidth().height(52.dp),
  ) {
    if (loading) {
      CircularProgressIndicator(
        modifier = Modifier.height(22.dp),
        strokeWidth = 2.dp,
        color = MaterialTheme.colorScheme.onPrimary,
      )
    } else {
      Text(label)
    }
  }
}

@Composable
internal fun AuthFeedback(state: AuthUiState) {
  state.message?.let { message ->
    Text(
      text = message,
      color =
        if (state.messageIsError) MaterialTheme.colorScheme.error
        else MaterialTheme.colorScheme.primary,
      style = MaterialTheme.typography.bodyMedium,
      modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    )
  }
}

@Composable
internal fun AuthLink(label: String, onClick: () -> Unit) {
  TextButton(onClick = onClick) { Text(label) }
}

@Composable
fun AuthStartupScreen(state: AuthUiState, onRetry: () -> Unit) {
  Column(
    modifier = Modifier.fillMaxSize().padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    if (state.isLoading) {
      CircularProgressIndicator()
    } else {
      Text(
        text = "PhoneGuard could not check your account.",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.secondary,
      )
      AuthFeedback(state)
      Button(onClick = onRetry) { Text("Retry") }
    }
  }
}
