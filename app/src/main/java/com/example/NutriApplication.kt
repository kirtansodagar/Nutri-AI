package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.room.Room
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import com.example.data.cloud.CloudRepository
import com.example.data.cloud.OfflineQueueManager
import com.example.data.cloud.SyncWorker
import com.example.data.db.NutriDatabase
import com.example.data.ConnectivityMonitor
import com.example.data.repo.NutriRepository
import com.example.workers.MealReminderWorker
import com.example.workers.WaterReminderWorker
import com.example.workers.WeightCheckInWorker
import com.example.workers.SyncWorker as AppSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class NutriApplication : Application() {

    companion object {
        const val CHANNEL_MEAL_REMINDERS = "meal_reminders"
        const val CHANNEL_WATER_REMINDERS = "water_reminders"
        const val CHANNEL_WEIGHT_CHECKINS = "weight_checkins"
        const val CHANNEL_SYNC_STATUS = "sync_status"
        const val CHANNEL_GENERAL = "general"
    }

    val database: NutriDatabase by lazy {
        Room.databaseBuilder(
            this,
            NutriDatabase::class.java,
            "nutri_db"
        ).fallbackToDestructiveMigration(dropAllTables = true).build()
    }

    val repository: NutriRepository by lazy {
        NutriRepository(database.nutriDao())
    }

    val offlineQueue: OfflineQueueManager by lazy {
        OfflineQueueManager(this) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                if (cloudRepository.isConfigured()) {
                    cloudRepository.flushOfflineQueue()
                }
            }
        }
    }

    val cloudRepository: CloudRepository by lazy {
        CloudRepository(this, repository, offlineQueue)
    }

    override fun onCreate() {
        super.onCreate()

        createNotificationChannels()
        schedulePeriodicWork()

        // Initial setup for goals if database is fresh
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val dbGoal = database.nutriDao().getUserGoalOnce()
            if (dbGoal == null) {
                repository.saveUserGoal(com.example.data.model.UserGoal())
            }

            // Configure cloud repo with stored credentials so sync starts working
            val prefs = getSharedPreferences("nutri_prefs", android.content.Context.MODE_PRIVATE)
            val savedUsername = prefs.getString("logged_in_user", null)
            if (savedUsername != null) {
                val url = BuildConfig.SUPABASE_URL
                val key = BuildConfig.SUPABASE_KEY
                if (url.isNotBlank() && key.isNotBlank() && url != "YOUR_SUPABASE_URL") {
                    cloudRepository.configure(url, key, savedUsername)
                }
            }
        }

        ConnectivityMonitor.init(this) {
            if (cloudRepository.isConfigured()) {
                cloudRepository.flushOfflineQueue()
            }
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val mealChannel = NotificationChannel(
                CHANNEL_MEAL_REMINDERS,
                "Meal Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Reminders to log your meals"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 200, 500)
            }

            val waterChannel = NotificationChannel(
                CHANNEL_WATER_REMINDERS,
                "Water Reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Stay hydrated reminders"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 200, 300)
            }

            val weightChannel = NotificationChannel(
                CHANNEL_WEIGHT_CHECKINS,
                "Weight Check-ins",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Weekly weight check-in reminders"
                enableVibration(false)
            }

            val syncChannel = NotificationChannel(
                CHANNEL_SYNC_STATUS,
                "Sync Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background sync status updates"
                enableVibration(false)
            }

            val generalChannel = NotificationChannel(
                CHANNEL_GENERAL,
                "General",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "General app notifications"
                enableVibration(true)
            }

            manager.createNotificationChannels(listOf(mealChannel, waterChannel, weightChannel, syncChannel, generalChannel))
        }
    }

    private fun schedulePeriodicWork() {
        val workManager = WorkManager.getInstance(this)

        // Daily sync (every 24 hours)
        val syncWork = PeriodicWorkRequest.Builder(AppSyncWorker::class.java, 24, TimeUnit.HOURS)
            .setInitialDelay(15, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniquePeriodicWork(
            "periodic_sync",
            ExistingPeriodicWorkPolicy.KEEP,
            syncWork
        )

        // Meal reminders (configurable via preferences - default 3x/day)
        val mealReminderWork = PeriodicWorkRequest.Builder(MealReminderWorker::class.java, 6, TimeUnit.HOURS)
            .setInitialDelay(2, TimeUnit.HOURS)
            .addTag("meal_reminder")
            .build()
        workManager.enqueueUniquePeriodicWork(
            "meal_reminders",
            ExistingPeriodicWorkPolicy.KEEP,
            mealReminderWork
        )

        // Water reminders (every 2 hours during waking hours)
        val waterReminderWork = PeriodicWorkRequest.Builder(WaterReminderWorker::class.java, 2, TimeUnit.HOURS)
            .setInitialDelay(1, TimeUnit.HOURS)
            .addTag("water_reminder")
            .build()
        workManager.enqueueUniquePeriodicWork(
            "water_reminders",
            ExistingPeriodicWorkPolicy.KEEP,
            waterReminderWork
        )

        // Weight check-in (weekly)
        val weightCheckInWork = PeriodicWorkRequest.Builder(WeightCheckInWorker::class.java, 7, TimeUnit.DAYS)
            .setInitialDelay(1, TimeUnit.DAYS)
            .addTag("weight_checkin")
            .build()
        workManager.enqueueUniquePeriodicWork(
            "weight_checkin",
            ExistingPeriodicWorkPolicy.KEEP,
            weightCheckInWork
        )
    }
}