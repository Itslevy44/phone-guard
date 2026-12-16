package com.phoneguard.app.ui.auth

private val emailPattern = Regex("^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}$", RegexOption.IGNORE_CASE)

fun validateEmail(email: String): String? =
  if (emailPattern.matches(email.trim())) null else "Enter a valid email address."

fun validatePassword(password: String): String? =
  when {
    password.length < 8 -> "Use at least 8 characters."
    password.none(Char::isUpperCase) -> "Add at least one uppercase letter."
    password.none(Char::isLowerCase) -> "Add at least one lowercase letter."
    password.none(Char::isDigit) -> "Add at least one number."
    else -> null
  }
