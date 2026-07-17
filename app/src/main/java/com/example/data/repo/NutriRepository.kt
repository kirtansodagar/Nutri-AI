package com.example.data.repo

import com.example.BuildConfig
import com.example.data.db.NutriDao
import com.example.data.model.ChatMessage
import com.example.data.model.LoggedFood
import com.example.data.model.UserGoal
import com.example.data.model.WaterLog
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DetectedFoodObject(
    val name: String,
    val confidence: Double,
    val boxMinY: Float, // 0.0 to 1.0 (normalized)
    val boxMinX: Float, // 0.0 to 1.0
    val boxMaxY: Float, // 0.0 to 1.0
    val boxMaxX: Float, // 0.0 to 1.0
    val maskColorHex: String, // e.g. "#EF4444"
    val estimatedWeightG: Int,
    val ingredients: String
)

data class FoodScanResult(
    val name: String,
    val quantity: String,
    val calories: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val ingredients: String,
    val error: String? = null,
    
    // NutriVision Pipeline Additional Outputs
    val confidence: Double = 0.92,
    val cuisine: String = "Global",
    val cookingStyle: String = "Standard",
    val servingType: String = "Plate",
    val detectedObjects: List<DetectedFoodObject> = emptyList(),
    val adjustedReasoning: String = "Standard analysis applied.",
    val source: String = "NutriVision v2 Pipeline"
)

data class CoachResponse(
    val reply: String,
    val foodToLog: LoggedFood? = null
)

class NutriRepository(private val nutriDao: NutriDao) {

    private fun getProxyAuthKey(goal: UserGoal): String {
        val centralKey = BuildConfig.SUPABASE_KEY
        val fallback = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImpmZm1vY254Z2ZiY2xwandpd2d1Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3ODQyMTQ4MTUsImV4cCI6MjA5OTc5MDgxNX0.1okaV7IE2OKeDXFKtgAOpFZzMWKiAwRag3zQ6OrjrVk"
        return if (centralKey.isNotBlank() && centralKey != "YOUR_SUPABASE_KEY") {
            centralKey
        } else {
            fallback
        }
    }

    // Logged Foods
    fun getFoodsForDate(date: String): Flow<List<LoggedFood>> = nutriDao.getFoodsForDate(date)

    suspend fun insertFood(food: LoggedFood) = nutriDao.insertFood(food)

    suspend fun deleteFoodById(id: Int) = nutriDao.deleteFoodById(id)

    // User Goals
    fun getUserGoal(): Flow<UserGoal?> = nutriDao.getUserGoal()

    suspend fun getUserGoalOnce(): UserGoal {
        return nutriDao.getUserGoalOnce() ?: UserGoal() // Returns default goal if not set yet
    }

    suspend fun saveUserGoal(goal: UserGoal) = nutriDao.saveUserGoal(goal)

    // Water Logs
    fun getWaterLogsForDate(date: String): Flow<List<WaterLog>> = nutriDao.getWaterLogsForDate(date)

    suspend fun insertWaterLog(log: WaterLog) = nutriDao.insertWaterLog(log)

    suspend fun deleteLastWaterLog(date: String) = nutriDao.deleteLastWaterLog(date)

    // Chat Messages
    fun getAllChatMessages(): Flow<List<ChatMessage>> = nutriDao.getAllChatMessages()

    suspend fun insertChatMessage(msg: ChatMessage) = nutriDao.insertChatMessage(msg)

    suspend fun clearChat() = nutriDao.clearChat()

    // Scan Feedback continuous learning operations
    suspend fun insertFeedback(feedback: com.example.data.model.ScanFeedback) = nutriDao.insertFeedback(feedback)
    suspend fun getRecentFeedbacksOnce(): List<com.example.data.model.ScanFeedback> = nutriDao.getRecentFeedbacksOnce()
    fun getRecentFeedbacks(): Flow<List<com.example.data.model.ScanFeedback>> = nutriDao.getRecentFeedbacks()

