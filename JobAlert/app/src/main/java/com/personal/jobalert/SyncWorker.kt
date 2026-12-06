package com.personal.jobalert

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SyncWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            Sync.run(applicationContext)
        } catch (e: Exception) {
            Store.get(applicationContext).lastMsg = "Sync failed: ${e.message}"
        }
        Result.success()
    }
}
