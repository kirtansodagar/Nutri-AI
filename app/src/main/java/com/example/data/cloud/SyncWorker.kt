package com.example.data.cloud

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.BuildConfig
import com.example.NutriApplication
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as NutriApplication
        val prefs = applicationContext.getSharedPreferences("nutri_prefs", Context.MODE_PRIVATE)
        val username = prefs.getString("logged_in_user", null)
        val url = BuildConfig.SUPABASE_URL
        val key = BuildConfig.SUPABASE_KEY

        if (username.isNullOrBlank() || url.isBlank() || key.isBlank()) {
            Log.w("SyncWorker", "Skipping sync: not logged in or no credentials")
            return Result.success()
        }

        return try {
            app.cloudRepository.configure(url, key, username)
            app.cloudRepository.flushOfflineQueue()
            app.cloudRepository.pullFromCloud()
            Log.i("SyncWorker", "Periodic sync completed")
            Result.success()
        } catch (e: Exception) {
            Log.e("SyncWorker", "Periodic sync failed", e)
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "periodic_cloud_sync"

        fun schedule(context: Context) {
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()

                val request = PeriodicWorkRequestBuilder<SyncWorker>(
                    15, TimeUnit.MINUTES
                )
                    .setConstraints(constraints)
                    .addTag("cloud_sync")
                    .build()

                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
                Log.i("SyncWorker", "Periodic sync scheduled every 15 minutes")
            } catch (e: Exception) {
                Log.w("SyncWorker", "Failed to schedule WorkManager sync", e)
            }
        }
    }
}
