package com.example

import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver

/**
 * Holds the first frame until the ledger has loaded, so the app opens straight into the user's
 * entries (system splash, then content) instead of flashing a loading page in between. If loading
 * takes longer than [MAX_HOLD_MS], drawing starts anyway and the branded loading page shows.
 */
object LaunchGate {
    private const val MAX_HOLD_MS = 900L

    @Volatile
    private var ready = false

    /** Called once there is something real to show: the ledger, the PIN page or an error. */
    fun markReady() {
        ready = true
    }

    fun holdFirstFrame(content: View) {
        if (ready) return
        val startedAt = SystemClock.uptimeMillis()
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val show = ready || SystemClock.uptimeMillis() - startedAt > MAX_HOLD_MS
                if (show) content.viewTreeObserver.removeOnPreDrawListener(this)
                return show
            }
        })
    }
}
