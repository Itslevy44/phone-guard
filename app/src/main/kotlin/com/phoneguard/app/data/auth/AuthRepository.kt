package com.phoneguard.app.data.auth

data class AuthAccount(
  val uid: String,
  val email: String,
  val fullName: String,
  val emailVerified: Boolean,
  val profileSaved: Boolean = true,
)

data class RegistrationOutcome(
  val account: AuthAccount,
  val profileSaved: Boolean,
  val verificationSent: Boolean,
)

interface AuthRepository {
  suspend fun currentAccount(): AuthAccount?
  suspend fun signIn(email: String, password: String): AuthAccount
  suspend fun register(fullName: String, email: String, password: String): RegistrationOutcome
  suspend fun saveProfile(fullName: String): AuthAccount
  suspend fun updateProfile(fullName: String): AuthAccount
  suspend fun changePassword(currentPassword: String, newPassword: String)
  suspend fun resendVerification()
  suspend fun sendPasswordReset(email: String)
  suspend fun signOut()
}
