package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.backup.AutoBackupPrefs
import com.example.backup.AutoBackupSettings
import com.example.backup.AutoFrequency
import com.example.backup.AutoJobStatus
import com.example.backup.BackupNotices
import com.example.ui.screens.AppNavigation
import com.example.ui.theme.MoneyLedgerTheme
import com.example.util.AppearanceManager
import com.example.util.LedgerViewPrefs
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Backup & Restore as the user sees it: results of saves must show there, not only on the tabs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h860dp-xhdpi")
class BackupScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `export result and job status are visible on the backup screen`() {
        val context = rule.activity.applicationContext
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        AppearanceManager.init(context)
        LedgerViewPrefs.init(context)
        val now = System.currentTimeMillis()
        AutoBackupPrefs.update(context) {
            AutoBackupSettings(
                backupFrequency = AutoFrequency.DAILY,
                excelFrequency = AutoFrequency.WEEKLY,
                folderUri = "content://x/tree/y",
                folderLabel = "Documents/Money",
                backupStatus = AutoJobStatus(now, 0, now, "Backup saved to Documents/Money"),
                excelStatus = AutoJobStatus(
                    now, 0, now,
                    "Excel export saved to Downloads/MoneyLedger. Couldn't write to Documents/Money, please choose it again",
                    needsAttention = true
                )
            )
        }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val appearance by AppearanceManager.state.collectAsStateWithLifecycle()
            MoneyLedgerTheme(appearance = appearance) { AppNavigation() }
        }
        waitFor { rule.onAllNodesWithTag("bottom_tab_more").fetchSemanticsNodes().isNotEmpty() }
        click("bottom_tab_more")
        click("more_backup_restore_tile")
        // Third item in the list. (performScrollToNode never ends while the test clock is paused.)
        rule.onAllNodes(hasScrollToIndexAction())[0].performSemanticsAction(SemanticsActions.ScrollToIndex) { it(2) }
        settle()
        assertTrue(hasText("Next: "))
        assertTrue(hasText("Backup saved to Documents/Money"))

        BackupNotices.post("Excel export saved")
        waitFor { hasText("Excel export saved", exact = true) }
        capture("backup_screen_status")
        assertTrue("the message must show on this screen", hasText("Excel export saved", exact = true))
    }

    private fun hasText(text: String, exact: Boolean = false) =
        rule.onAllNodesWithText(text, substring = !exact).fetchSemanticsNodes().isNotEmpty()

    private fun click(tag: String) {
        rule.onAllNodesWithTag(tag)[0].performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun waitFor(condition: () -> Boolean) {
        repeat(60) {
            settle()
            if (condition()) return
        }
    }

    private fun settle() = repeat(6) {
        Thread.sleep(20)
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(100)
    }

    private fun capture(name: String) {
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        val dir = File(System.getProperty("user.dir") ?: ".", "build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
