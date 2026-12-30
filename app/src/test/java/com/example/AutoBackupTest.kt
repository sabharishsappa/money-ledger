package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.example.backup.AutoBackupPrefs
import com.example.backup.AutoBackupRunner
import com.example.backup.AutoBackupSchedule
import com.example.backup.AutoBackupScheduler
import com.example.backup.AutoBackupSettings
import com.example.backup.AutoBackupWorker
import com.example.backup.AutoFrequency
import com.example.backup.AutoJobKind
import com.example.backup.AutoJobStatus
import com.example.backup.SavedFileWriter
import com.example.data.AccountNature
import com.example.data.LedgerTransaction
import com.example.data.LocalLedgerDatabase
import com.example.data.LocalRoomLedgerRepository
import com.example.data.LocalTransactionEntity
import com.example.data.TransactionType
import com.example.ui.screens.LOCAL_TESTING_USER_ID
import com.example.util.LedgerBackupManager
import com.example.util.LedgerExcelExporter
import com.example.util.LedgerWorkbookUtil
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** When automatic jobs are due. Plain date maths. */
class AutoBackupScheduleTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private fun due(f: AutoFrequency, status: AutoJobStatus, now: String, hour: Int = 21) =
        AutoBackupSchedule.dueAt(f, hour, status, at(now), zone)

    @Test
    fun `first run is at the next chosen hour after switching on`() {
        val on = AutoJobStatus(enabledAtMillis = at("2026-12-10T10:00"))
        assertEquals(at("2026-12-10T21:00"), due(AutoFrequency.MONTHLY, on, "2026-12-10T10:00"))
        val late = AutoJobStatus(enabledAtMillis = at("2026-12-10T22:00"))
        assertEquals(at("2026-12-11T21:00"), due(AutoFrequency.DAILY, late, "2026-12-10T22:00"))
    }

    @Test
    fun `a late run does not push the following runs later`() {
        val ranNextMorning = AutoJobStatus(lastSuccessMillis = at("2026-12-11T08:00"))
        assertEquals(at("2026-12-11T21:00"), due(AutoFrequency.DAILY, ranNextMorning, "2026-12-11T08:01"))
        assertEquals(at("2026-12-17T21:00"), due(AutoFrequency.WEEKLY, ranNextMorning, "2026-12-11T08:01"))
        val jan31 = AutoJobStatus(lastSuccessMillis = at("2027-01-31T21:04"))
        assertEquals(at("2027-02-28T21:00"), due(AutoFrequency.MONTHLY, jan31, "2027-02-01T00:00"))
    }

    @Test
    fun `changing the hour moves the next run`() {
        val ran = AutoJobStatus(lastSuccessMillis = at("2026-12-10T21:03"))
        assertEquals(at("2026-12-11T07:00"), due(AutoFrequency.DAILY, ran, "2026-12-10T21:30", hour = 7))
    }

    @Test
    fun `missed run is overdue and the next one is asked for in the future`() {
        val ran = AutoJobStatus(lastSuccessMillis = at("2026-12-10T21:03"))
        val now = at("2026-12-14T09:00")
        val due = due(AutoFrequency.DAILY, ran, "2026-12-14T09:00")!!
        assertTrue(due < now)
        assertEquals(at("2026-12-14T21:00"), AutoBackupSchedule.nextRunAt(due, 21, now, zone))
    }

    @Test
    fun `off is never due and a job that never ran is due now`() {
        assertNull(due(AutoFrequency.OFF, AutoJobStatus(), "2026-12-10T10:00"))
        assertEquals(0L, due(AutoFrequency.DAILY, AutoJobStatus(), "2026-12-10T10:00"))
    }

    @Test
    fun `a clock moved back does not block the job`() {
        val future = AutoJobStatus(lastSuccessMillis = at("2027-06-01T21:00"))
        assertEquals(at("2026-12-10T21:00"), due(AutoFrequency.DAILY, future, "2026-12-10T10:00"))
    }
}