    // API: Analyze Food Image (Groq VLM)
    suspend fun analyzeFoodImage(base64Image: String, apiKey: String, model: String = "meta-llama/llama-4-scout-17b-16e-instruct"): FoodScanResult {
        return try {
            val goal = nutriDao.getUserGoalOnce() ?: UserGoal()

            val recentFeedbacks = nutriDao.getRecentFeedbacksOnce()
            val feedbackPromptSection = if (recentFeedbacks.isEmpty()) {
                ""
            } else {
                "\n\nCRITICAL - USER LEARNING FEEDBACK HISTORY (Use this to align your estimates with user's feedback/corrections to improve precision):\n" +
                recentFeedbacks.joinToString("\n") { fb ->
                    "- Food: '${fb.foodName}', original prediction: ${fb.originalCalories} kcal with ingredients [${fb.originalIngredients}]. User corrected to: ${fb.correctedCalories} kcal with ingredients [${fb.correctedIngredients}]. User note: ${fb.feedbackText} (Rating: ${if (fb.isPositive) "Good" else "Incorrect"})"
                } + "\nAdjust your portions, calorie estimates, and ingredient listings accordingly based on the above preferences. Don't repeat previous calibration errors!"
            }

            val prompt = """
                You are a top-tier visual food recognition and nutrition estimation AI executing the NutriVision pipeline. 
                Analyze the uploaded food image, executing these stages:
                1. Preprocessing & Quality check.
                2. YOLO Detection: Identify food item regions, plates, bowls, cups, spoons. Define normalized coordinates [boxMinY, boxMinX, boxMaxY, boxMaxX] from 0.0 to 1.0 (relative to image boundaries).
                3. SAM2 Segmentation: Estimate a beautiful contrast mask color hex code for each object (e.g., #EF4444, #10B981, #6366F1, #F59E0B) for visual highlights.
                4. VLM Semantic extraction: Extract food name, cuisine (e.g., Indian, Mexican), cooking style (e.g., Sautéed, Fried, Fresh), serving type (e.g., Plate, Bowl, Cup), confidence score (0.0 to 1.0), and ingredient list.
                5. Portion & Depth volume estimation: Estimate the weight of each segment in grams.
                6. Nutrition Engine: Look up ingredients in IFCT, USDA, OpenFoodFacts composition databases to calculate total macros (calories, protein, carbs, fat).
                7. Reasoning Adjustments: Account for hidden oils, mixed dishes, restaurant styles, extra sauces, or visible butter, and explain the adjustment made.

                Provide a strictly structured JSON response with no explanations or formatting block wrappers except clean JSON format.
                The JSON MUST be an object with the following fields:
                {
                  "name": "Composite meal name (e.g., Indian Thali with Butter Chicken & Roti)",
                  "quantity": "Estimated composite portion (e.g., 1 thali, 450g)",
                  "calories": 720,
                  "protein": 38.5,
                  "carbs": 85.0,
                  "fat": 24.5,
                  "ingredients": "boneless chicken, butter, cream, whole wheat flour, basmati rice, spices",
                  "confidence": 0.96,
                  "cuisine": "Indian",
                  "cookingStyle": "Simmered & Baked",
                  "servingType": "Plate/Thali",
                  "adjustedReasoning": "Adjusted calories (+120 kcal) for restaurant style butter/cream in paneer/gravy and visible butter brushed on roti.",
                  "detectedObjects": [
                    {
                      "name": "Butter Chicken",
                      "confidence": 0.95,
                      "boxMinY": 0.2,
                      "boxMinX": 0.15,
                      "boxMaxY": 0.55,
                      "boxMaxX": 0.55,
                      "maskColorHex": "#EF4444",
                      "estimatedWeightG": 200,
                      "ingredients": "chicken, tomato gravy, cream, butter"
                    },
                    {
                      "name": "Tandoori Roti",
                      "confidence": 0.98,
                      "boxMinY": 0.45,
                      "boxMinX": 0.5,
                      "boxMaxY": 0.85,
                      "boxMaxX": 0.9,
                      "maskColorHex": "#F59E0B",
                      "estimatedWeightG": 80,
                      "ingredients": "whole wheat flour, butter"
                    }
                  ]
                }

                If the image does not contain any recognizable food, return an object with an "error" key:
                {
                  "error": "Could not identify any food in this image. Please capture a clear photo of your meal."
                }
                $feedbackPromptSection
            """.trimIndent()

            val authKey = getProxyAuthKey(goal)

            val groqModel = model

            val request = com.example.data.api.GroqChatRequest(
                model = groqModel,
                messages = listOf(
                    com.example.data.api.GroqMessage(
                        role = "user",
                        content = listOf(
                            com.example.data.api.GroqContentPart(
                                type = "text",
                                text = prompt
                            ),
                            com.example.data.api.GroqContentPart(
                                type = "image_url",
                                image_url = com.example.data.api.GroqImageUrl(
                                    url = if (base64Image.startsWith("http")) base64Image else "data:image/jpeg;base64,$base64Image"
                                )
                            )
                        )
                    )
                ),
                temperature = 0.2,
                response_format = com.example.data.api.GroqResponseFormat(type = "json_object")
            )

            val response = com.example.data.api.GroqRetrofitClient.service.chatCompletion(
                authorization = "Bearer ${authKey.trim()}",
                request = request
            )
            val rawText = response.choices?.firstOrNull()?.message?.content
                ?: return FoodScanResult("", "", 0, 0.0, 0.0, 0.0, "", "No response from Groq VLM")

            val cleanedText = cleanJsonString(rawText)
            val json = JSONObject(cleanedText)

            if (json.has("error")) {
                FoodScanResult("", "", 0, 0.0, 0.0, 0.0, "", json.getString("error"))
            } else {
                val detectedList = mutableListOf<DetectedFoodObject>()
                val objectsArray = json.optJSONArray("detectedObjects")
                if (objectsArray != null) {
                    for (i in 0 until objectsArray.length()) {
                        val obj = objectsArray.getJSONObject(i)
                        detectedList.add(
                            DetectedFoodObject(
                                name = obj.optString("name", "Food Object"),
                                confidence = obj.optDouble("confidence", 0.90),
                                boxMinY = obj.optDouble("boxMinY", 0.0).toFloat(),
                                boxMinX = obj.optDouble("boxMinX", 0.0).toFloat(),
                                boxMaxY = obj.optDouble("boxMaxY", 0.0).toFloat(),
                                boxMaxX = obj.optDouble("boxMaxX", 0.0).toFloat(),
                                maskColorHex = obj.optString("maskColorHex", "#10B981"),
                                estimatedWeightG = obj.optInt("estimatedWeightG", 100),
                                ingredients = obj.optString("ingredients", "")
                            )
                        )
                    }
                }

                FoodScanResult(
                    name = json.optString("name", "Unknown Food"),
                    quantity = json.optString("quantity", "1 serving"),
                    calories = json.optInt("calories", 0),
                    protein = json.optDouble("protein", 0.0),
                    carbs = json.optDouble("carbs", 0.0),
                    fat = json.optDouble("fat", 0.0),
                    ingredients = json.optString("ingredients", ""),
                    confidence = json.optDouble("confidence", 0.92),
                    cuisine = json.optString("cuisine", "Global"),
                    cookingStyle = json.optString("cookingStyle", "Standard"),
                    servingType = json.optString("servingType", "Plate"),
                    adjustedReasoning = json.optString("adjustedReasoning", "Standard Groq VLM analysis applied."),
                    detectedObjects = detectedList,
                    source = "Groq Llama-4-Scout Pipeline"
                )
            }
        } catch (e: Throwable) {
            e.printStackTrace()
            FoodScanResult("", "", 0, 0.0, 0.0, 0.0, "", handleNetworkException(e))
        }
    }

