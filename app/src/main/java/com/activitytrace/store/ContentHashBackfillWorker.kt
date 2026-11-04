package com.activitytrace.store

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters

class ContentHashBackfillWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            val dao = ActivityTraceDatabase.getInstance(applicationContext).captureDao()
            backfillContentHashes(dao)
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Content hash backfill failed", e)
            Result.failure()
        }
    }

    companion object {
        private const val TAG = "ContentHashBackfill"
        private const val WORK_NAME = "content_hash_backfill"

        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<ContentHashBackfillWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }

        internal suspend fun backfillContentHashes(dao: CaptureDao): Int =
            ContentHashBackfiller.backfill(dao)
    }
}