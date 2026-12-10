package com.kyrox.ledger

import android.accounts.Account
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Stores the app's encrypted backup in the user's Google Drive "app data" folder: a hidden space
 * only this app can read, which does not appear in the Drive app and uses the user's own storage.
 * The file is the same password-encrypted .ledgerbak the normal backup makes, so Google only ever
 * holds ciphertext.
 */
object DriveBackup {
    private const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    private const val FILE_NAME = "kyrox-ledger.ledgerbak"
    private const val MAX_BYTES = 48L * 1024 * 1024

    class Auth(val token: String?, val consent: PendingIntent?)

    /** Asks Google for access to the app-data folder. [onResult] gets null when it fails outright. */
    fun authorize(activity: Activity, email: String, onResult: (Auth?) -> Unit) {
        val builder = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE)))
        if (email.isNotBlank()) builder.setAccount(Account(email, "com.google"))
        Identity.getAuthorizationClient(activity).authorize(builder.build())
            .addOnSuccessListener { r ->
                val pending = r.pendingIntent
                onResult(
                    when {
                        r.hasResolution() && pending != null -> Auth(null, pending)
                        r.hasResolution() -> null
                        else -> Auth(r.accessToken, null)
                    }
                )
            }
            .addOnFailureListener { onResult(null) }
    }

    /** Reads the access token out of the consent screen's result. */
    fun tokenFromConsent(activity: Activity, data: Intent?): String? = runCatching {
        Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data).accessToken
    }.getOrNull()

    // ---- Drive REST (call from a background thread) ------------------------------------------

    private fun connect(url: String, token: String, method: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
        }

    private fun check(c: HttpURLConnection) {
        val code = c.responseCode
        if (code !in 200..299) throw IOException("Drive answered $code")
    }

    private fun findId(token: String): String? {
        val q = URLEncoder.encode("name='$FILE_NAME'", "UTF-8")
        val c = connect(
            "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=$q&fields=files(id)&pageSize=1",
            token, "GET"
        )
        try {
            check(c)
            val files = JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optJSONArray("files")
            return if (files != null && files.length() > 0) files.getJSONObject(0).getString("id") else null
        } finally {
            c.disconnect()
        }
    }

    /** Creates the backup file, or replaces the one already there. */
    fun upload(token: String, bytes: ByteArray) {
        val id = findId(token)
        val c: HttpURLConnection
        if (id == null) {
            val boundary = "kyroxledger" + System.nanoTime()
            c = connect("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart", token, "POST")
            c.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
            c.doOutput = true
            val meta = JSONObject().put("name", FILE_NAME).put("parents", org.json.JSONArray().put("appDataFolder")).toString()
            val body = ByteArrayOutputStream().apply {
                write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n".toByteArray())
                write("--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray())
                write(bytes)
                write("\r\n--$boundary--".toByteArray())
            }.toByteArray()
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
        } else {
            // HttpURLConnection has no PATCH; Drive accepts it as an override on a POST.
            c = connect("https://www.googleapis.com/upload/drive/v3/files/$id?uploadType=media", token, "POST")
            c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            c.setRequestProperty("Content-Type", "application/octet-stream")
            c.doOutput = true
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
        }
        try {
            check(c)
        } finally {
            c.disconnect()
        }
    }

    /** The saved backup, or null when none has been uploaded yet. */
    fun download(token: String): ByteArray? {
        val id = findId(token) ?: return null
        val c = connect("https://www.googleapis.com/drive/v3/files/$id?alt=media", token, "GET")
        try {
            check(c)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            c.inputStream.use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (out.size() + n > MAX_BYTES) throw IOException("Backup too large")
                    out.write(buf, 0, n)
                }
            }
            return out.toByteArray()
        } finally {
            c.disconnect()
        }
    }
}
