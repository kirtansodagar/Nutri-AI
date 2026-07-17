package com.example.data.cloud

import android.content.Context
import com.example.data.model.ChatMessage
import com.example.data.model.LoggedFood
import com.example.data.model.ScanFeedback
import com.example.data.model.User
import com.example.data.model.UserGoal
import com.example.data.model.WeightLog
import com.example.data.model.WaterLog
import com.example.data.repo.NutriRepository
import com.example.data.supabase.SupabaseSyncManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class CloudRepository(
    private val context: Context,
    private val localRepo: NutriRepository,
    private val offlineQueue: OfflineQueueManager
) {
    private val syncManager = SupabaseSyncManager
    private var cloudUrl = ""
    private var cloudKey = ""
    private var currentUsername = ""

    fun configure(url: String, key: String, username: String) {
        cloudUrl = url
        cloudKey = key
        currentUsername = username
    }

    fun isConfigured(): Boolean =
        cloudUrl.isNotBlank() && cloudKey.isNotBlank() && currentUsername.isNotBlank()

    // ─── LOGGED FOODS ──────────────────────────────────────────

    suspend fun logFood(food: LoggedFood) = withContext(Dispatchers.IO) {
        try {
            if (isConfigured()) {
                syncManager.uploadTable(cloudUrl, cloudKey, "logged_foods",
                    JSONArray().put(JSONObject().apply {
                        put("name", food.name)
                        put("meal_type", food.mealType)
                        put("calories", food.calories)
                        put("protein", food.protein)
                        put("carbs", food.carbs)
                        put("fat", food.fat)
                        put("quantity", food.quantity)
                        put("date_string", food.dateString)
                        put("timestamp", food.timestamp)
                        put("username", currentUsername)
                    }))
            }
        } catch (_: Exception) {
            offlineQueue.enqueue("logged_foods", "INSERT", JSONObject().apply {
                put("name", food.name)
                put("meal_type", food.mealType)
                put("calories", food.calories)
                put("protein", food.protein)
                put("carbs", food.carbs)
                put("fat", food.fat)
                put("quantity", food.quantity)
                put("date_string", food.dateString)
            }.toString())
        }
        localRepo.insertFood(food)
    }

    suspend fun deleteFood(foodId: Int) = withContext(Dispatchers.IO) {
        try {
            if (isConfigured()) {
                syncManager.deleteRow(cloudUrl, cloudKey, "logged_foods", foodId)
            }
        } catch (_: Exception) {
            offlineQueue.enqueue("logged_foods", "DELETE", "{\"id\":$foodId}")
        }
        localRepo.deleteFoodById(foodId)
    }

    // ─── WATER LOGS ────────────────────────────────────────────

    suspend fun addWater(log: WaterLog) = withContext(Dispatchers.IO) {
        try {
            if (isConfigured()) {
                syncManager.uploadTable(cloudUrl, cloudKey, "water_logs",
                    JSONArray().put(JSONObject().apply {
                        put("amount_ml", log.amountMl)
                        put("date_string", log.dateString)
                        put("timestamp", log.timestamp)
                        put("username", currentUsername)
                    }))
            }
        } catch (_: Exception) {
            offlineQueue.enqueue("water_logs", "INSERT", JSONObject().apply {
                put("amount_ml", log.amountMl)
                put("date_string", log.dateString)
            }.toString())
        }
        localRepo.insertWaterLog(log)
    }

    // ─── USER GOALS ────────────────────────────────────────────

    suspend fun saveUserGoal(goal: UserGoal) = withContext(Dispatchers.IO) {
        try {
            if (isConfigured()) {
                syncManager.uploadTable(cloudUrl, cloudKey, "profiles",
                    JSONArray().put(JSONObject().apply {
                        put("username", currentUsername)
                        put("weight_kg", goal.weightKg)
                        put("height_cm", goal.heightCm)
                        put("age", goal.age)
                        put("gender", goal.gender)
                        put("activity_level", goal.activityLevel)
                        put("goal_type", goal.goalType)
                        put("target_weight_kg", goal.targetWeightKg)
                        put("target_calories", goal.targetCalories)
                        put("target_protein", goal.targetProtein)
                        put("target_carbs", goal.targetCarbs)
                        put("target_fat", goal.targetFat)
                        put("target_water_ml", goal.targetWaterMl)
                    }))
            }
        } catch (_: Exception) {
            offlineQueue.enqueue("profiles", "UPDATE", goal.toString())
        }
        localRepo.saveUserGoal(goal)
    }

    // ─── CHAT MESSAGES ──────────────────────────────────────────

    suspend fun insertChatMessage(msg: ChatMessage) = withContext(Dispatchers.IO) {
        try {
            if (isConfigured()) {
                syncManager.uploadTable(cloudUrl, cloudKey, "chat_messages",
                    JSONArray().put(JSONObject().apply {
                        put("sender", msg.sender)
                        put("message", msg.message)
                        put("timestamp", msg.timestamp)
                        put("username", currentUsername)
                    }))
            }
        } catch (_: Exception) {
            offlineQueue.enqueue("chat_messages", "INSERT", JSONObject().apply {
                put("sender", msg.sender)
                put("message", msg.message)
            }.toString())
        }
        localRepo.insertChatMessage(msg)
    }

    // ─── WEIGHT LOGS ────────────────────────────────────────────

    suspend fun logWeight(log: WeightLog) = withContext(Dispatchers.IO) {
        try {
            if (isConfigured()) {
                syncManager.uploadTable(cloudUrl, cloudKey, "weight_logs",
                    JSONArray().put(JSONObject().apply {
                        put("weight_kg", log.weightKg)
                        put("date_string", log.dateString)
                        put("timestamp", log.timestamp)
                        put("username", currentUsername)
                    }))
            }
        } catch (_: Exception) {
            offlineQueue.enqueue("weight_logs", "INSERT", JSONObject().apply {
                put("weight_kg", log.weightKg)
                put("date_string", log.dateString)
            }.toString())
        }
        localRepo.insertWeightLog(log)
    }

    suspend fun deleteWeightLog(weightId: Int) = withContext(Dispatchers.IO) {
        try {
            if (isConfigured()) {
                syncManager.deleteRow(cloudUrl, cloudKey, "weight_logs", weightId)
            }
        } catch (_: Exception) {
            offlineQueue.enqueue("weight_logs", "DELETE", "{\"id\":$weightId}")
        }
        localRepo.deleteWeightLogById(weightId)
    }

    // ─── SCAN FEEDBACKS ──────────────────────────────────────────

    suspend fun insertFeedback(fb: ScanFeedback) = withContext(Dispatchers.IO) {
        localRepo.insertFeedback(fb)
    }

    // ─── USERS ──────────────────────────────────────────────────

    suspend fun syncUserToCloud(user: User) = withContext(Dispatchers.IO) {
        try {
            if (isConfigured()) {
                syncManager.uploadTable(cloudUrl, cloudKey, "users",
                    JSONArray().put(JSONObject().apply {
                        put("username", user.username)
                        put("email", user.email)
                        put("phone_number", user.phoneNumber)
                        put("password_hash", user.passwordHash)
                        put("salt", user.salt)
                        put("pin_code", user.pinCode ?: "")
                        put("biometric_enabled", user.biometricEnabled)
                        put("created_at", user.createdAt)
                    }))
            }
        } catch (_: Exception) {
            offlineQueue.enqueue("users", "UPSERT", JSONObject().apply {
                put("username", user.username)
                put("email", user.email)
            }.toString())
        }
    }

    // ─── FULL SYNC (cloud → local cache) ──────────────────────

    suspend fun pullFromCloud(): String = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext "Cloud not configured"
        val syncResult = syncManager.syncAll(context, cloudUrl, cloudKey, currentUsername, localRepo)
        when (syncResult) {
            is com.example.data.supabase.SyncResult.Success -> syncResult.message
            is com.example.data.supabase.SyncResult.Error -> "Sync partial: ${syncResult.message}"
        }
    }

    // ─── OFFLINE QUEUE PROCESSING ──────────────────────────────

    suspend fun flushOfflineQueue() {
        if (!isConfigured()) return
        offlineQueue.processQueue { mutation ->
            try {
                val payload = JSONArray().put(JSONObject(mutation.payload))
                syncManager.uploadTable(cloudUrl, cloudKey, mutation.table, payload)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
