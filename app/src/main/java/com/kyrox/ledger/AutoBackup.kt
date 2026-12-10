package com.kyrox.ledger

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.util.Calendar
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

object AutoBackupScheduler {
    const val OFF = "OFF"
    const val DAILY = "DAILY"
    const val WEEKLY = "WEEKLY"
    const val MONTHLY = "MONTHLY"
    private const val REQUEST = 73104

    fun schedule(context: Context, frequency: String) {
        val app = context.applicationContext
        val alarm = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pendingIntent(app)
        alarm.cancel(pi)
        if (frequency == OFF || LedgerRepository.isDemoActive()) return
        val next = Calendar.getInstance().apply {
            when (frequency) {
                DAILY -> add(Calendar.DAY_OF_YEAR, 1)
                WEEKLY -> add(Calendar.DAY_OF_YEAR, 7)
                MONTHLY -> add(Calendar.MONTH, 1)
                else -> return
            }
            set(Calendar.HOUR_OF_DAY, 3)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
    }

    fun scheduleNext(context: Context) = schedule(context, Prefs(context).autoBackupFrequency)

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, AutoBackupReceiver::class.java).setAction("com.kyrox.ledger.AUTO_BACKUP")
        return PendingIntent.getBroadcast(context, REQUEST, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

/** Encrypts the remembered backup password with an Android Keystore AES key. */
object AutoBackupPassword {
    private const val ALIAS = "kyrox_auto_backup_password"

    private fun key(): javax.crypto.SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? javax.crypto.SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    fun save(context: Context, password: CharArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(String(password).toByteArray(Charsets.UTF_8))
        val packed = cipher.iv + encrypted
        Prefs(context).autoBackupPassword = Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    fun read(context: Context): CharArray? {
        val packed = runCatching { Base64.decode(Prefs(context).autoBackupPassword, Base64.DEFAULT) }.getOrNull()
            ?: return null
        if (packed.size < 29) return null
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
            String(cipher.doFinal(packed, 12, packed.size - 12), Charsets.UTF_8).toCharArray()
        }.getOrNull()
    }

    fun clear(context: Context) {
        Prefs(context).autoBackupPassword = ""
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }
}

class AutoBackupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (LedgerRepository.isDemoActive()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext
                val prefs = Prefs(app)
                val frequency = prefs.autoBackupFrequency
                if (frequency == AutoBackupScheduler.OFF) return@launch
                val password = AutoBackupPassword.read(app) ?: return@launch
                try {
                    val now = System.currentTimeMillis()
                    val bytes = LedgerBackup.build(LedgerRepository.get(app).snapshot(includeProjects = prefs.includeProjects), now, password)
                    val dir = File(app.filesDir, "automatic_backups")
                    if (!dir.exists() && !dir.mkdirs()) throw java.io.IOException("Cannot create backup folder")
                    val target = File(dir, "ledger-auto-${java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date(now))}.ledgerbak")
                    val temp = File(dir, target.name + ".tmp")
                    FileOutputStream(temp).use { it.write(bytes); it.fd.sync() }
                    if (!temp.renameTo(target)) {
                        temp.copyTo(target, overwrite = true)
                        temp.delete()
                    }
                    dir.listFiles()?.filter { it.isFile && it.name.endsWith(".ledgerbak") }
                        ?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
                    prefs.lastBackupAt = now
                } finally {
                    password.fill('\u0000')
                }
            } catch (_: Exception) {
                // Keep the existing backup if a new one cannot be completed.
            } finally {
                AutoBackupScheduler.scheduleNext(context)
                pending.finish()
            }
        }
    }
}
