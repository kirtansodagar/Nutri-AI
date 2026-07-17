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

class WeightCheckInWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    private val prefsName = "nutri_prefs"
    private val weightCheckInEnabled = "weight_checkin_enabled"
    private val weightCheckInDay = "weight_checkin_day" // 1-7 (Mon-Sun)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(weightCheckInEnabled, true)

        if (!enabled) return@withContext Result.success()

        val today = java.time.LocalDate.now().dayOfWeek.value // 1-7
        val preferredDay = prefs.getInt(weightCheckInDay, 1) // Default Monday

        if (today == preferredDay) {
            sendWeightCheckInNotification()
        }

        Result.success()
    }

    private fun sendWeightCheckInNotification() {
        val notification = NotificationCompat.Builder(applicationContext, NutriApplication.CHANNEL_WEIGHT_CHECKINS)
            .setSmallIcon(androidx.compose.material.icons.R.drawable.ic_baseline_monitor_weight_24)
            .setContentTitle("Weekly Weight Check-in ⚖️")
            .setContentText("Time to log your weight and track progress")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .build()

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(1002, notification)
    }
}