package com.kura.sorter.worker

import android.content.Context
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Operation
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

object WatchScheduler {

    private const val TRIGGER_WORK = "kura_media_trigger"
    private const val PERIODIC_WORK = "kura_periodic_safety_scan"
    private const val IMMEDIATE_WORK = "kura_manual_scan"

    fun scheduleContentTrigger(context: Context): Operation {
        val constraints = Constraints.Builder()
            .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
            .setTriggerContentUpdateDelay(5, TimeUnit.SECONDS)
            .setTriggerContentMaxDelay(30, TimeUnit.SECONDS)
            .build()

        val req = OneTimeWorkRequestBuilder<FolderWatchWorker>()
            .setConstraints(constraints)
            .build()

        return WorkManager.getInstance(context)
            .enqueueUniqueWork(TRIGGER_WORK, ExistingWorkPolicy.REPLACE, req)
    }

    fun schedulePeriodicSafetyNet(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()
        val req = PeriodicWorkRequestBuilder<FolderWatchWorker>(6, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun triggerImmediateScan(context: Context, rearmTrigger: Boolean = true) {
        val req = OneTimeWorkRequestBuilder<FolderWatchWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(workDataOf("manual" to true, "rearm" to rearmTrigger))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(IMMEDIATE_WORK, ExistingWorkPolicy.KEEP, req)
    }

    fun cancelActiveScan(context: Context) {
        FolderWatchWorker.requestStop()
        WorkManager.getInstance(context).cancelUniqueWork(IMMEDIATE_WORK)
        WorkManager.getInstance(context).cancelUniqueWork(TRIGGER_WORK)
    }

    fun stopForAppClose(context: Context, rearmWatch: Boolean) {
        FolderWatchWorker.requestStop()
        val wm = WorkManager.getInstance(context)
        val cancelNames = listOf(IMMEDIATE_WORK, TRIGGER_WORK)
        val watchNames = listOf(IMMEDIATE_WORK, TRIGGER_WORK, PERIODIC_WORK)
        cancelNames.forEach { wm.cancelUniqueWork(it) }
        val deadline = System.currentTimeMillis() + 4_000L
        while (System.currentTimeMillis() < deadline) {
            val busy = watchNames.flatMap { runCatching { wm.getWorkInfosForUniqueWork(it).get() }.getOrDefault(emptyList()) }
                .any { it.state == WorkInfo.State.RUNNING }
            if (!busy) break
            Thread.sleep(100L)
        }
        if (rearmWatch) scheduleContentTrigger(context).result.get()
    }

    fun cancelAll(context: Context) {
        FolderWatchWorker.requestStop()
        WorkManager.getInstance(context).cancelUniqueWork(TRIGGER_WORK)
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK)
        WorkManager.getInstance(context).cancelUniqueWork(IMMEDIATE_WORK)
    }
}
