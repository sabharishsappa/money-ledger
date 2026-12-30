package com.example.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Keeps the WorkManager schedule in line with [AutoBackupSettings]. */
object AutoBackupScheduler {
    private val appliedThisProcess = AtomicBoolean(false)

    internal fun uniqueName(kind: AutoJobKind) = "auto_${kind.name.lowercase()}"
    internal fun uniqueNowName(kind: AutoJobKind) = "${uniqueName(kind)}_now"

    fun apply(context: Context, settings: AutoBackupSettings = AutoBackupPrefs.load(context)) {
        AutoJobKind.entries.forEach { schedule(context, it, settings) }
    }

    /**
     * Sets the exact time of the next run. The repeat interval alone is not enough: it counts from
     * whenever the previous run happened, so a changed hour would be ignored and late runs would drift.
     * The worker calls this again after every run.
     */
    fun schedule(context: Context, kind: AutoJobKind, settings: AutoBackupSettings) {
        val wm = WorkManager.getInstance(context.applicationContext)
        val frequency = settings.frequencyOf(kind)
        val now = System.currentTimeMillis()
        val due = AutoBackupSchedule.dueAt(frequency, settings.hourOfDay, settings.statusOf(kind), now)
        if (due == null) {
            wm.cancelUniqueWork(uniqueName(kind))
            return
        }
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(frequency.intervalDays, TimeUnit.DAYS)
            .setNextScheduleTimeOverride(AutoBackupSchedule.nextRunAt(due, settings.hourOfDay, now))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .setInputData(workDataOf(AutoBackupWorker.KEY_KIND to kind.name))
            .addTag("auto_backup")
            .build()
        wm.enqueueUniquePeriodicWork(uniqueName(kind), ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /**
     * Call when the app comes to the front. Many phones stop background jobs of apps that were swiped
     * away, so any run that was missed is done now, and the schedule is put back if it was lost.
     */
    fun onAppOpened(context: Context) {
        val settings = AutoBackupPrefs.load(context)
        if (appliedThisProcess.compareAndSet(false, true)) apply(context, settings)
        val now = System.currentTimeMillis()
        AutoJobKind.entries.forEach { kind ->
            val due = AutoBackupSchedule.dueAt(settings.frequencyOf(kind), settings.hourOfDay, settings.statusOf(kind), now)
            if (due != null && due <= now) enqueueNow(context, kind, manual = false, ExistingWorkPolicy.KEEP)
        }
    }

    /** Runs a job once, right away (the "Run now" button). */
    fun runNow(context: Context, kind: AutoJobKind) =
        enqueueNow(context, kind, manual = true, ExistingWorkPolicy.REPLACE)

    private fun enqueueNow(context: Context, kind: AutoJobKind, manual: Boolean, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setInputData(workDataOf(AutoBackupWorker.KEY_KIND to kind.name, AutoBackupWorker.KEY_MANUAL to manual))
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(uniqueNowName(kind), policy, request)
    }
}