    // Weight Logs
    fun getAllWeightLogs(): Flow<List<com.example.data.model.WeightLog>> = nutriDao.getAllWeightLogs()
    suspend fun insertWeightLog(weightLog: com.example.data.model.WeightLog) = nutriDao.insertWeightLog(weightLog)
    suspend fun deleteWeightLogById(id: Int) = nutriDao.deleteWeightLogById(id)

    // API: Parse natural language food descriptions (Groq VLM)
    suspend fun parseNaturalLanguageFood(description: String, apiKey: String, model: String = "llama-3.1-8b-instant"): FoodScanResult {
        return try {
            val goal = nutriDao.getUserGoalOnce() ?: UserGoal()

            val prompt = """
                You are a top-tier nutritionist and food analysis AI. Analyze this natural language food description:
                "$description"
                Provide a strictly structured JSON response representing the recognized food item, estimated weight/portion, calories, and macronutrients (protein, carbs, fat).
                Do not include any explanation, markdown formatting blocks, or text outside the JSON.
                The JSON must be an object with the following fields:
                {
                  "name": "Food name (e.g., Avocado Toast with Egg)",
                  "quantity": "Estimated portion (e.g., 1 serving, 250g)",
                  "calories": 380,
                  "protein": 14.5,
                  "carbs": 32.0,
                  "fat": 22.0,
                  "ingredients": "avocado, bread, egg"
                }
                If the description does not contain any recognizable food, return an object with an "error" key:
                {
                  "error": "Could not identify any food or drinks in this description. Please try with more specific terms."
                }
            """.trimIndent()

            val authKey = getProxyAuthKey(goal)

            val groqModel = "llama-3.1-8b-instant"

            val request = com.example.data.api.GroqChatRequest(
                model = groqModel,
                messages = listOf(
                    com.example.data.api.GroqMessage(
                        role = "user",
                        content = prompt
                    )
                ),
                temperature = 0.2,
                response_format = com.example.data.api.GroqResponseFormat(type = "json_object")
            )

            val response = com.example.data.api.GroqRetrofitClient.service.chatCompletion(
                authorization = "Bearer ${authKey.trim()}",
                request = request
            )
            val rawText = response.choices?.firstOrNull()?.message?.content
                ?: return FoodScanResult("", "", 0, 0.0, 0.0, 0.0, "", "No response from Groq VLM")

            val cleanedText = cleanJsonString(rawText)
            val json = JSONObject(cleanedText)

            if (json.has("error")) {
                FoodScanResult("", "", 0, 0.0, 0.0, 0.0, "", json.getString("error"))
            } else {
                FoodScanResult(
                    name = json.optString("name", "Unknown Food"),
                    quantity = json.optString("quantity", "1 serving"),
                    calories = json.optInt("calories", 0),
                    protein = json.optDouble("protein", 0.0),
                    carbs = json.optDouble("carbs", 0.0),
                    fat = json.optDouble("fat", 0.0),
                    ingredients = json.optString("ingredients", "")
                )
            }
        } catch (e: Throwable) {
            e.printStackTrace()
            FoodScanResult("", "", 0, 0.0, 0.0, 0.0, "", handleNetworkException(e))
        }
    }

