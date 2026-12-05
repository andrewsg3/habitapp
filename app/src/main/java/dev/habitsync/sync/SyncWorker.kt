package dev.habitsync.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.habitsync.HabitApp
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.util.concurrent.TimeUnit

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val store = HabitApp.store
        if (!store.state.value.connected) return Result.success()
        store.update { it.copy(syncing = true) }
        try {
            var token = GoogleAuth.silentToken(applicationContext) ?: return needsSignIn()
            try {
                SyncEngine(store, GoogleApi(token)).sync()
            } catch (e: HttpException) {
                if (e.code != 401) throw e
                // Cached token expired/revoked: refresh once and retry.
                GoogleAuth.invalidate(applicationContext, token)
                token = GoogleAuth.silentToken(applicationContext) ?: return needsSignIn()
                SyncEngine(store, GoogleApi(token)).sync()
            }
            store.update { it.copy(lastSync = System.currentTimeMillis(), lastError = null) }
            return Result.success()
        } catch (e: IOException) {
            store.update { it.copy(lastError = "Offline – will retry") }
            return Result.retry()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            store.update { it.copy(lastError = e.message ?: e.toString()) }
            return if (runAttemptCount < 3) Result.retry() else Result.failure()
        } finally {
            store.update { it.copy(syncing = false) }
        }
    }

    private fun needsSignIn(): Result {
        HabitApp.store.update { it.copy(connected = false, lastError = "Please reconnect your Google account") }
        return Result.failure()
    }

    companion object {
        const val NAME = "sync"

        /**
         * Schedule a sync. Rapid taps are debounced: each request replaces the pending one.
         * Waits for a network connection and retries with backoff.
         */
        fun request(context: Context, delaySeconds: Long = 3) {
            val work = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, work)
        }
    }
}
