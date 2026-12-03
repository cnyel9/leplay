package com.leplay.app

import android.content.Context
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Diagnostic added in 0.1.8-test2: the first OpenTune transplant build
 * force closed on the test phone before any UI appeared, and there is no
 * logcat access to that phone. This records the stack trace of a failed
 * startup (Application.onCreate) or of any later uncaught crash to a
 * file; the next launch shows it in a dialog so it can be copied out.
 */
object StartupCrash {
    private const val FILE_NAME = "startup_crash.txt"

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    fun record(context: Context, throwable: Throwable) {
        runCatching {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            file(context).writeText(sw.toString())
        }
    }

    fun installHandler(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            record(appContext, throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** Returns the stored trace once, clearing it. */
    fun take(context: Context): String? {
        val f = file(context)
        if (!f.exists()) return null
        val text = runCatching { f.readText() }.getOrNull()
        runCatching { f.delete() }
        return text?.takeIf { it.isNotBlank() }
    }
}

@Composable
fun StartupCrashDialog(trace: String, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Startup crash (0.1.8-test2)") },
        text = {
            Text(
                text = trace,
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState())
            )
        },
        confirmButton = {
            TextButton(onClick = { clipboard.setText(AnnotatedString(trace)) }) {
                Text("Copy")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