    // API: Chat with Coach (Groq VLM)
    suspend fun chatWithCoach(
        userMessage: String,
        history: List<ChatMessage>,
        goal: UserGoal,
        todayFoods: List<LoggedFood>,
        selectedDateString: String,
        apiKey: String,
        model: String = "llama-3.3-70b-versatile"
    ): CoachResponse {
        return try {
            val consumedCalories = todayFoods.sumOf { it.calories }
            val consumedProtein = todayFoods.sumOf { it.protein }
            val consumedCarbs = todayFoods.sumOf { it.carbs }
            val consumedFat = todayFoods.sumOf { it.fat }

            val systemPrompt = """
                You are Cal AI Coach, a friendly, ultra-knowledgeable, and encouraging AI dietitian.
                You help the user reach their fitness and weight goals.
                The user's details: Age: ${goal.age}, Gender: ${goal.gender}, Height: ${goal.heightCm}cm, Weight: ${goal.weightKg}kg. Goal: ${goal.goalType}, Target Weight: ${goal.targetWeightKg}kg.
                Their daily targets: ${goal.targetCalories} kcal, ${goal.targetProtein}g Protein, ${goal.targetCarbs}g Carbs, ${goal.targetFat}g Fat.
                They are viewing date: $selectedDateString. For this date they have consumed: $consumedCalories / ${goal.targetCalories} kcal (P: ${String.format("%.1f", consumedProtein)}g, C: ${String.format("%.1f", consumedCarbs)}g, F: ${String.format("%.1f", consumedFat)}g).
                Here is their meal log for that day:
                ${
                    if (todayFoods.isEmpty()) "No meals logged yet on this date."
                    else todayFoods.joinToString("\n") { "- [${it.mealType}] ${it.name} (${it.quantity}): ${it.calories} kcal, P:${it.protein}g, C:${it.carbs}g, F:${it.fat}g" }
                }

                Engage in a friendly conversation. Give concise, actionable advice (max 2-3 sentences to keep it readable in a chat bubble).
                CRITICAL DIRECTIVE: You have the ability to log foods directly from chat. If the user tells you they ate or drank something (e.g. "I had two eggs for breakfast", "just logged 1 apple", "I ate some chicken salad for lunch"), respond with your normal advice and ALWAYS include a special XML-like tag at the very end of your response like this so the app can automatically parse and log it:
                <log_food name="Egg" meal="Breakfast" calories="140" protein="12.0" carbs="1.0" fat="10.0" quantity="2 eggs" />
                Make sure the tag parameters are accurately estimated. You can log for: Breakfast, Lunch, Dinner, or Snack.
                Only include the <log_food ... /> tag if the user explicitly mentions eating or drinking something that should be logged.
            """.trimIndent()

            // Merged history format for 100% stable REST calls
            val chatHistoryText = history.takeLast(10).joinToString("\n") { msg ->
                val speaker = if (msg.sender == "user") "User" else "Coach"
                "$speaker: ${msg.message}"
            }

            val fullPrompt = if (chatHistoryText.isNotEmpty()) {
                "$chatHistoryText\nUser: $userMessage\nCoach:"
            } else {
                "User: $userMessage\nCoach:"
            }

            val authKey = getProxyAuthKey(goal)

            // Llama 3.3 70B is perfect for high quality general instruction & nutrition advice
            val groqModel = model

            val request = com.example.data.api.GroqChatRequest(
                model = groqModel,
                messages = listOf(
                    com.example.data.api.GroqMessage(
                        role = "system",
                        content = systemPrompt
                    ),
                    com.example.data.api.GroqMessage(
                        role = "user",
                        content = fullPrompt
                    )
                ),
                temperature = 0.7
            )

            val response = com.example.data.api.GroqRetrofitClient.service.chatCompletion(
                authorization = "Bearer ${authKey.trim()}",
                request = request
            )
            val rawReply = response.choices?.firstOrNull()?.message?.content
                ?: "I'm sorry, I couldn't process that. Can you try again?"

            // Parse for direct logging tag
            val logFoodTagPattern = """<log_food\s+[^>]*/>""".toRegex()
            val match = logFoodTagPattern.find(rawReply)

            var cleanReply = rawReply
            var foodToLog: LoggedFood? = null

            if (match != null) {
                val tag = match.value
                cleanReply = rawReply.replace(tag, "").trim()

                try {
                    val name = """name="([^"]+)"""".toRegex().find(tag)?.groupValues?.get(1) ?: "Unknown Food"
                    val meal = """meal="([^"]+)"""".toRegex().find(tag)?.groupValues?.get(1) ?: "Snack"
                    val calories = """calories="(\d+)"""".toRegex().find(tag)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val protein = """protein="([\d\.]+)"""".toRegex().find(tag)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
                    val carbs = """carbs="([\d\.]+)"""".toRegex().find(tag)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
                    val fat = """fat="([\d\.]+)"""".toRegex().find(tag)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
                    val quantity = """quantity="([^"]+)"""".toRegex().find(tag)?.groupValues?.get(1) ?: "1 serving"

                    foodToLog = LoggedFood(
                        name = name,
                        mealType = meal,
                        calories = calories,
                        protein = protein,
                        carbs = carbs,
                        fat = fat,
                        quantity = quantity,
                        dateString = selectedDateString
                    )
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            CoachResponse(reply = cleanReply, foodToLog = foodToLog)
        } catch (e: Throwable) {
            e.printStackTrace()
            CoachResponse(reply = "Sorry, I had trouble connecting: ${handleNetworkException(e)}")
        }
    }

    private fun cleanJsonString(raw: String): String {
        var cleaned = raw.trim()
        if (cleaned.startsWith("```json")) {
            cleaned = cleaned.substringAfter("```json")
        } else if (cleaned.startsWith("```")) {
            cleaned = cleaned.substringAfter("```")
        }
        if (cleaned.endsWith("```")) {
            cleaned = cleaned.substringBeforeLast("```")
        }
        cleaned = cleaned.trim()

        // Extract JSON block between first '{' and last '}' to bypass prefix/suffix conversational text
        val firstBrace = cleaned.indexOf('{')
        val lastBrace = cleaned.lastIndexOf('}')
        if (firstBrace != -1 && lastBrace != -1 && lastBrace > firstBrace) {
            return cleaned.substring(firstBrace, lastBrace + 1)
        }
        return cleaned
    }

    // Users authentication persistence
    suspend fun getUserByUsername(username: String): com.example.data.model.User? = nutriDao.getUserByUsername(username)
    suspend fun getUserByEmail(email: String): com.example.data.model.User? = nutriDao.getUserByEmail(email)
    suspend fun getUserByPhone(phoneNumber: String): com.example.data.model.User? = nutriDao.getUserByPhone(phoneNumber)
    suspend fun insertUser(user: com.example.data.model.User) = nutriDao.insertUser(user)
    suspend fun deleteUser(user: com.example.data.model.User) = nutriDao.deleteUser(user)

    // Bulk retrievals for Cloud Synchronization
    suspend fun getAllFoodsOnce(): List<LoggedFood> = nutriDao.getAllFoodsOnce()
    suspend fun getAllWaterLogsOnce(): List<WaterLog> = nutriDao.getAllWaterLogsOnce()
    suspend fun getAllWeightLogsOnce(): List<com.example.data.model.WeightLog> = nutriDao.getAllWeightLogsOnce()
    suspend fun getAllChatMessagesOnce(): List<ChatMessage> = nutriDao.getAllChatMessagesOnce()
    suspend fun getAllFeedbacksOnce(): List<com.example.data.model.ScanFeedback> = nutriDao.getAllFeedbacksOnce()
    suspend fun getAllUsersOnce(): List<com.example.data.model.User> = nutriDao.getAllUsersOnce()

    private fun handleNetworkException(e: Throwable): String {
        if (e is retrofit2.HttpException) {
            val code = e.code()
            val errorBody = try {
                e.response()?.errorBody()?.string() ?: ""
            } catch (ex: Exception) {
                ""
            }

            val parsedMessage = try {
                if (errorBody.isNotBlank()) {
                    val json = org.json.JSONObject(errorBody)
                    if (json.has("error")) {
                        val errorObj = json.getJSONObject("error")
                        errorObj.optString("message", "")
                    } else {
                        ""
                    }
                } else {
                    ""
                }
            } catch (ex: Exception) {
                ""
            }

            val detailMsg = if (parsedMessage.isNotBlank()) ": $parsedMessage" else ""
            if (code == 401) {
                return "Unauthorized (401)$detailMsg. Please verify your custom Groq API key in the Profile Screen or secrets panel."
            }
            if (code == 403) {
                return "Forbidden (403)$detailMsg. Access is denied."
            }
            if (code == 404) {
                return "Not Found (404)$detailMsg. Please check the model configuration or try again."
            }
            if (code == 429) {
                return "Rate Limited (429)$detailMsg. Too many requests. Please slow down or try again in a few seconds."
            }
            return "HTTP Error $code$detailMsg"
        }

        val rootCause = e.cause ?: e
        if (rootCause is java.net.UnknownHostException) {
            return "Connection Failed: Host resolution failed. Please verify your device has active internet access and api.groq.com is reachable."
        }
        if (rootCause is java.net.ConnectException) {
            return "Connection Failed: Connection refused or network unreachable. Please check your internet connection."
        }
        if (rootCause is java.net.SocketTimeoutException || rootCause is java.util.concurrent.TimeoutException) {
            return "Connection Timeout: The request took too long to complete. Please try again with a stronger internet connection."
        }
        if (rootCause is org.json.JSONException) {
            return "Data Parsing Error: Failed to decode the AI nutrition response. Please try scanning a clearer meal image or description."
        }
        if (rootCause is com.example.data.security.EmptyApiKeyException ||
            rootCause is com.example.data.security.PlaceholderApiKeyException ||
            rootCause is com.example.data.security.InvalidApiKeySyntaxException) {
            return rootCause.message ?: "API Key configuration error."
        }

        return "Network Error (${rootCause.javaClass.simpleName}): ${rootCause.localizedMessage ?: rootCause.message ?: "An unexpected error occurred."}"
    }
}
