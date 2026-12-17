package com.phoneguard.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.phoneguard.app.data.auth.AuthAccount
import com.phoneguard.app.data.auth.AuthRepository
import com.phoneguard.app.data.auth.RegistrationOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AuthSession {
  data object Loading : AuthSession
  data object SessionLoadFailed : AuthSession
  data object SignedOut : AuthSession
  data class VerificationRequired(
    val email: String,
    val fullName: String,
    val profileNeedsSetup: Boolean,
  ) : AuthSession
  data class SignedIn(val account: AuthAccount) : AuthSession
}

data class AuthUiState(
  val session: AuthSession = AuthSession.Loading,
  val isLoading: Boolean = true,
  val message: String? = null,
  val messageIsError: Boolean = false,
)

class AuthViewModel(private val repository: AuthRepository) : ViewModel() {
  private val mutableUiState = MutableStateFlow(AuthUiState())
  val uiState: StateFlow<AuthUiState> = mutableUiState.asStateFlow()

  init {
    viewModelScope.launch {
      try {
        updateSession(repository.currentAccount())
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        mutableUiState.value =
          AuthUiState(
            session = AuthSession.SessionLoadFailed,
            isLoading = false,
            message = exception.toUserMessage(),
            messageIsError = true,
          )
      }
    }
  }

  fun signIn(email: String, password: String) {
    val cleanEmail = email.trim()
    validateEmail(cleanEmail)?.let { showError(it); return }
    if (password.isBlank()) {
      showError("Enter your password.")
      return
    }
    perform {
      val account = repository.signIn(cleanEmail, password)
      updateSession(account)
      if (!account.emailVerified) {
        setMessage("Verify your email address to continue.", isError = false)
      }
    }
  }

  fun register(fullName: String, email: String, password: String, confirmation: String) {
    val cleanName = fullName.trim()
    val cleanEmail = email.trim()
    val emailError = validateEmail(cleanEmail)
    val passwordError = validatePassword(password)
    when {
      cleanName.isBlank() -> showError("Enter your full name.")
      emailError != null -> showError(emailError)
      passwordError != null -> showError(passwordError)
      password != confirmation -> showError("The passwords do not match.")
      else -> perform {
        val result = repository.register(cleanName, cleanEmail, password)
        updateSession(result)
        setMessage(
          when {
            !result.profileSaved ->
              "Your account was created, but profile setup did not finish. Retry setup below."
            !result.verificationSent ->
              "Your profile is saved, but the verification email could not be sent. Retry below."
            else -> "Account created. Check your inbox for the verification link."
          },
          isError = !result.profileSaved || !result.verificationSent,
        )
      }
    }
  }

  fun retryProfileSetup(fullName: String) {
    val cleanName = fullName.trim()
    if (cleanName.isBlank()) {
      showError("Enter your full name to finish profile setup.")
      return
    }
    perform {
      val account = repository.saveProfile(cleanName)
      updateSession(account)
      setMessage(
        if (account.emailVerified) "Account setup is complete."
        else "Profile saved. Check your inbox for the verification link.",
        isError = false,
      )
    }
  }

  fun resendVerification() {
    perform {
      repository.resendVerification()
      setMessage("A new verification email has been sent.", isError = false)
    }
  }

  fun refreshVerification() {
    perform {
      updateSession(repository.currentAccount())
      if (mutableUiState.value.session is AuthSession.VerificationRequired) {
        setMessage("Your email is not verified yet. Open the link in your inbox, then try again.", false)
      }
    }
  }

  fun sendPasswordReset(email: String) {
    val cleanEmail = email.trim()
    validateEmail(cleanEmail)?.let { showError(it); return }
    perform {
      repository.sendPasswordReset(cleanEmail)
      setMessage(
        "If an account exists for this address, password reset instructions will arrive shortly.",
        isError = false,
      )
    }
  }

  fun updateProfile(fullName: String) {
    val trimmed = fullName.trim()
    if (trimmed.isBlank()) { showError("Enter your full name."); return }
    if (trimmed.length > 60) { showError("Name must be 60 characters or fewer."); return }
    perform {
      val account = repository.updateProfile(trimmed)
      updateSession(account)
      setMessage("Profile updated successfully.", isError = false)
    }
  }

