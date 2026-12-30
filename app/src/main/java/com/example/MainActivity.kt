package com.example

import android.app.UiModeManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.backup.AutoBackupScheduler
import com.example.ui.screens.AppNavigation
import com.example.ui.theme.DarkLedgerPalette
import com.example.ui.theme.LightLedgerPalette
import com.example.ui.theme.MoneyLedgerTheme
import com.example.util.AppThemeMode
import com.example.util.AppearanceManager
import com.example.util.LedgerViewPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppearanceManager.init(applicationContext)
        LedgerViewPrefs.init(applicationContext)
        setContent {
            val appearance by AppearanceManager.state.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isDark = when (appearance.themeMode) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM -> systemDark
            }

            // Tell Android which mode the app uses, so the next launch's splash screen matches it.
            LaunchedEffect(appearance.themeMode) { syncSystemNightMode(appearance.themeMode) }

            DisposableEffect(isDark) {
                window.setBackgroundDrawable(
                    ColorDrawable((if (isDark) DarkLedgerPalette else LightLedgerPalette).background.toArgb())
                )
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
                onDispose {}
            }

            MoneyLedgerTheme(appearance = appearance) {
                AppNavigation()
            }
        }
        LaunchGate.holdFirstFrame(findViewById(android.R.id.content))
    }

    private fun syncSystemNightMode(mode: AppThemeMode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
            when (mode) {
                AppThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                AppThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                AppThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            }
        )
    }

    override fun onStart() {
        super.onStart()
        // Off the main thread: opening the job database can take a moment.
        lifecycleScope.launch(Dispatchers.Default) {
            runCatching { AutoBackupScheduler.onAppOpened(applicationContext) }
                .onFailure { Log.w("AutoBackup", "Could not check automatic backups", it) }
        }
    }
}
