package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.NutriApplication
import com.example.data.model.LoggedFood
import com.example.data.model.UserGoal
import com.example.data.model.WaterLog
import com.example.data.model.WeightLog
import com.example.data.model.User
import com.example.data.repo.FoodScanResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DashboardViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NutriApplication
    private val repository = app.repository
    private val cloudRepo = app.cloudRepository
    private val prefs = application.getSharedPreferences("nutri_prefs", Context.MODE_PRIVATE)

    // User session state
    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    // Sync States
    private val _syncStatus = MutableStateFlow<String?>(null)
    val syncStatus: StateFlow<String?> = _syncStatus.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _supabaseUrl = MutableStateFlow(
        try {
            val url = BuildConfig.SUPABASE_URL
            if (url.isNotBlank() && url != "YOUR_SUPABASE_URL") url else "https://jffmocnxgfbclpjwiwgu.supabase.co"
        } catch (_: Throwable) { "https://jffmocnxgfbclpjwiwgu.supabase.co" }
    )
    val supabaseUrl: StateFlow<String> = _supabaseUrl.asStateFlow()

    private val _supabaseKey = MutableStateFlow(
        try {
            val key = BuildConfig.SUPABASE_KEY
            if (key.isNotBlank() && key != "YOUR_SUPABASE_KEY") key else "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImpmZm1vY254Z2ZiY2xwandpd2d1Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3ODQyMTQ4MTUsImV4cCI6MjA5OTc5MDgxNX0.1okaV7IE2OKeDXFKtgAOpFZzMWKiAwRag3zQ6OrjrVk"
        } catch (_: Throwable) { "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImpmZm1vY254Z2ZiY2xwandpd2d1Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3ODQyMTQ4MTUsImV4cCI6MjA5OTc5MDgxNX0.1okaV7IE2OKeDXFKtgAOpFZzMWKiAwRag3zQ6OrjrVk" }
    )
    val supabaseKey: StateFlow<String> = _supabaseKey.asStateFlow()

    // Date Navigation States
    private val _selectedDate = MutableStateFlow(getTodayDateString())
    val selectedDate: StateFlow<String> = _selectedDate.asStateFlow()

    // Quick Log States
    private val _quickLogState = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val quickLogState: StateFlow<ScanUiState> = _quickLogState.asStateFlow()

    // Dynamic Database flows connected reactive to selectedDate Flow
    val loggedFoods: StateFlow<List<LoggedFood>> = _selectedDate
        .flatMapLatest { date -> repository.getFoodsForDate(date) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val waterLogs: StateFlow<List<WaterLog>> = _selectedDate
        .flatMapLatest { date -> repository.getWaterLogsForDate(date) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userGoal: StateFlow<UserGoal> = repository.getUserGoal()
        .flatMapLatest { goal -> MutableStateFlow(goal ?: UserGoal()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserGoal())

    val weightLogs: StateFlow<List<WeightLog>> = repository.getAllWeightLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        val savedUsername = prefs.getString("logged_in_user", null)
        if (savedUsername != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val user = repository.getUserByUsername(savedUsername)
                if (user != null) {
                    _currentUser.value = user
                    if (supabaseUrl.value.isNotBlank() && supabaseKey.value.isNotBlank()) {
                        cloudRepo.configure(supabaseUrl.value, supabaseKey.value, user.username)
                    }
                }
            }
        }
    }

    fun syncWithSupabase() {
        val username = _currentUser.value?.username ?: ""
        if (!cloudRepo.isConfigured() && username.isNotBlank()) {
            cloudRepo.configure(supabaseUrl.value, supabaseKey.value, username)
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

    fun getTodayDateString(): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        return dateFormat.format(Date())
    }

    fun selectPreviousDay() = changeDayByAmount(-1)
    fun selectNextDay() = changeDayByAmount(1)
    fun selectToday() { _selectedDate.value = getTodayDateString() }

    private fun changeDayByAmount(amount: Int) {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        try {
            val date = dateFormat.parse(_selectedDate.value) ?: Date()
            val calendar = Calendar.getInstance()
            calendar.time = date
            calendar.add(Calendar.DAY_OF_YEAR, amount)
            _selectedDate.value = dateFormat.format(calendar.time)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun logManualFood(name: String, mealType: String, calories: Int, protein: Double, carbs: Double, fat: Double, quantity: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val food = LoggedFood(
                name = name,
                mealType = mealType,
                calories = calories,
                protein = protein,
                carbs = carbs,
                fat = fat,
                quantity = quantity,
                dateString = _selectedDate.value
            )
            cloudRepo.logFood(food)
        }
    }

    fun deleteFood(foodId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            cloudRepo.deleteFood(foodId)
        }
    }

    fun addWater(amountMl: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val log = WaterLog(
                amountMl = amountMl,
                dateString = _selectedDate.value
            )
            cloudRepo.addWater(log)
        }
    }

    fun removeLastWater() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteLastWaterLog(_selectedDate.value)
        }
    }

    fun clearQuickLogState() {
        _quickLogState.value = ScanUiState.Idle
    }

    fun quickLogFood(description: String, mealType: String) {
        if (description.isBlank()) return
        _quickLogState.value = ScanUiState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            val activeKey = if (userGoal.value.groqApiKey.isNotBlank()) userGoal.value.groqApiKey else BuildConfig.GROQ_API_KEY
            if (activeKey.isEmpty() || activeKey == "MY_GROQ_API_KEY") {
                // If using secure Supabase proxy, we pass the Supabase Anon Key as Auth token
                val authKey = BuildConfig.SUPABASE_KEY
                val result = repository.parseNaturalLanguageFood(description, authKey, "llama-3.1-8b-instant")
                handleQuickLogResult(result, mealType)
            } else {
                val result = repository.parseNaturalLanguageFood(description, activeKey, "llama-3.1-8b-instant")
                handleQuickLogResult(result, mealType)
            }
        }
    }

    private suspend fun handleQuickLogResult(result: FoodScanResult, mealType: String) {
        if (result.error != null) {
            _quickLogState.value = ScanUiState.Error(result.error)
        } else {
            val food = LoggedFood(
                name = result.name,
                mealType = mealType,
                calories = result.calories,
                protein = result.protein,
                carbs = result.carbs,
                fat = result.fat,
                quantity = result.quantity,
                dateString = _selectedDate.value
            )
            cloudRepo.logFood(food)
            _quickLogState.value = ScanUiState.Success(result)
        }
    }

    fun logWeight(weightKg: Double) {
        viewModelScope.launch(Dispatchers.IO) {
            val log = WeightLog(
                weightKg = weightKg,
                dateString = _selectedDate.value
            )
            cloudRepo.logWeight(log)

            // Auto recalculate target calories profile
            val goal = repository.getUserGoalOnce() ?: UserGoal()
            updateUserProfile(
                weightKg = weightKg,
                heightCm = goal.heightCm,
                age = goal.age,
                gender = goal.gender,
                activityLevel = goal.activityLevel,
                goalType = goal.goalType,
                targetWeightKg = goal.targetWeightKg,
                customApiKey = goal.customApiKey
            )
        }
    }

    fun deleteWeightLog(id: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            cloudRepo.deleteWeightLog(id)
        }
    }

    private suspend fun updateUserProfile(
        weightKg: Double,
        heightCm: Double,
        age: Int,
        gender: String,
        activityLevel: String,
        goalType: String,
        targetWeightKg: Double,
        customApiKey: String
    ) {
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
            groqApiKey = userGoal.value.groqApiKey,
            aiProvider = "groq"
        )

        cloudRepo.saveUserGoal(updatedGoal)
    }
}
