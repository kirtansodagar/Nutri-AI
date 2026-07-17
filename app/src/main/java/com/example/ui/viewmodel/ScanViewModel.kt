package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.NutriApplication
import com.example.data.model.ScanFeedback
import com.example.data.model.UserGoal
import com.example.data.model.LoggedFood
import com.example.data.repo.FoodScanResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

sealed interface ScanUiState {
    object Idle : ScanUiState
    object Loading : ScanUiState
    data class Success(val result: FoodScanResult) : ScanUiState
    data class Error(val message: String) : ScanUiState
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ScanViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NutriApplication
    private val repository = app.repository
    private val cloudRepo = app.cloudRepository
    private val prefs = application.getSharedPreferences("nutri_prefs", Context.MODE_PRIVATE)

    private val _scanUiState = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val scanUiState: StateFlow<ScanUiState> = _scanUiState.asStateFlow()

    private val _pipelineStage = MutableStateFlow(0)
    val pipelineStage: StateFlow<Int> = _pipelineStage.asStateFlow()

    val userGoal: StateFlow<UserGoal> = repository.getUserGoal()
        .flatMapLatest { goal -> MutableStateFlow(goal ?: UserGoal()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserGoal())

    val recentFeedbacks: StateFlow<List<ScanFeedback>> = repository.getRecentFeedbacks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _aiLatencyMode = MutableStateFlow(prefs.getString("ai_latency_mode", "standard") ?: "standard")
    val aiLatencyMode: StateFlow<String> = _aiLatencyMode.asStateFlow()

    fun getApiKeyToUse(): String {
        val customKey = userGoal.value.groqApiKey
        return if (customKey.isNotBlank()) customKey else BuildConfig.GROQ_API_KEY
    }

    fun scanFoodImage(bitmap: Bitmap, presetId: String? = null) {
        _scanUiState.value = ScanUiState.Loading
        _pipelineStage.value = 1
        viewModelScope.launch(Dispatchers.IO) {
            val customKey = userGoal.value.groqApiKey
            val activeKey = if (customKey.isNotBlank()) customKey else BuildConfig.GROQ_API_KEY
            
            if (activeKey.isEmpty() || activeKey == "MY_GROQ_API_KEY" || presetId != null) {
                // For simulation / preset: run the pipeline steps smoothly sequentially
                val simDelay = if (_aiLatencyMode.value == "low_latency") 50L else 350L
                for (stage in 1..8) {
                    _pipelineStage.value = stage
                    kotlinx.coroutines.delay(simDelay)
                }
                val simulatedResult = getSimulatedPresetResult(presetId)
                _scanUiState.value = ScanUiState.Success(simulatedResult)
                return@launch
            }

            // Real Scan with Active API Key (forwarded to Supabase Proxy using Anon Key)
            _pipelineStage.value = 1
            
            val outputStream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
            val imageBytes = outputStream.toByteArray()

            val centralUrl = BuildConfig.SUPABASE_URL
            val centralKey = BuildConfig.SUPABASE_KEY
            val uploadUrl = com.example.data.cloud.SupabaseStorageClient.uploadFoodImage(centralUrl, centralKey, imageBytes)

            // Fallback to base64 if cloud upload fails
            val source = uploadUrl ?: compressAndConvertBitmap(bitmap)

            val apiCall = async(Dispatchers.IO) {
                try {
                    // When using Approach 1, we pass the Supabase Anon Key as Auth token
                    val authKey = BuildConfig.SUPABASE_KEY
                    repository.analyzeFoodImage(source, authKey, "meta-llama/llama-4-scout-17b-16e-instruct")
                } catch (e: Throwable) {
                    FoodScanResult("", "", 0, 0.0, 0.0, 0.0, "", "Error: ${e.localizedMessage}")
                }
            }

            // Animate through pipeline stages
            val stageDelays = if (_aiLatencyMode.value == "low_latency") {
                listOf(50L, 50L, 50L, 50L, 50L, 50L, 50L)
            } else {
                listOf(400L, 450L, 500L, 450L, 400L, 400L, 350L)
            }
            for (i in stageDelays.indices) {
                kotlinx.coroutines.delay(stageDelays[i])
                _pipelineStage.value = i + 2
            }

            val result = apiCall.await()

            if (result.error != null) {
                _scanUiState.value = ScanUiState.Error(result.error)
            } else {
                _scanUiState.value = ScanUiState.Success(result)
            }
        }
    }

    fun clearScanState() {
        _scanUiState.value = ScanUiState.Idle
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
                dateString = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
            )
            cloudRepo.logFood(food)
        }
    }

    fun submitScanFeedback(
        foodName: String,
        originalCalories: Int,
        correctedCalories: Int,
        originalIngredients: String,
        correctedIngredients: String,
        feedbackText: String,
        isPositive: Boolean
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val fb = ScanFeedback(
                foodName = foodName,
                originalCalories = originalCalories,
                correctedCalories = correctedCalories,
                originalIngredients = originalIngredients,
                correctedIngredients = correctedIngredients,
                feedbackText = feedbackText,
                isPositive = isPositive
            )
            repository.insertFeedback(fb)
        }
    }

    private fun compressAndConvertBitmap(bitmap: Bitmap): String {
        val outputStream = ByteArrayOutputStream()
        val maxDimension = 1024
        val width = bitmap.width
        val height = bitmap.height
        val resizedBitmap = if (width > maxDimension || height > maxDimension) {
            val ratio = width.toFloat() / height.toFloat()
            val (newWidth, newHeight) = if (ratio > 1) {
                Pair(maxDimension, (maxDimension / ratio).toInt())
            } else {
                Pair((maxDimension * ratio).toInt(), maxDimension)
            }
            Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
        } else {
            bitmap
        }

        resizedBitmap.compress(Bitmap.CompressFormat.JPEG, 75, outputStream)
        val byteArray = outputStream.toByteArray()
        return Base64.encodeToString(byteArray, Base64.NO_WRAP)
    }

    private fun getSimulatedPresetResult(presetId: String?): FoodScanResult {
        return when (presetId) {
            "salmon" -> FoodScanResult(
                name = "Grilled Salmon with Broccoli",
                quantity = "1 portion, 320g",
                calories = 480,
                protein = 36.0,
                carbs = 12.0,
                fat = 28.0,
                ingredients = "salmon fillet, broccoli, olive oil, lemon, garlic, black pepper",
                confidence = 0.98,
                cuisine = "Mediterranean",
                cookingStyle = "Grilled & Steamed",
                servingType = "Plate",
                adjustedReasoning = "DepthAnything estimated high plate diameter (28cm). Density calculation based on Salmon (1.06g/cm³) and Broccoli (0.35g/cm³). No hidden oils detected.",
                detectedObjects = listOf(
                    com.example.data.repo.DetectedFoodObject(
                        name = "Salmon Fillet",
                        confidence = 0.99,
                        boxMinY = 0.25f, boxMinX = 0.2f, boxMaxY = 0.6f, boxMaxX = 0.75f,
                        maskColorHex = "#F07167",
                        estimatedWeightG = 180,
                        ingredients = "salmon, black pepper, olive oil"
                    ),
                    com.example.data.repo.DetectedFoodObject(
                        name = "Steamed Broccoli",
                        confidence = 0.96,
                        boxMinY = 0.45f, boxMinX = 0.5f, boxMaxY = 0.8f, boxMaxX = 0.85f,
                        maskColorHex = "#86B49C",
                        estimatedWeightG = 120,
                        ingredients = "broccoli, garlic"
                    ),
                    com.example.data.repo.DetectedFoodObject(
                        name = "Lemon Wedge",
                        confidence = 0.92,
                        boxMinY = 0.2f, boxMinX = 0.6f, boxMaxY = 0.35f, boxMaxX = 0.75f,
                        maskColorHex = "#F59E0B",
                        estimatedWeightG = 20,
                        ingredients = "lemon"
                    )
                )
            )
            "avocado_toast" -> FoodScanResult(
                name = "Avocado Sourdough Toast with Egg",
                quantity = "1 slice, 220g",
                calories = 390,
                protein = 14.5,
                carbs = 32.0,
                fat = 22.0,
                ingredients = "sourdough bread, Haas avocado, poached egg, chili flakes, sea salt, cherry tomatoes",
                confidence = 0.97,
                cuisine = "Californian",
                cookingStyle = "Toasted & Poached",
                servingType = "Wooden Board",
                adjustedReasoning = "SAM2 identified a single thick slice of sourdough. YOLO detected 1 poached egg. Portion weight calculated via thickness volume (2.2cm height). Zero hidden oil added.",
                detectedObjects = listOf(
                    com.example.data.repo.DetectedFoodObject(
                        name = "Sourdough Toast",
                        confidence = 0.98,
                        boxMinY = 0.3f, boxMinX = 0.15f, boxMaxY = 0.75f, boxMaxX = 0.85f,
                        maskColorHex = "#FFC09F",
                        estimatedWeightG = 100,
                        ingredients = "whole wheat sourdough"
                    ),
                    com.example.data.repo.DetectedFoodObject(
                        name = "Mashed Avocado",
                        confidence = 0.96,
                        boxMinY = 0.35f, boxMinX = 0.2f, boxMaxY = 0.7f, boxMaxX = 0.8f,
                        maskColorHex = "#ADF7B6",
                        estimatedWeightG = 80,
                        ingredients = "avocado, lime juice, sea salt"
                    ),
                    com.example.data.repo.DetectedFoodObject(
                        name = "Poached Egg",
                        confidence = 0.99,
                        boxMinY = 0.45f, boxMinX = 0.4f, boxMaxY = 0.65f, boxMaxX = 0.65f,
                        maskColorHex = "#F59E0B",
                        estimatedWeightG = 40,
                        ingredients = "egg, black pepper"
                    )
                )
            )
            "burger" -> FoodScanResult(
                name = "Double Beef Cheeseburger",
                quantity = "1 burger, 340g",
                calories = 820,
                protein = 42.0,
                carbs = 48.0,
                fat = 46.0,
                ingredients = "brioche bun, double beef patty, cheddar cheese, pickles, burger sauce, lettuce",
                confidence = 0.99,
                cuisine = "American",
                cookingStyle = "Griddle Fried & Toasted",
                servingType = "Basket",
                adjustedReasoning = "Portion volume calculated as cylinder (r=6cm, h=9cm). Adjusted calories (+150 kcal) for high fat percentage in 80/20 ground beef patties and butter on brioche buns.",
                detectedObjects = listOf(
                    com.example.data.repo.DetectedFoodObject(
                        name = "Brioche Bun",
                        confidence = 0.99,
                        boxMinY = 0.15f, boxMinX = 0.2f, boxMaxY = 0.85f, boxMaxX = 0.8f,
                        maskColorHex = "#ECA135",
                        estimatedWeightG = 90,
                        ingredients = "flour, sugar, butter"
                    ),
                    com.example.data.repo.DetectedFoodObject(
                        name = "Double Beef Patty",
                        confidence = 0.98,
                        boxMinY = 0.4f, boxMinX = 0.22f, boxMaxY = 0.65f, boxMaxX = 0.78f,
                        maskColorHex = "#EF4444",
                        estimatedWeightG = 180,
                        ingredients = "entropy beef, salt, black pepper"
                    ),
                    com.example.data.repo.DetectedFoodObject(
                        name = "Cheddar Cheese",
                        confidence = 0.95,
                        boxMinY = 0.5f, boxMinX = 0.25f, boxMaxY = 0.6f, boxMaxX = 0.75f,
                        maskColorHex = "#F59E0B",
                        estimatedWeightG = 30,
                        ingredients = "cheddar cheese"
                    )
                )
            )
            "smoothie_bowl" -> FoodScanResult(
                name = "Berry Acai Smoothie Bowl",
                quantity = "1 bowl, 380g",
                calories = 340,
                protein = 8.5,
                carbs = 62.0,
                fat = 9.0,
                ingredients = "acai berry puree, frozen banana, strawberries, blueberries, granola, chia seeds, shredded coconut",
                confidence = 0.95,
                cuisine = "Brazilian / Health",
                cookingStyle = "Blended & Chilled",
                servingType = "Coconut Bowl",
                adjustedReasoning = "YOLO detected standard bowl diameter (15cm). DepthAnything calculated fluid height (5.5cm). Estimated density 0.95g/cm³ for thick smoothie base. Added +40 kcal for sweetened granola topping.",
                detectedObjects = listOf(
                    com.example.data.repo.DetectedFoodObject(
                        name = "Acai Blend Base",
                        confidence = 0.98,
                        boxMinY = 0.2f, boxMinX = 0.2f, boxMaxY = 0.8f, boxMaxX = 0.8f,
                        maskColorHex = "#9B5DE5",
                        estimatedWeightG = 280,
                        ingredients = "acai, frozen banana"
                    ),
                    com.example.data.repo.DetectedFoodObject(
                        name = "Sliced Banana",
                        confidence = 0.93,
                        boxMinY = 0.3f, boxMinX = 0.3f, boxMaxY = 0.5f, boxMaxX = 0.7f,
                        maskColorHex = "#FFC09F",
                        estimatedWeightG = 40,
                        ingredients = "banana"
                    ),
                    com.example.data.repo.DetectedFoodObject(
                        name = "Mixed Berries",
                        confidence = 0.94,
                        boxMinY = 0.5f, boxMinX = 0.3f, boxMaxY = 0.7f, boxMaxX = 0.6f,
                        maskColorHex = "#F15BB5",
                        estimatedWeightG = 30,
                        ingredients = "strawberry, blueberry"
                    ),
                    com.example.data.repo.DetectedFoodObject(
                        name = "Organic Granola",
                        confidence = 0.91,
                        boxMinY = 0.35f, boxMinX = 0.55f, boxMaxY = 0.65f, boxMaxX = 0.75f,
                        maskColorHex = "#F59E0B",
                        estimatedWeightG = 30,
                        ingredients = "oats, honey"
                    )
                )
            )
            else -> FoodScanResult(
                name = "Mediterranean Falafel Salad Bowl",
                quantity = "1 bowl, 350g",
                calories = 410,
                protein = 12.0,
                carbs = 45.0,
                fat = 18.0,
                ingredients = "falafel, hummus, cucumber, cherry tomatoes, mixed greens, olive oil, tahini dressing",
                confidence = 0.94,
                cuisine = "Middle Eastern",
                cookingStyle = "Fresh & Air Fried",
                servingType = "Ceramic Bowl",
                adjustedReasoning = "Simulated NutriVision demo analysis for custom food photo. YOLO Bowl detection successfully mapped. Added +60 kcal for cold-pressed olive oil & sesame tahini dressing.",
                detectedObjects = listOf(
                    com.example.data.repo.DetectedFoodObject(
                        name = "Air-Fried Falafel",
                        confidence = 0.97,
                        boxMinY = 0.3f, boxMinX = 0.25f, boxMaxY = 0.55f, boxMaxX = 0.55f,
                        maskColorHex = "#10B981",
                        estimatedWeightG = 120,
                        ingredients = "chickpeas, herbs, spices"
                    ),
                    com.example.data.repo.DetectedFoodObject(
                        name = "Organic Hummus",
                        confidence = 0.95,
                        boxMinY = 0.45f, boxMinX = 0.4f, boxMaxY = 0.75f, boxMaxX = 0.7f,
                        maskColorHex = "#F59E0B",
                        estimatedWeightG = 80,
                        ingredients = "chickpeas, tahini, olive oil"
                    ),
                    com.example.data.repo.DetectedFoodObject(
                        name = "Mixed Salad Greens",
                        confidence = 0.92,
                        boxMinY = 0.25f, boxMinX = 0.2f, boxMaxY = 0.8f, boxMaxX = 0.8f,
                        maskColorHex = "#86B49C",
                        estimatedWeightG = 150,
                        ingredients = "greens, tomato, cucumber"
                    )
                )
            )
        }
    }
}
