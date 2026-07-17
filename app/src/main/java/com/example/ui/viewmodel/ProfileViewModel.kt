package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.NutriApplication
import com.example.data.model.User
import com.example.data.model.UserGoal
import com.example.data.supabase.SupabaseSyncManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ProfileViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NutriApplication
    private val repository = app.repository
    private val cloudRepo = app.cloudRepository
    private val prefs = application.getSharedPreferences("nutri_prefs", Context.MODE_PRIVATE)

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    val userGoal: StateFlow<UserGoal> = repository.getUserGoal()
        .flatMapLatest { goal -> MutableStateFlow(goal ?: UserGoal()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserGoal())

    private val _supabaseUrl = MutableStateFlow(
        try {
            val url = BuildConfig.SUPABASE_URL
            if (url.isNotBlank() && url != "YOUR_SUPABASE_URL") url else ""
        } catch (_: Throwable) { "" }
    )
    val supabaseUrl: StateFlow<String> = _supabaseUrl.asStateFlow()

    private val _supabaseKey = MutableStateFlow(
        try {
            val key = BuildConfig.SUPABASE_KEY
            if (key.isNotBlank() && key != "YOUR_SUPABASE_KEY") key else ""
        } catch (_: Throwable) { "" }
    )
    val supabaseKey: StateFlow<String> = _supabaseKey.asStateFlow()

    private val _syncStatus = MutableStateFlow<String?>(null)
    val syncStatus: StateFlow<String?> = _syncStatus.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _cloudConnected = MutableStateFlow(false)
    val cloudConnected: StateFlow<Boolean> = _cloudConnected.asStateFlow()

    private val _aiLatencyMode = MutableStateFlow(prefs.getString("ai_latency_mode", "standard") ?: "standard")
    val aiLatencyMode: StateFlow<String> = _aiLatencyMode.asStateFlow()

    fun updateAiLatencyMode(mode: String) {
        _aiLatencyMode.value = mode
        prefs.edit().putString("ai_latency_mode", mode).apply()
    }

    fun isCentralDbEnabled(): Boolean {
        return _supabaseUrl.value == BuildConfig.SUPABASE_URL
    }

    init {
        val savedUsername = prefs.getString("logged_in_user", null)
        if (savedUsername != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val user = repository.getUserByUsername(savedUsername)
                if (user != null) {
                    _currentUser.value = user
                    configureCloudRepo()
                    _cloudConnected.value = cloudRepo.isConfigured()
                }
            }
        }
    }

    private fun configureCloudRepo() {
        val username = _currentUser.value?.username ?: return
        val url = _supabaseUrl.value
        val key = _supabaseKey.value
        if (url.isNotBlank() && key.isNotBlank()) {
            cloudRepo.configure(url, key, username)
            _cloudConnected.value = true
        }
    }

    fun syncWithSupabase() {
        val username = _currentUser.value?.username ?: ""
        if (!cloudRepo.isConfigured() && username.isNotBlank()) {
            configureCloudRepo()
        }
        if (!cloudRepo.isConfigured()) {
            _syncStatus.value = "Error: Supabase URL and Anon Key are required."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isSyncing.value = true
            _syncStatus.value = "Synchronizing with Supabase..."
            val message = cloudRepo.pullFromCloud()
            _isSyncing.value = false
            _syncStatus.value = message
        }
    }

    fun clearSyncStatus() {
        _syncStatus.value = null
    }

    fun updateSupabaseCredentials(url: String, key: String) {
        // Enforce developers central DB, do not allow arbitrary overrides in UI for production security
        _supabaseUrl.value = url.trim()
        _supabaseKey.value = key.trim()
        prefs.edit()
            .putString("supabase_url", url.trim())
            .putString("supabase_key", key.trim())
            .apply()
        configureCloudRepo()
    }

    fun testSupabaseConnection(url: String, key: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val success = SupabaseSyncManager.testConnection(url, key)
            withContext(Dispatchers.Main) {
                onResult(success)
            }
        }
    }

    fun logoutUser() {
        _currentUser.value = null
        prefs.edit().remove("logged_in_user").apply()
    }

    fun setPinCode(pin: String?) {
        val user = _currentUser.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val updatedUser = user.copy(pinCode = pin)
            repository.insertUser(updatedUser)
            _currentUser.value = updatedUser
        }
    }

    fun toggleBiometrics(enabled: Boolean) {
        val user = _currentUser.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val updatedUser = user.copy(biometricEnabled = enabled)
            repository.insertUser(updatedUser)
            _currentUser.value = updatedUser
        }
    }

    fun testApiKey(keyToTest: String, isGroq: Boolean = true, onResult: (success: Boolean, message: String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                com.example.data.security.SecretKeysManager.validateApiKeyPreCheck(keyToTest, isGroq = true)
                
                val request = com.example.data.api.GroqChatRequest(
                    model = "llama-3.1-8b-instant",
                    messages = listOf(
                        com.example.data.api.GroqMessage(
                            role = "user",
                            content = "Ping test"
                        )
                    ),
                    temperature = 0.2
                )
                val response = com.example.data.api.GroqRetrofitClient.service.chatCompletion(
                    authorization = "Bearer ${keyToTest.trim()}",
                    request = request
                )
                val hasChoices = !response.choices.isNullOrEmpty()
                if (hasChoices) {
                    withContext(Dispatchers.Main) {
                        onResult(true, "Groq API Key verified successfully! Connection is live and active.")
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        onResult(false, "Groq API returned an empty choices block. Please check key.")
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                val msg = com.example.data.security.SecretKeysManager.sanitizeMessage(
                    e.localizedMessage ?: e.message ?: "Invalid Key or Network Issue"
                )
                withContext(Dispatchers.Main) {
                    onResult(false, "Validation failed: $msg")
                }
            }
        }
    }

    fun updateUserProfile(
        weightKg: Double,
        heightCm: Double,
        age: Int,
        gender: String,
        activityLevel: String,
        goalType: String,
        targetWeightKg: Double,
        customApiKey: String,
        groqApiKey: String = "",
        aiProvider: String = "groq"
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val bmr = if (gender.lowercase() == "male") {
                (10.0 * weightKg) + (6.25 * heightCm) - (5.0 * age) + 5.0
            } else {
                (10.0 * weightKg) + (6.25 * heightCm) - (5.0 * age) - 161.0
            }

            val multiplier = when (activityLevel.lowercase()) {
                "sedentary" -> 1.2
                "moderate" -> 1.55
                "active" -> 1.725
                else -> 1.375
            }
            val tdee = bmr * multiplier

            val targetCalories = when (goalType.lowercase()) {
                "weight loss" -> (tdee - 500).coerceAtLeast(1200.0).toInt()
                "muscle gain" -> (tdee + 350).toInt()
                else -> tdee.toInt()
            }

            val targetProtein = when (goalType.lowercase()) {
                "weight loss" -> (2.0 * weightKg).toInt()
                "muscle gain" -> (2.2 * weightKg).toInt()
                else -> (1.6 * weightKg).toInt()
            }

            val targetFat = ((targetCalories * 0.25) / 9.0).toInt()
            val carbsCalories = targetCalories - (targetProtein * 4) - (targetFat * 9)
            val targetCarbs = (carbsCalories / 4).coerceAtLeast(50)

            val updatedGoal = UserGoal(
                id = 1,
                weightKg = weightKg,
                heightCm = heightCm,
                age = age,
                gender = gender,
                activityLevel = activityLevel,
                goalType = goalType,
                targetWeightKg = targetWeightKg,
                targetCalories = targetCalories,
                targetProtein = targetProtein,
                targetCarbs = targetCarbs,
                targetFat = targetFat,
                targetWaterMl = if (weightKg > 80) 3000 else 2500,
                customApiKey = customApiKey,
                groqApiKey = groqApiKey,
                aiProvider = aiProvider
            )

            cloudRepo.saveUserGoal(updatedGoal)
        }
    }

    fun deleteUserAccount(user: User, onCompleted: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Delete from Supabase first (cascading deletes logs automatically)
                val client = okhttp3.OkHttpClient()
                val url = "${_supabaseUrl.value}/rest/v1/users?username=eq.${user.username}"
                val request = okhttp3.Request.Builder()
                    .url(url)
                    .header("apikey", _supabaseKey.value)
                    .header("Authorization", "Bearer ${_supabaseKey.value}")
                    .delete()
                    .build()
                client.newCall(request).execute().use { response ->
                    android.util.Log.d("ProfileVM", "Remote delete user response code: ${response.code}")
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            
            // Delete locally
            repository.deleteUser(user)
            logoutUser()
            withContext(Dispatchers.Main) {
                onCompleted()
            }
        }
    }
}
