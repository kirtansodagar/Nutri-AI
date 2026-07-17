package com.example.workers

import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.NutriApplication
import com.example.data.model.UserGoal
import com.example.data.repo.NutriRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MealReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    private val prefsName = "nutri_prefs"
    private val mealReminderEnabled = "meal_reminders_enabled"
    private val mealReminderTimes = "meal_reminder_times"

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(mealReminderEnabled, true)

        if (!enabled) return@withContext Result.success()

        val currentHour = java.time.LocalTime.now().hour
        val reminderHours = prefs.getString(mealReminderTimes, "8,13,19")?.split(",")?.map { it.toInt() } ?: listOf(8, 13, 19)

        if (currentHour in reminderHours) {
            sendMealReminderNotification(currentHour)
        }

        Result.success()
    }

    private fun sendMealReminderNotification(hour: Int) {
        val mealName = when (hour) {
            in 5..10 -> "Breakfast"
            in 11..15 -> "Lunch"
            in 16..21 -> "Dinner"
            else -> "Snack"
        }

        val notification = NotificationCompat.Builder(applicationContext, NutriApplication.CHANNEL_MEAL_REMINDERS)
            .setSmallIcon(androidx.compose.material.icons.R.drawable.ic_baseline_restaurant_24)
            .setContentTitle("Time for $mealName! 🍽️")
            .setContentText("Log your $mealName to stay on track with your nutrition goals")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .build()

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(mealName.hashCode(), notification)
    }
}