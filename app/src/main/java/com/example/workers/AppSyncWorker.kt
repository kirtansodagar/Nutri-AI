package com.example.workers

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.NutriApplication
import com.example.NutriApplication.CHANNEL_SYNC_STATUS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as NutriApplication

        if (!app.cloudRepository.isConfigured()) {
            return@withContext Result.success()
        }

        val syncResult = app.cloudRepository.pullFromCloud()

        // Show sync status notification if there were changes
        if (syncResult.contains("synced") || syncResult.contains("updated")) {
            sendSyncNotification(syncResult)
        }

        Result.success()
    }

    private fun sendSyncNotification(message: String) {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_SYNC_STATUS)
            .setSmallIcon(androidx.compose.material.icons.R.drawable.ic_baseline_cloud_done_24)
            .setContentTitle("Data Synced ☁️")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(1003, notification)
    }
}