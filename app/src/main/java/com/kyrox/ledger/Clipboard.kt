package com.kyrox.ledger

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context

/** Copies a non-blank email address as plain text, so clipboard previews show it unmasked. */
fun copyEmail(context: Context, email: String): Boolean {
    if (email.isBlank()) return false
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    val clip = ClipData.newPlainText("Email", email)
    clipboard.setPrimaryClip(clip)
    return true
}

fun copyText(context: Context, label: String, text: String): Boolean {
    if (LedgerRepository.isDemoActive()) return false
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    val clip = android.content.ClipData.newPlainText(label, text)
    if (android.os.Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = android.os.PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    clipboard.setPrimaryClip(clip)
    return true
}
