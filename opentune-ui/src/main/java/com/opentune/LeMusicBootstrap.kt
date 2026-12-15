package com.opentune

import android.app.Application
import android.content.Context
import androidx.work.WorkManager
import com.opentune.data.BootstrapLog

/**
 * LePlay transplant: NepTune startup is deferred out of
 * Application.onCreate. The 0.1.8 test builds force closed before any
 * UI with the whole chain in Application; now LePlay Home starts
 * exactly like 0.1.7, and LeMusic initializes on first use: the
 * LeMusic tab, the music activity, the playback service, workers and
 * widgets. Idempotent and per-step guarded; failures land in
 * startup_crash.txt for the Home dialog, phases in
 * lemusic_breadcrumb.txt.
 */
object LeMusicBootstrap {
    @Volatile
    var started: Boolean = false
        private set

    fun ensureInit(context: Context) {
        if (started) return
        synchronized(this) {
            if (started) return
            val app = context.applicationContext as Application
            BootstrapLog.breadcrumb(app, "bootstrap:start")
            // Clear periodic jobs earlier transplant builds scheduled
            // (updater, usage telemetry, addon catalog). New-releases
            // stays: it is a user-facing music feature.
            BootstrapLog.step(app, "bootstrap:clear-old-jobs") {
                val work = WorkManager.getInstance(app)
                listOf(
                    "update-check",
                    "usage-batch-upload",
                    "usage-first-report",
                    "audio-source-refresh",
                ).forEach { work.cancelUniqueWork(it) }
            }
            BootstrapLog.step(app, "bootstrap:initMusic") { OpenTuneApp.initMusic(app) }
            started = true
            BootstrapLog.breadcrumb(app, "bootstrap:done")
        }
    }
}
