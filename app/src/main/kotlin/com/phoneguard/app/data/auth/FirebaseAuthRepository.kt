package com.phoneguard.app.data.auth

import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

class FirebaseAuthRepository(
  private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
  private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
) : AuthRepository {
  override suspend fun currentAccount(): AuthAccount? {
    val user = auth.currentUser ?: return null
    user.reload().await()
    val refreshedUser = auth.currentUser ?: return null
    val profile =
      firestore.collection(USERS_COLLECTION).document(refreshedUser.uid).get().await()
    val fullName =
      profile.getString(FULL_NAME_FIELD)?.takeIf(String::isNotBlank)
        ?: refreshedUser.displayName.orEmpty()
    return AuthAccount(
      uid = refreshedUser.uid,
      email = refreshedUser.email.orEmpty(),
      fullName = fullName,
      emailVerified = refreshedUser.isEmailVerified,
      profileSaved = profile.exists(),
    )
  }

  override suspend fun signIn(email: String, password: String): AuthAccount {
    val user = auth.signInWithEmailAndPassword(email, password).await().user
      ?: error("Firebase sign-in completed without returning an account.")
    user.reload().await()
    val refreshedUser = auth.currentUser
      ?: error("The signed-in account is no longer available.")
    val profile = firestore.collection(USERS_COLLECTION).document(refreshedUser.uid).get().await()
    return AuthAccount(
      uid = refreshedUser.uid,
      email = refreshedUser.email.orEmpty(),
      fullName =
        profile.getString(FULL_NAME_FIELD)?.takeIf(String::isNotBlank)
          ?: refreshedUser.displayName.orEmpty(),
      emailVerified = refreshedUser.isEmailVerified,
      profileSaved = profile.exists(),
    )
  }

  override suspend fun register(
    fullName: String,
    email: String,
    password: String,
  ): RegistrationOutcome {
    val user = auth.createUserWithEmailAndPassword(email, password).await().user
      ?: error("Firebase registration completed without returning an account.")
    var profileSaved = false
    var verificationSent = false

    try {
      user.updateProfile(
        UserProfileChangeRequest.Builder().setDisplayName(fullName).build()
      ).await()
      saveUserProfile(user.uid, fullName, email)
      profileSaved = true
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      profileSaved = false
    }

    if (profileSaved) {
      try {
        user.sendEmailVerification().await()
        verificationSent = true
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        verificationSent = false
      }
    }

    return RegistrationOutcome(
      account =
        AuthAccount(
          user.uid,
          email,
          fullName,
          emailVerified = false,
          profileSaved = profileSaved,
        ),
      profileSaved = profileSaved,
      verificationSent = verificationSent,
    )
  }

  override suspend fun saveProfile(fullName: String): AuthAccount {
    val user = auth.currentUser ?: error("Sign in again before completing account setup.")
    val email = user.email.orEmpty()
    user.updateProfile(
      UserProfileChangeRequest.Builder().setDisplayName(fullName).build()
    ).await()
    saveUserProfile(user.uid, fullName, email)
    if (!user.isEmailVerified) {
      user.sendEmailVerification().await()
    }
    return AuthAccount(user.uid, email, fullName, user.isEmailVerified, profileSaved = true)
  }

  override suspend fun updateProfile(fullName: String): AuthAccount {
    val user = auth.currentUser ?: error("Sign in again to update your profile.")
    val trimmed = fullName.trim()
    if (trimmed.isBlank()) error("Enter your full name.")
    user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(trimmed).build()).await()
    saveUserProfile(user.uid, trimmed, user.email.orEmpty())
    return AuthAccount(user.uid, user.email.orEmpty(), trimmed, user.isEmailVerified, true)
  }

  override suspend fun changePassword(currentPassword: String, newPassword: String) {
    val user = auth.currentUser ?: error("Sign in again to change your password.")
    val email = user.email ?: error("No email on this account.")
    // Re-authenticate first (Firebase requires this for sensitive operations)
    val credential = EmailAuthProvider.getCredential(email, currentPassword)
    user.reauthenticate(credential).await()
    user.updatePassword(newPassword).await()
  }

  override suspend fun resendVerification() {
    val user = auth.currentUser ?: error("Sign in again to resend the verification email.")
    user.sendEmailVerification().await()
  }

  override suspend fun sendPasswordReset(email: String) {
    auth.sendPasswordResetEmail(email).await()
  }

  override suspend fun signOut() {
    auth.signOut()
  }

  private suspend fun saveUserProfile(uid: String, fullName: String, email: String) {
    val profile = firestore.collection(USERS_COLLECTION).document(uid)
    val profileData = mutableMapOf<String, Any>(
      "uid" to uid,
      FULL_NAME_FIELD to fullName,
      "email" to email,
    )
    if (!profile.get().await().exists()) {
      profileData["createdAt"] = FieldValue.serverTimestamp()
      profileData["accountStatus"] = "active"
    }
    profile.set(profileData, SetOptions.merge()).await()
  }

  private companion object {
    const val USERS_COLLECTION = "users"
    const val FULL_NAME_FIELD = "fullName"
  }
}
