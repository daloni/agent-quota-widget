package dev.daloni.aqw.app.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dev.daloni.aqw.app.AqwApplication
import kotlinx.coroutines.CancellationException

class RefreshWorker internal constructor(
    context: Context,
    params: WorkerParameters,
    private val refresh: suspend () -> Boolean,
) : CoroutineWorker(context, params) {
    constructor(context: Context, params: WorkerParameters) : this(
        context, params, { (context.applicationContext as AqwApplication).container.refresh() },
    )

    override suspend fun doWork(): Result = refreshResult(refresh)

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val channel = "aqw-refresh"
        applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, "Quota refresh", NotificationManager.IMPORTANCE_LOW)
        )
        return ForegroundInfo(4101, Notification.Builder(applicationContext, channel)
            .setSmallIcon(android.R.drawable.ic_popup_sync).setContentTitle("Refreshing agent quotas").build())
    }
}

internal suspend fun refreshResult(refresh: suspend () -> Boolean): androidx.work.ListenableWorker.Result = try {
    if (refresh()) androidx.work.ListenableWorker.Result.success() else androidx.work.ListenableWorker.Result.retry()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    androidx.work.ListenableWorker.Result.retry()
}
