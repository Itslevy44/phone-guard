package com.phoneguard.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.phoneguard.app.data.auth.FirebaseAuthRepository
import com.phoneguard.app.ui.auth.AuthSession
import com.phoneguard.app.ui.auth.AuthStartupScreen
import com.phoneguard.app.ui.auth.AuthViewModel
import com.phoneguard.app.ui.auth.EmailVerificationScreen
import com.phoneguard.app.ui.auth.ForgotPasswordScreen
import com.phoneguard.app.ui.auth.LoginScreen
import com.phoneguard.app.ui.auth.RegisterScreen
import com.phoneguard.app.ui.main.MainScreen

@Composable
fun MainNavigation() {
  val backStack = rememberNavBackStack(AuthLoading)
  val authViewModel: AuthViewModel = viewModel { AuthViewModel(FirebaseAuthRepository()) }
  val authState by authViewModel.uiState.collectAsStateWithLifecycle()

  LaunchedEffect(authState.session) {
    when (val session = authState.session) {
      AuthSession.Loading, AuthSession.SessionLoadFailed -> Unit
      AuthSession.SignedOut -> {
        if (backStack.lastOrNull() == AuthLoading ||
          backStack.lastOrNull() == Main ||
          backStack.lastOrNull() == VerifyEmail
        ) {
          backStack.clear()
          backStack.add(Login)
        }
      }
      is AuthSession.VerificationRequired -> {
        backStack.clear()
        backStack.add(VerifyEmail)
      }
      is AuthSession.SignedIn -> {
        backStack.clear()
        backStack.add(Main)
      }
    }
  }

  NavDisplay(
    backStack = backStack,
    onBack = {
      if (backStack.lastOrNull() != Login && backStack.size > 1) {
        backStack.removeLastOrNull()
      }
    },
    entryProvider =
      entryProvider {
        entry<AuthLoading> {
          if (authState.session == AuthSession.SessionLoadFailed) {
            AuthStartupScreen(authState, authViewModel::retrySessionLoad)
          } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              CircularProgressIndicator()
            }
          }
        }
        entry<Login> {
          LoginScreen(
            state = authState,
            onLogin = authViewModel::signIn,
            onRegister = {
              authViewModel.clearMessage()
              backStack.add(Register)
            },
            onForgotPassword = {
              authViewModel.clearMessage()
              backStack.add(ForgotPassword)
            },
          )
        }
        entry<Register> {
          RegisterScreen(
            state = authState,
            onRegister = authViewModel::register,
            onLogin = {
              authViewModel.clearMessage()
              backStack.removeLastOrNull()
            },
          )
        }
        entry<ForgotPassword> {
          ForgotPasswordScreen(
            state = authState,
            onSendReset = authViewModel::sendPasswordReset,
            onBackToLogin = {
              authViewModel.clearMessage()
              backStack.removeLastOrNull()
            },
          )
        }
        entry<VerifyEmail> {
          val verificationSession = authState.session as? AuthSession.VerificationRequired
          if (verificationSession != null) {
            EmailVerificationScreen(
              state = authState,
              session = verificationSession,
              onRetryProfile = authViewModel::retryProfileSetup,
              onResend = authViewModel::resendVerification,
              onRefresh = authViewModel::refreshVerification,
              onSignOut = authViewModel::signOut,
            )
          } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              CircularProgressIndicator()
            }
          }
        }
        entry<Main> {
          val signedInAccount = authState.session as? AuthSession.SignedIn
          if (signedInAccount != null) {
          MainScreen(
            account = signedInAccount.account,
            onLogout = authViewModel::signOut,
            onAccountUpdated = { updated ->
              // Refresh the session so the new name appears immediately
              authViewModel.refreshVerification()
            },
          )
          } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              CircularProgressIndicator()
            }
          }
        }
      },
  )
}
