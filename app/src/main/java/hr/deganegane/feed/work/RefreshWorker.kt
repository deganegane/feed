package hr.deganegane.feed.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import hr.deganegane.feed.data.FeedRepository
import hr.deganegane.feed.data.Prefs
import hr.deganegane.feed.widget.FeedWidgetProvider
import java.util.concurrent.TimeUnit

class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        return try {
            FeedRepository(applicationContext).refresh()
            FeedWidgetProvider.updateAll(applicationContext)
            Result.success()
        } catch (e: Exception) {
            FeedWidgetProvider.updateAll(applicationContext)
            Result.retry()
        }
    }

    companion object {
        private val network = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        fun schedule(ctx: Context, replace: Boolean = false) {
            val minutes = Prefs(ctx).intervalMin.toLong().coerceAtLeast(15)
            val req = PeriodicWorkRequestBuilder<RefreshWorker>(minutes, TimeUnit.MINUTES)
                .setConstraints(network)
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                "feed-periodic",
                if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }

        fun now(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<RefreshWorker>().setConstraints(network).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("feed-now", ExistingWorkPolicy.KEEP, req)
        }
    }
}
