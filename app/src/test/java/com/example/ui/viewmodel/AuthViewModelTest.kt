package com.example.ui.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthViewModelTest {

    private lateinit var viewModel: AuthViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        try {
            WorkManager.initialize(context, Configuration.Builder().build())
        } catch (_: IllegalStateException) {
            // Already initialized
        }
        viewModel = AuthViewModel(context)
    }

    @Test
    fun `registerUser rejects blank username`() {
        var result = Pair(true, "")
        viewModel.registerUser("", "a@b.com", "", "pass123") { ok, msg ->
            result = ok to msg
        }
        assertFalse("Should reject blank username", result.first)
        assertTrue(result.second.contains("required", ignoreCase = true))
    }

    @Test
    fun `registerUser rejects short username`() {
        var result = Pair(true, "")
        viewModel.registerUser("ab", "a@b.com", "", "pass123") { ok, msg ->
            result = ok to msg
        }
        assertFalse("Should reject short username", result.first)
        assertTrue(result.second.contains("3 characters", ignoreCase = true))
    }

    @Test
    fun `registerUser rejects invalid email`() {
        var result = Pair(true, "")
        viewModel.registerUser("validuser", "invalid-email", "", "pass123") { ok, msg ->
            result = ok to msg
        }
        assertFalse("Should reject invalid email", result.first)
        assertTrue(result.second.contains("valid email", ignoreCase = true))
    }

    @Test
    fun `registerUser rejects short password`() {
        var result = Pair(true, "")
        viewModel.registerUser("validuser", "a@b.com", "", "12345") { ok, msg ->
            result = ok to msg
        }
        assertFalse("Should reject short password", result.first)
        assertTrue(result.second.contains("6 characters", ignoreCase = true))
    }

    @Test
    fun `registerUser rejects short phone number`() {
        var result = Pair(true, "")
        viewModel.registerUser("validuser", "a@b.com", "123", "pass123") { ok, msg ->
            result = ok to msg
        }
        assertFalse("Should reject short phone", result.first)
        assertTrue(result.second.contains("phone", ignoreCase = true))
    }

    @Test
    fun `loginUser rejects empty credentials`() {
        var result = Pair(true, "")
        viewModel.loginUser("", "", false) { ok, msg ->
            result = ok to msg
        }
        assertFalse("Should reject empty credentials", result.first)
        assertTrue(result.second.contains("empty", ignoreCase = true))
    }

    @Test
    fun `otp verification fails with mismatched code`() {
        var result = Pair(true, "")
        viewModel.requestOtp("+1234567890") { _, _ -> }

        viewModel.verifyOtp("000000", false) { ok, msg ->
            result = ok to msg
        }
        assertFalse("Should reject wrong OTP", result.first)
        assertTrue(result.second.contains("incorrect", ignoreCase = true) || result.second.contains("session", ignoreCase = true))
    }

    @Test
    fun `logout clears current user`() {
        viewModel.logoutUser()
        assertNull(viewModel.currentUser.value)
    }

    @Test
    fun `cancelOtpSession clears state`() {
        viewModel.requestOtp("+1234567890") { _, _ -> }
        viewModel.cancelOtpSession()
        assertEquals(AuthUiState.Idle, viewModel.authUiState.value)
    }
}
