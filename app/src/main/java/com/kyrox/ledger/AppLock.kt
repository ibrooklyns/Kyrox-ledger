package com.kyrox.ledger

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/** "Lock after" choices, in milliseconds spent in the background. 0 = every time the app is left. */
val LOCK_DELAY_CHOICES = listOf(0L, 60_000L, 5 * 60_000L, 15 * 60_000L)

/** Full wording, for the Settings summary. */
fun lockDelayLabel(ms: Long): String = when (ms) {
    0L -> "Immediately"
    else -> "after ${ms / 60_000} min"
}

/** Short wording, for the option chips. */
fun lockDelayChip(ms: Long): String = when (ms) {
    0L -> "Instant"
    else -> "${ms / 60_000} min"
}

/**
 * True when the app has been in the background long enough to lock again.
 * [backgroundedAt] <= 0 means the app was never left, so there is nothing to lock.
 */
fun lockDue(backgroundedAt: Long, now: Long, delayMs: Long): Boolean =
    backgroundedAt > 0L && now - backgroundedAt >= delayMs

/** The activity behind a Compose context (the context is often a wrapper around it). */
fun Context.hostActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/**
 * App lock. There is no PIN of our own to store or leak: unlocking uses the phone's own screen lock
 * (fingerprint, face, PIN, pattern or password) through the system prompt.
 *
 * The state lives here, outside the activity, so rotating the phone or recreating the activity never
 * locks the app again. A fresh process always starts locked.
 */
object AppLock {
    /** Needs Android 9 for the system prompt with a screen-lock fallback. */
    private const val MIN_SDK = 28

    // Quiet error codes: the person simply backed out, so nothing is shown.
    private const val ERROR_CANCELED = 5
    private const val ERROR_USER_CANCELED = 10
    private const val ERROR_NEGATIVE_BUTTON = 13

    var enabled by mutableStateOf(false)
        private set
    var delayMs by mutableStateOf(60_000L)
        private set
    var hideInRecents by mutableStateOf(true)
        private set

    /** True while the lock screen covers the app. */
    var locked by mutableStateOf(false)
        private set

    /** Why the last unlock attempt failed (for example "Too many attempts"), shown on the lock screen. */
    var message by mutableStateOf<String?>(null)
        private set

    /** Goes up every time the app comes to the front; the lock screen asks to unlock again on each one. */
    var resumeTick by mutableStateOf(0)
        private set

    private var loaded = false
    private var backgroundedAt = 0L
    private var authenticating = false
    private var lastErrorAt = 0L

    /** The phone has a screen lock and the system prompt exists. */
    fun isAvailable(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < MIN_SDK) return false
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return keyguard?.isDeviceSecure == true
    }

    /** Reads the saved settings. The first call in a process also decides whether the app starts locked. */
    fun load(context: Context) {
        val prefs = Prefs(context)
        var on = prefs.appLockEnabled
        // The screen lock was removed from the phone since: never leave the person locked out of their own data.
        if (on && !isAvailable(context)) {
            prefs.appLockEnabled = false
            on = false
        }
        enabled = on
        delayMs = prefs.appLockDelayMs
        hideInRecents = prefs.appLockHideRecents
        if (!loaded) {
            loaded = true
            locked = on
        }
    }

    fun setEnabled(context: Context, on: Boolean) {
        Prefs(context).appLockEnabled = on
        enabled = on
        // Whoever just confirmed their identity to change this is already in.
        locked = false
        message = null
        backgroundedAt = 0L
    }

    fun setDelay(context: Context, ms: Long) {
        Prefs(context).appLockDelayMs = ms
        delayMs = ms
    }

    fun setHideInRecents(context: Context, hide: Boolean) {
        Prefs(context).appLockHideRecents = hide
        hideInRecents = hide
    }

    /** The app left the screen. Not counted while the unlock prompt itself is up. */
    fun onBackgrounded() {
        if (enabled && !locked && !authenticating) backgroundedAt = SystemClock.elapsedRealtime()
    }

    /** The app came back. Locks it when it was away longer than the chosen delay. */
    fun onForegrounded() {
        val at = backgroundedAt
        backgroundedAt = 0L
        if (enabled && !authenticating && lockDue(at, SystemClock.elapsedRealtime(), delayMs)) locked = true
        resumeTick++
    }

    /** Asks the lock screen to unlock. [auto] attempts are skipped right after a cancel so the prompt never loops. */
    fun requestUnlock(activity: Activity, auto: Boolean) {
        if (!locked || authenticating) return
        if (auto && SystemClock.elapsedRealtime() - lastErrorAt < 1500L) return
        message = null
        authenticate(activity, "Unlock Kyrox Ledger") { ok, error ->
            if (ok) {
                locked = false
                message = null
                backgroundedAt = 0L
            } else {
                message = error
            }
        }
    }

    /**
     * Shows the system prompt (biometrics, with the phone's screen lock as the fallback).
     * [onDone] gets true on success, or false and an error text worth showing (null when the person just backed out).
     */
    @Suppress("DEPRECATION")
    fun authenticate(activity: Activity, title: String, onDone: (Boolean, String?) -> Unit) {
        if (Build.VERSION.SDK_INT < MIN_SDK) {
            onDone(false, "App lock needs Android 9 or newer")
            return
        }
        if (authenticating) return
        authenticating = true
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                authenticating = false
                onDone(true, null)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                authenticating = false
                lastErrorAt = SystemClock.elapsedRealtime()
                val quiet = errorCode == ERROR_CANCELED || errorCode == ERROR_USER_CANCELED ||
                    errorCode == ERROR_NEGATIVE_BUTTON
                onDone(false, if (quiet) null else errString?.toString())
            }
        }
        try {
            val builder = BiometricPrompt.Builder(activity).setTitle(title)
            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                builder.setDeviceCredentialAllowed(true)
            }
            builder.build().authenticate(CancellationSignal(), ContextCompat.getMainExecutor(activity), callback)
        } catch (e: Exception) {
            // Keep the real reason in logcat; the person only gets the short message below.
            android.util.Log.w("AppLock", "Could not open the unlock prompt", e)
            authenticating = false
            lastErrorAt = SystemClock.elapsedRealtime()
            onDone(false, "Couldn't open the unlock prompt")
        }
    }

    /** Blanks the app's preview in the recent-apps list while the lock is on. */
    fun applyRecentsPrivacy(activity: Activity) {
        val hide = enabled && hideInRecents
        if (Build.VERSION.SDK_INT >= 33) {
            activity.setRecentsScreenshotEnabled(!hide)
        } else if (hide) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
