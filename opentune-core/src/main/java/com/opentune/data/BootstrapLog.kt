package com.opentune.data

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * LePlay transplant diagnostic: LeMusic startup is deferred out of
 * Application.onCreate (0.1.8-test5), so a failure inside it must still
 * leave a trace the next Home launch can show. Failures append to the
 * same startup_crash.txt the app module's StartupCrash dialog reads,
 * and every phase leaves a breadcrumb so a silent death still says
 * how far startup got.
 */
object BootstrapLog {
    fun breadcrumb(context: Context, phase: String) {
        runCatching {
            File(context.filesDir, "lemusic_breadcrumb.txt")
                .appendText("${System.currentTimeMillis()} $phase\n")
        }
    }

    fun record(context: Context, phase: String, throwable: Throwable) {
        runCatching {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            File(context.filesDir, "startup_crash.txt")
                .appendText("LeMusic init step failed: $phase\n$sw\n")
        }
        breadcrumb(context, "FAILED $phase: ${throwable.javaClass.simpleName}: ${throwable.message}")
    }

    inline fun step(context: Context, phase: String, block: () -> Unit) {
        breadcrumb(context, phase)
        try {
            block()
        } catch (t: Throwable) {
            record(context, phase, t)
        }
    }
}
