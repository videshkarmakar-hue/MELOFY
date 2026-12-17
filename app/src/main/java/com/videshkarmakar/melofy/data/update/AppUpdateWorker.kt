package com.videshkarmakar.melofy.data.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppUpdateWorkerDependencies {
    fun appUpdateManager(): AppUpdateManager
}

/**
 * Periodic background check against GitHub releases. A newer release is
 * written to [AppUpdateManager]'s cache, so the next app open can show
 * the forced in-app update instantly — even before the network answers.
 */
object AppUpdateScheduler {
    private const val UNIQUE_WORK_NAME = "app_update_check"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<AppUpdateCheckWorker>(6, TimeUnit.HOURS)
            .setInitialDelay(15, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }
}

class AppUpdateCheckWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val manager = runCatching {
            EntryPointAccessors.fromApplication(
                applicationContext,
                AppUpdateWorkerDependencies::class.java,
            ).appUpdateManager()
        }.getOrNull() ?: return Result.retry()
        return if (manager.refreshCacheFromNetwork()) {
            Result.success()
        } else if (runAttemptCount < 3) {
            Result.retry()
        } else {
            Result.success()
        }
    }
}
