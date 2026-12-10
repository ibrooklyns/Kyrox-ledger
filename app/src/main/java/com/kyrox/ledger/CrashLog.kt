package com.kyrox.ledger

import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date

/**
 * Saves the stack trace of a crash to a private file. It is read in Settings > Developer (switch
 * that on by tapping the app name in About 7 times). Only when the app crashes again right after
 * starting is the report shown straight away, before the app opens, so a launch crash can be read.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                File(app.filesDir, FILE).writeText(
                    "Time: ${Date()}\nThread: ${thread.name}\n" +
                        "Android: ${android.os.Build.VERSION.SDK_INT}\n\n$sw"
                )
            }
            runCatching { read(app)?.let { copyToDownloads(app, it) } }
            previous?.uncaughtException(thread, error)
        }
    }

    /** A copy you can open in a file manager: Downloads on Android 10+, the app's own folder before that. */
    private fun copyToDownloads(context: Context, report: String) {
        val name = "kyroxledger-crash-${System.currentTimeMillis()}.txt"
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
            resolver.openOutputStream(uri)?.use { it.write(report.toByteArray()) }
        } else {
            context.getExternalFilesDir(null)?.let { File(it, name).writeText(report) }
        }
    }

    fun read(context: Context): String? =
        runCatching {
            val f = File(context.filesDir, FILE)
            if (f.exists()) f.readText().ifBlank { null } else null
        }.getOrNull()

    /** True when the saved crash is only seconds old, i.e. the app is crashing as it starts. */
    fun justCrashed(context: Context, withinMs: Long = 20_000L): Boolean =
        runCatching {
            val f = File(context.filesDir, FILE)
            f.exists() && System.currentTimeMillis() - f.lastModified() < withinMs
        }.getOrDefault(false)

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
    }

    /** Shows the report; [onClose] runs after it is dismissed (the report is cleared first). */
    fun showReport(activity: Activity, report: String, onClose: () -> Unit) {
        val d = activity.resources.displayMetrics.density
        fun dp(n: Int) = (n * d).toInt()

        val title = TextView(activity).apply {
            text = "The app crashed last time"
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        }
        val hint = TextView(activity).apply {
            text = "Tap Copy, then paste it to whoever is fixing the app."
            setTextColor(Color.parseColor("#B0B0B0"))
            textSize = 13f
            setPadding(0, dp(4), 0, dp(10))
        }
        val trace = TextView(activity).apply {
            text = report
            setTextColor(Color.parseColor("#E6E6E6"))
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(activity).apply { addView(trace) }

        val dialog = Dialog(activity)
        fun finish() {
            clear(activity)
            dialog.dismiss()
            onClose()
        }
        val copy = Button(activity).apply {
            text = "Copy and continue"
            setOnClickListener {
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("crash report", report))
                finish()
            }
        }
        val skip = Button(activity).apply {
            text = "Continue"
            setOnClickListener { finish() }
        }
        val buttons = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            addView(skip)
            addView(copy)
        }
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(10))
            addView(title)
            addView(hint)
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(buttons)
        }

        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(column)
        dialog.setCancelable(false)
        dialog.window?.apply {
            setBackgroundDrawable(GradientDrawable().apply {
                setColor(Color.parseColor("#1B1B1B"))
                cornerRadius = dp(18).toFloat()
            })
            setLayout(
                (activity.resources.displayMetrics.widthPixels * 0.94f).toInt(),
                (activity.resources.displayMetrics.heightPixels * 0.8f).toInt()
            )
        }
        dialog.show()
    }
}
