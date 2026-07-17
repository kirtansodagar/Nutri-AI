package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.NutriApplication
import com.example.data.model.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AuthUiState {
    object Idle : AuthUiState
    object Loading : AuthUiState
    data class Success(val message: String) : AuthUiState
    data class Error(val message: String) : AuthUiState
}

class AuthViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NutriApplication
    private val repository = app.repository
    private val cloudRepo = app.cloudRepository
    private val prefs = application.getSharedPreferences("nutri_prefs", Context.MODE_PRIVATE)
    private val centralUrl = BuildConfig.SUPABASE_URL
    private val centralKey = BuildConfig.SUPABASE_KEY

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    private val _authUiState = MutableStateFlow<AuthUiState>(AuthUiState.Idle)
    val authUiState: StateFlow<AuthUiState> = _authUiState.asStateFlow()

    private val _pinLockRequired = MutableStateFlow(false)
    val pinLockRequired: StateFlow<Boolean> = _pinLockRequired.asStateFlow()

    private val _activeOtpCode = MutableStateFlow<String?>(null)
    val activeOtpCode: StateFlow<String?> = _activeOtpCode.asStateFlow()

    private val _otpPhoneNumber = MutableStateFlow<String?>(null)
    val otpPhoneNumber: StateFlow<String?> = _otpPhoneNumber.asStateFlow()

    init {
        val savedUsername = prefs.getString("logged_in_user", null)
        if (savedUsername != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val user = repository.getUserByUsername(savedUsername)
                if (user != null) {
                    _currentUser.value = user
                    if (!user.pinCode.isNullOrEmpty()) {
                        _pinLockRequired.value = true
                    }
                }
            }
        }
    }

    fun registerUser(
        username: String,
        email: String,
        phoneNumber: String,
        password: String,
        onResult: (Boolean, String) -> Unit
    ) {
        val trimmedUser = username.trim()
        val trimmedEmail = email.trim()
        val trimmedPhone = phoneNumber.trim().filter { it.isDigit() || it == '+' }

        if (trimmedUser.isBlank() || trimmedEmail.isBlank() || password.isBlank()) {
            onResult(false, "Username, Email, and Password are required.")
            return
        }
        if (trimmedUser.length < 3) {
            onResult(false, "Username must be at least 3 characters.")
            return
        }
        if (!trimmedEmail.contains("@") || !trimmedEmail.contains(".")) {
            onResult(false, "Please enter a valid email address.")
            return
        }
        if (trimmedPhone.isNotBlank() && trimmedPhone.length < 7) {
            onResult(false, "Please enter a valid phone number (min 7 digits).")
            return
        }
        if (password.length < 6) {
            onResult(false, "Password must be at least 6 characters.")
            return
        }

        _authUiState.value = AuthUiState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val authResult = com.example.data.supabase.SupabaseSyncManager.signUp(
                    baseUrl = centralUrl,
                    anonKey = centralKey,
                    email = trimmedEmail,
                    password = password,
                    username = trimmedUser,
                    phoneNumber = trimmedPhone
                )

                if (authResult is com.example.data.supabase.SupabaseAuthResult.Error) {
                    _authUiState.value = AuthUiState.Error(authResult.message)
                    withContext(Dispatchers.Main) {
                        onResult(false, authResult.message)
                    }
                    return@launch
                }

                // Check if username already exists locally
                val existingByUsername = repository.getUserByUsername(trimmedUser)
                if (existingByUsername != null) {
                    _authUiState.value = AuthUiState.Error("Username already exists locally.")
                    withContext(Dispatchers.Main) {
                        onResult(false, "Username already exists locally.")
                    }
                    return@launch
                }

                val salt = com.example.data.security.SecurityHelper.generateSalt()
                val hash = com.example.data.security.SecurityHelper.hashPassword(password, salt)

                val newUser = User(
                    username = trimmedUser,
                    email = trimmedEmail,
                    phoneNumber = trimmedPhone,
                    passwordHash = hash,
                    salt = salt,
                    pinCode = null,
                    biometricEnabled = false
                )
                repository.insertUser(newUser)
                cloudRepo.syncUserToCloud(newUser)

                prefs.edit().putString("logged_in_user", newUser.username).apply()
                _currentUser.value = newUser
                
                _authUiState.value = AuthUiState.Success("Registered successfully!")
                withContext(Dispatchers.Main) {
                    onResult(true, "Profile created successfully! Welcome, ${newUser.username}!")
                }
            } catch (e: Exception) {
                _authUiState.value = AuthUiState.Error(e.localizedMessage ?: "Registration failed")
                withContext(Dispatchers.Main) {
                    onResult(false, "Registration failed: ${e.localizedMessage}")
                }
            }
        }
    }

    fun loginUser(identifier: String, password: String, rememberMe: Boolean, onResult: (Boolean, String) -> Unit) {
        val trimmedId = identifier.trim()
        if (trimmedId.isBlank() || password.isBlank()) {
            onResult(false, "Credentials and password cannot be empty.")
            return
        }

        _authUiState.value = AuthUiState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val authResult = com.example.data.supabase.SupabaseSyncManager.signIn(
                    baseUrl = centralUrl,
                    anonKey = centralKey,
                    identifier = trimmedId,
                    password = password
                )

                if (authResult is com.example.data.supabase.SupabaseAuthResult.Error) {
                    _authUiState.value = AuthUiState.Error(authResult.message)
                    withContext(Dispatchers.Main) {
                        onResult(false, authResult.message)
                    }
                    return@launch
                }

                var user = repository.getUserByUsername(trimmedId)
                if (user == null) {
                    user = repository.getUserByEmail(trimmedId)
                }
                if (user == null) {
                    val cleanPhone = trimmedId.filter { it.isDigit() || it == '+' }
                    if (cleanPhone.isNotEmpty()) {
                        user = repository.getUserByPhone(cleanPhone)
                    }
                }

                // If user not local but authenticated on Supabase, sync down and cache
                if (user == null && authResult is com.example.data.supabase.SupabaseAuthResult.Success) {
                    val cloudUser = com.example.data.supabase.SupabaseSyncManager.downloadUserByField(
                        centralUrl, centralKey, "username", authResult.username
                    )
                    if (cloudUser != null) {
                        repository.insertUser(cloudUser)
                        user = cloudUser
                    }
                }

                if (user == null) {
                    _authUiState.value = AuthUiState.Error("Invalid credentials or password.")
                    withContext(Dispatchers.Main) {
                        onResult(false, "Invalid credentials or password.")
                    }
                    return@launch
                }

                val isValid = com.example.data.security.SecurityHelper.verifyPassword(
                    password = password,
                    salt = user.salt,
                    storedHash = user.passwordHash
                )

                if (isValid) {
                    _currentUser.value = user
                    if (rememberMe) {
                        prefs.edit().putString("logged_in_user", user.username).apply()
                    } else {
                        prefs.edit().remove("logged_in_user").apply()
                    }
                    _authUiState.value = AuthUiState.Success("Logged in successfully!")
                    
                    if (!user.pinCode.isNullOrEmpty()) {
                        _pinLockRequired.value = true
                    } else {
                        _pinLockRequired.value = false
                    }
                    withContext(Dispatchers.Main) {
                        onResult(true, "Welcome back, ${user.username}!")
                    }
                } else {
                    _authUiState.value = AuthUiState.Error("Invalid credentials or password.")
                    withContext(Dispatchers.Main) {
                        onResult(false, "Invalid credentials or password.")
                    }
                }
            } catch (e: Exception) {
                _authUiState.value = AuthUiState.Error(e.localizedMessage ?: "Login failed")
                withContext(Dispatchers.Main) {
                    onResult(false, "Login failed: ${e.localizedMessage}")
                }
            }
        }
    }

    fun requestOtp(phoneNumber: String, onResult: (Boolean, String) -> Unit) {
        val cleanPhone = phoneNumber.trim().filter { it.isDigit() || it == '+' }
        if (cleanPhone.length < 7) {
            onResult(false, "Please enter a valid phone number.")
            return
        }

        _authUiState.value = AuthUiState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val user = repository.getUserByPhone(cleanPhone)
                if (user == null) {
                    _authUiState.value = AuthUiState.Error("No user registered with this phone number.")
                    withContext(Dispatchers.Main) {
                        onResult(false, "No account exists for this phone number. Please register first.")
                    }
                    return@launch
                }

                val randomCode = (100000..999999).random().toString()
                _activeOtpCode.value = randomCode
                _otpPhoneNumber.value = cleanPhone
                
                _authUiState.value = AuthUiState.Idle
                withContext(Dispatchers.Main) {
                    onResult(true, randomCode)
                }
            } catch (e: Exception) {
                _authUiState.value = AuthUiState.Error(e.localizedMessage ?: "OTP request failed")
                withContext(Dispatchers.Main) {
                    onResult(false, "Failed to send code: ${e.localizedMessage}")
                }
            }
        }
    }

    fun verifyOtp(enteredCode: String, rememberMe: Boolean, onResult: (Boolean, String) -> Unit) {
        val expected = _activeOtpCode.value
        val phone = _otpPhoneNumber.value
        if (expected == null || phone == null) {
            onResult(false, "Session expired. Please request a new OTP.")
            return
        }

        if (enteredCode.trim() != expected) {
            onResult(false, "Incorrect verification code. Please check and try again.")
            return
        }

        _authUiState.value = AuthUiState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val user = repository.getUserByPhone(phone)
                if (user != null) {
                    _currentUser.value = user
                    if (rememberMe) {
                        prefs.edit().putString("logged_in_user", user.username).apply()
                    } else {
                        prefs.edit().remove("logged_in_user").apply()
                    }
                    _activeOtpCode.value = null
                    _otpPhoneNumber.value = null
                    _authUiState.value = AuthUiState.Success("Logged in successfully!")
                    
                    if (!user.pinCode.isNullOrEmpty()) {
                        _pinLockRequired.value = true
                    } else {
                        _pinLockRequired.value = false
                    }
                    withContext(Dispatchers.Main) {
                        onResult(true, "Welcome back, ${user.username}!")
                    }
                } else {
                    _authUiState.value = AuthUiState.Error("User record not found.")
                    withContext(Dispatchers.Main) {
                        onResult(false, "User not found.")
                    }
                }
            } catch (e: Exception) {
                _authUiState.value = AuthUiState.Error(e.localizedMessage ?: "OTP Verification failed")
                withContext(Dispatchers.Main) {
                    onResult(false, "Verification error: ${e.localizedMessage}")
                }
            }
        }
    }

    fun cancelOtpSession() {
        _activeOtpCode.value = null
        _otpPhoneNumber.value = null
        _authUiState.value = AuthUiState.Idle
    }

    fun logoutUser() {
        _currentUser.value = null
        _pinLockRequired.value = false
        prefs.edit().remove("logged_in_user").apply()
        _authUiState.value = AuthUiState.Idle
    }

    fun setPinCode(pin: String?) {
        val user = _currentUser.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val updatedUser = user.copy(pinCode = pin)
            repository.insertUser(updatedUser)
            _currentUser.value = updatedUser
        }
    }

    fun verifyPin(pin: String): Boolean {
        val user = _currentUser.value ?: return false
        return if (user.pinCode == pin) {
            _pinLockRequired.value = false
            true
        } else {
            false
        }
    }

    fun unlockWithBiometrics() {
        _pinLockRequired.value = false
    }

    fun toggleBiometrics(enabled: Boolean) {
        val user = _currentUser.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val updatedUser = user.copy(biometricEnabled = enabled)
            repository.insertUser(updatedUser)
            _currentUser.value = updatedUser
        }
    }

    fun clearAuthError() {
        _authUiState.value = AuthUiState.Idle
    }
}
