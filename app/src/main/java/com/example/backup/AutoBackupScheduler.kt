package com.example.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** Keeps the WorkManager schedule in line with [AutoBackupSettings]. */
object AutoBackupScheduler {
    private fun uniqueName(kind: AutoJobKind) = "auto_${kind.name.lowercase()}"

    fun apply(context: Context, settings: AutoBackupSettings = AutoBackupPrefs.load(context)) {
        schedule(context, AutoJobKind.BACKUP, settings.backupFrequency, settings.hourOfDay)
        schedule(context, AutoJobKind.EXCEL, settings.excelFrequency, settings.hourOfDay)
    }

    private fun schedule(context: Context, kind: AutoJobKind, frequency: AutoFrequency, hour: Int) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (frequency == AutoFrequency.OFF) {
            wm.cancelUniqueWork(uniqueName(kind))
            return
        }
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(frequency.intervalDays, TimeUnit.DAYS)
            .setInitialDelay(delayUntilHour(hour), TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build())
            .setInputData(workDataOf(AutoBackupWorker.KEY_KIND to kind.name))
            .addTag("auto_backup")
            .build()
        wm.enqueueUniquePeriodicWork(uniqueName(kind), ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** Runs a job once, right away (the "Run now" button). */
    fun runNow(context: Context, kind: AutoJobKind) {
        val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setInputData(workDataOf(AutoBackupWorker.KEY_KIND to kind.name))
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork("${uniqueName(kind)}_now", ExistingWorkPolicy.REPLACE, request)
    }

    private fun delayUntilHour(hour: Int): Long {
        val now = Calendar.getInstance()
        val next = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        return next.timeInMillis - now.timeInMillis
    }
}
