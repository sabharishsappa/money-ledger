package com.example

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.backup.AutoBackupScheduler
import com.example.ui.screens.AppNavigation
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

            DisposableEffect(isDark) {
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