  fun changePassword(currentPassword: String, newPassword: String, confirmation: String) {
    val passwordError = validatePassword(newPassword)
    when {
      currentPassword.isBlank() -> { showError("Enter your current password."); return }
      passwordError != null -> { showError(passwordError); return }
      newPassword != confirmation -> { showError("New passwords do not match."); return }
      newPassword == currentPassword -> { showError("New password must be different from the current one."); return }
    }
    perform {
      repository.changePassword(currentPassword, newPassword)
      setMessage("Password changed. Use your new password next time you sign in.", isError = false)
    }
  }

  fun signOut() {
    perform {
      repository.signOut()
      mutableUiState.value = AuthUiState(session = AuthSession.SignedOut, isLoading = false)
    }
  }

  fun clearMessage() {
    mutableUiState.value = mutableUiState.value.copy(message = null, messageIsError = false)
  }

  fun retrySessionLoad() {
    if (mutableUiState.value.isLoading) return
    mutableUiState.value = AuthUiState(session = AuthSession.Loading, isLoading = true)
    viewModelScope.launch {
      try {
        updateSession(repository.currentAccount())
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        mutableUiState.value =
          AuthUiState(
            session = AuthSession.SessionLoadFailed,
            isLoading = false,
            message = exception.toUserMessage(),
            messageIsError = true,
          )
      }
    }
  }

  private fun perform(action: suspend () -> Unit) {
    if (mutableUiState.value.isLoading) return
    mutableUiState.value = mutableUiState.value.copy(isLoading = true, message = null)
    viewModelScope.launch {
      try {
        action()
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (exception: Exception) {
        setMessage(exception.toUserMessage(), isError = true)
      } finally {
        mutableUiState.value = mutableUiState.value.copy(isLoading = false)
      }
    }
  }

  private fun updateSession(account: AuthAccount?) {
    mutableUiState.value =
      mutableUiState.value.copy(
        session =
          when {
            account == null -> AuthSession.SignedOut
            !account.profileSaved || account.fullName.isBlank() ->
              AuthSession.VerificationRequired(
                account.email,
                account.fullName,
                profileNeedsSetup = true,
              )
            account.emailVerified -> AuthSession.SignedIn(account)
            else ->
              AuthSession.VerificationRequired(
                account.email,
                account.fullName,
                profileNeedsSetup = false,
              )
          },
        isLoading = false,
      )
  }

  private fun updateSession(result: RegistrationOutcome) {
    mutableUiState.value =
      mutableUiState.value.copy(
        session =
          if (result.profileSaved) {
            AuthSession.VerificationRequired(
              result.account.email,
              result.account.fullName,
              profileNeedsSetup = false,
            )
          } else {
            AuthSession.VerificationRequired(
              result.account.email,
              result.account.fullName,
              profileNeedsSetup = true,
            )
          },
        isLoading = false,
      )
  }

  private fun showError(message: String) {
    setMessage(message, isError = true)
  }

  private fun setMessage(message: String, isError: Boolean) {
    mutableUiState.value =
      mutableUiState.value.copy(message = message, messageIsError = isError, isLoading = false)
  }
}

private fun Exception.toUserMessage(): String =
  when (this) {
    is FirebaseAuthException ->
      when (errorCode) {
        "ERROR_INVALID_EMAIL" -> "That email address is not valid."
        "ERROR_USER_NOT_FOUND", "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" ->
          "The email or password is incorrect."
        "ERROR_EMAIL_ALREADY_IN_USE" -> "An account already uses this email address. Try signing in."
        "ERROR_WEAK_PASSWORD" -> "Choose a stronger password with at least 8 characters."
        "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Wait a little and try again."
        "ERROR_NETWORK_REQUEST_FAILED" -> "Unable to connect. Check your internet connection."
        else -> "Authentication could not be completed. Check your details and try again."
      }
    is FirebaseFirestoreException ->
      "Profile storage failed. Check your Firestore rules and connection, then retry."
    else -> message?.takeIf(String::isNotBlank)
      ?: "Something went wrong. Check your connection and try again."
  }
