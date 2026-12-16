package com.phoneguard.app

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable data object Main : NavKey

@Serializable data object AuthLoading : NavKey

@Serializable data object Login : NavKey

@Serializable data object Register : NavKey

@Serializable data object ForgotPassword : NavKey

@Serializable data object VerifyEmail : NavKey
