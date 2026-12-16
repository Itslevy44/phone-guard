package com.phoneguard.app.ui.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthValidationTest {
  @Test
  fun validateEmail_acceptsWellFormedAddressesAndRejectsMalformedOnes() {
    assertNull(validateEmail("user@example.com"))
    assertNull(validateEmail(" User.Name+tag@Example.COM "))
    assertEquals("Enter a valid email address.", validateEmail("user@"))
  }

  @Test
  fun validatePassword_requiresLengthCaseAndNumber() {
    assertNull(validatePassword("PhoneGuard2026"))
    assertEquals("Use at least 8 characters.", validatePassword("Short1A"))
    assertEquals("Add at least one uppercase letter.", validatePassword("phoneguard2026"))
    assertEquals("Add at least one lowercase letter.", validatePassword("PHONEGUARD2026"))
    assertEquals("Add at least one number.", validatePassword("PhoneGuardSecure"))
  }
}
