package com.example.workers

import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.NutriApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class WaterReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    private val prefsName = "nutri_prefs"
    private val waterReminderEnabled = "water_reminders_enabled"
    private val waterReminderStartHour = "water_reminder_start"
    private val waterReminderEndHour = "water_reminder_end"

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(waterReminderEnabled, true)

        if (!enabled) return@withContext Result.success()

        val currentHour = java.time.LocalTime.now().hour
        val startHour = prefs.getInt(waterReminderStartHour, 7)
        val endHour = prefs.getInt(waterReminderEndHour, 22)

        if (currentHour in startHour..endHour) {
            sendWaterReminderNotification()
        }

        Result.success()
    }

    private fun sendWaterReminderNotification() {
        val messages = listOf(
            "Time for a water break! 💧",
            "Stay hydrated! Drink 250ml now 💧",
            "Your body needs water. Sip some! 💧",
            "Hydration check: How's your water intake today? 💧"
        )

        val notification = NotificationCompat.Builder(applicationContext, NutriApplication.CHANNEL_WATER_REMINDERS)
            .setSmallIcon(androidx.compose.material.icons.R.drawable.ic_baseline_water_drop_24)
            .setContentTitle(messages.random())
            .setContentText("Tap to log 250ml")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .build()

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(1001, notification)
    }
}