/** The jobs themselves, against a real (in-memory Android) database, files and job queue. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutoBackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val backups get() = File(context.filesDir, "backups")
    private val dayMillis = TimeUnit.DAYS.toMillis(1)

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        backups.deleteRecursively()
        AutoBackupPrefs.update(context) { AutoBackupSettings() }
        runBlocking { seed() }
    }

    private suspend fun seed() {
        val dao = LocalLedgerDatabase.getInstance(context).ledgerDao()
        val repo = LocalRoomLedgerRepository(dao)
        val user = LOCAL_TESTING_USER_ID
        repo.ensureInitialized(user)
        repo.saveAccountGroup(user, "g1", "Bank", AccountNature.ASSET, 0, "mg_assets")
        repo.saveAccount(user, "a1", "g1", "HDFC", 100.0, AccountNature.ASSET, null, 0)
        listOf("t1" to 250.0, "t2" to -75.5).forEach { (id, amount) ->
            dao.upsertTransaction(
                LocalTransactionEntity(
                    id = id, userId = user, type = TransactionType.EXPENSE.name, amount = amount, feeAmount = 0.0,
                    epochDay = 20_000, timestampMillis = 1, accountId = "a1", toAccountId = null, categoryId = null,
                    subcategory = null, note = id, tagging = null, description = null, favorite = false,
                    repeatFrequency = "NONE"
                )
            )
        }
    }

    private fun work(kind: AutoJobKind): WorkInfo? = WorkManager.getInstance(context)
        .getWorkInfosForUniqueWork("auto_${kind.name.lowercase()}").get().firstOrNull { !it.state.isFinished }

    private fun runWorker(kind: AutoJobKind, manual: Boolean, attempt: Int = 0): ListenableWorker.Result = runBlocking {
        TestListenableWorkerBuilder<AutoBackupWorker>(
            context,
            inputData = workDataOf(AutoBackupWorker.KEY_KIND to kind.name, AutoBackupWorker.KEY_MANUAL to manual),
            runAttemptCount = attempt
        ).build().doWork()
    }

    @Test
    fun `backup keeps every entry including negative amounts`() = runBlocking {
        AutoBackupRunner.run(context, AutoJobKind.BACKUP)
        val file = backups.listFiles()!!.single()
        val restored = file.inputStream().use { LedgerBackupManager.parseBackupStream(it, "x") }.getOrThrow().snapshot
        assertEquals(mapOf("t1" to 250.0, "t2" to -75.5), restored.transactions.associate { it.id to it.amount })
        assertEquals(1, restored.accounts.count { it.id == "a1" })
        val amounts = LedgerExcelExporter.buildExportRows(AutoBackupRunner.loadBundle(context)).map { it.amount }.toSet()
        assertEquals(setOf(250.0, -75.5), amounts)
    }

    @Test
    fun `changing the hour after a run changes the scheduled time`() {
        val now = System.currentTimeMillis()
        val ran = AutoBackupSettings(backupFrequency = AutoFrequency.DAILY, backupStatus = AutoJobStatus(lastSuccessMillis = now))
        for (hour in listOf(21, 5, 13)) {
            val settings = AutoBackupPrefs.update(context) { ran.copy(hourOfDay = hour) }
            AutoBackupScheduler.apply(context, settings)
            val next = work(AutoJobKind.BACKUP)!!.nextScheduleTimeMillis
            val local = java.time.Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault())
            assertEquals(hour, local.hour)
            assertEquals(0, local.minute)
            assertTrue(next > now && next <= now + dayMillis + TimeUnit.HOURS.toMillis(1))
        }
        AutoBackupScheduler.apply(context, AutoBackupPrefs.update(context) { AutoBackupSettings() })
        assertNull(work(AutoJobKind.BACKUP))
    }

    @Test
    fun `opening the app does a missed run once`() {
        AutoBackupPrefs.update(context) {
            AutoBackupSettings(
                backupFrequency = AutoFrequency.DAILY,
                backupStatus = AutoJobStatus(lastSuccessMillis = System.currentTimeMillis() - 5 * dayMillis)
            )
        }
        assertEquals(ListenableWorker.Result.success(), runWorker(AutoJobKind.BACKUP, manual = false))
        assertEquals(1, backups.listFiles()!!.size)
        val first = backups.listFiles()!!.single().apply { setLastModified(1_000) }
        // The regular job firing right after finds nothing left to do.
        assertEquals(ListenableWorker.Result.success(), runWorker(AutoJobKind.BACKUP, manual = false))
        assertEquals(1_000, first.lastModified())
        assertFalse(AutoBackupPrefs.read(context).backupStatus.needsAttention)
        assertNotNull(work(AutoJobKind.BACKUP))
    }

    @Test
    fun `opening the app queues only overdue jobs`() {
        AutoBackupPrefs.update(context) {
            AutoBackupSettings(
                backupFrequency = AutoFrequency.DAILY,
                excelFrequency = AutoFrequency.WEEKLY,
                excelStatus = AutoJobStatus(lastSuccessMillis = System.currentTimeMillis())
            )
        }
        AutoBackupScheduler.onAppOpened(context)
        val wm = WorkManager.getInstance(context)
        assertEquals(1, wm.getWorkInfosForUniqueWork("auto_backup_now").get().size)
        assertEquals(0, wm.getWorkInfosForUniqueWork("auto_excel_now").get().size)
    }

    @Test
    fun `a folder that stopped working is reported and Downloads is used`() = runBlocking {
        AutoBackupPrefs.update(context) {
            it.copy(folderUri = "content://gone.provider/tree/primary%3AFoo", folderLabel = "Foo")
        }
        val message = AutoBackupRunner.run(context, AutoJobKind.EXCEL)!!
        assertTrue(message, message.contains("Downloads/MoneyLedger") && message.contains("Couldn't write to Foo"))
        val status = AutoBackupPrefs.read(context).excelStatus
        assertTrue(status.needsAttention)
        assertTrue(status.lastSuccessMillis > 0)
        assertNull(AutoBackupPrefs.read(context).backupStatus.lastMessage)
    }

    @Test
    fun `a failed run is retried, recorded and stays due`() {
        val yesterday = System.currentTimeMillis() - 2 * dayMillis
        AutoBackupPrefs.update(context) {
            AutoBackupSettings(backupFrequency = AutoFrequency.DAILY, backupStatus = AutoJobStatus(lastSuccessMillis = yesterday))
        }
        backups.writeText("a file where the folder should be")
        assertEquals(ListenableWorker.Result.retry(), runWorker(AutoJobKind.BACKUP, manual = false))
        assertEquals(ListenableWorker.Result.failure(), runWorker(AutoJobKind.BACKUP, manual = false, attempt = 2))
        val status = AutoBackupPrefs.read(context).backupStatus
        assertEquals(yesterday, status.lastSuccessMillis)
        assertTrue(status.needsAttention)
        assertTrue(status.lastMessage!!.startsWith("Backup failed"))
        backups.delete()
    }

    @Test
    fun `an empty ledger does not push out older backups`() = runBlocking {
        backups.mkdirs()
        repeat(12) { File(backups, "MoneyLedger_AutoBackup_202601%02d_2100.json".format(it + 1)).writeText("{}") }
        LocalLedgerDatabase.getInstance(context).ledgerDao().run {
            deleteAllTransactionsForUser(LOCAL_TESTING_USER_ID)
            deleteAllAccountsForUser(LOCAL_TESTING_USER_ID)
        }
        AutoBackupRunner.run(context, AutoJobKind.BACKUP)
        assertEquals(13, backups.listFiles()!!.size)
        seed()
        AutoBackupRunner.run(context, AutoJobKind.BACKUP)
        assertEquals(10, backups.listFiles()!!.size)
    }

    @Test
    fun `saving over a longer file leaves a readable file`() = runBlocking {
        val uri = fileProvider(File(context.cacheDir, "picked").apply { writeText("x".repeat(500_000)) })
        SavedFileWriter.saveNow(context, uri, AutoJobKind.EXCEL)
        val split = LedgerWorkbookUtil.splitWorkbook(PickedFileProvider.file.readBytes())
        assertNotNull(split.entries)
        PickedFileProvider.file.writeText("x".repeat(500_000))
        SavedFileWriter.saveNow(context, uri, AutoJobKind.BACKUP)
        val text = PickedFileProvider.file.readText()
        assertTrue(text.trimEnd().endsWith("}"))
        assertEquals(2, LedgerBackupManager.parseBackupString(text, "x").getOrThrow().snapshot.transactions.size)
    }

    private fun fileProvider(file: File): Uri {
        PickedFileProvider.file = file
        Robolectric.buildContentProvider(PickedFileProvider::class.java).create("picked.test")
        return Uri.parse("content://picked.test/file")
    }

    /** Behaves like recent Android: "w" does not empty the file, only "wt" does. */
    class PickedFileProvider : ContentProvider() {
        override fun onCreate() = true
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) =
            android.database.MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply { addRow(arrayOf(file.length())) }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
        companion object { lateinit var file: File }
    }
}
