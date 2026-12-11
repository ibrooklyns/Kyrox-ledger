package com.kyrox.ledger

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContentResolver
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.LocalDate

const val EXTRA_ID = "account_id"
const val EXTRA_OPEN = "open_account_id"
const val EXTRA_BOOKING_ID = "booking_id"
const val EXTRA_OPEN_LEDGER = "open_ledger"

private const val PI_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
// ONE group for every notification the app posts (ready, dormant, renewal, booking, automation), so the system
// shows them together under a single bundle like any other app instead of as separate entries.
private const val READY_GROUP = "kyrox_ledger_all"
private const val READY_SUMMARY_ID = 999
private const val EXTRA_KIND = "ledger_kind"
private const val KIND_READY = "ready"

object ReminderScheduler {

    private fun alarmIntent(context: Context, id: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context, id.toInt(),
            Intent(context, ResetAlarmReceiver::class.java).putExtra(EXTRA_ID, id),
            PI_FLAGS
        )

    fun cancel(context: Context, id: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(alarmIntent(context, id))
    }

    /** Arms (or removes) the alarm so it matches the account's current state. */
    fun sync(context: Context, a: Account) {
        if (LedgerRepository.isDemoActive()) return
        cancel(context, a.id)
        if (!a.active || !a.notifyOn) return
        val prefs = Prefs(context)
        val notifyAt = if (prefs.quietEnabled) {
            alertTime(a.resetAt, prefs.quietStartMinutes, prefs.quietEndMinutes, ZoneId.systemDefault())
        } else a.resetAt
        // Deferred alarms stay armed even when the reset time itself is already in the past.
        if (notifyAt <= System.currentTimeMillis()) return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = alarmIntent(context, a.id)
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, notifyAt, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, notifyAt, pi)
    }
}

object NotificationHelper {
    // A channel's sound is fixed once it exists, so a changed sound needs a new channel id (v5).
    // v4 was created while the release build could strip raw/kyrox_noti (it was only named in a string), so its
    // sound never resolved and stayed silent for good; v5 starts clean and the file is now kept (res/raw/keep.xml).
    const val CHANNEL_ID = "reset_alerts_v5"
    private const val OLD_CHANNEL_ID = "reset_alerts_v4"
    private const val OLDER_CHANNEL_ID = "reset_alerts_v3"
    private const val OLDEST_CHANNEL_ID = "reset_alerts_v2"
    private const val QUIET_CHANNEL_ID = "reset_alerts_quiet"

    fun notifId(accountId: Long): Int = 1000 + accountId.toInt()

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // The URI uses the resource NAME (a numeric id changes between builds and silenced v3). R.raw.kyrox_noti is
        // still referenced so the resource shrinker can see that the file is used.
        val soundName = context.resources.getResourceEntryName(R.raw.kyrox_noti)
        val alertSound = Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/raw/$soundName")
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Reset alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                setSound(
                    alertSound,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            }
        )
        nm.deleteNotificationChannel(OLD_CHANNEL_ID)
        nm.deleteNotificationChannel(OLDER_CHANNEL_ID)
        nm.deleteNotificationChannel(OLDEST_CHANNEL_ID)
        val quiet = NotificationChannel(QUIET_CHANNEL_ID, "Quiet reset alerts", NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
        }
        nm.createNotificationChannel(quiet)
        val dormant = NotificationChannel("dormant_alerts", "Dormant account alerts", NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
        }
        nm.createNotificationChannel(dormant)
        val renewal = NotificationChannel("renewal_reminders", "Subscription renewal reminders", NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null); enableVibration(false); enableLights(false)
        }
        nm.createNotificationChannel(renewal)
        val booking = NotificationChannel("booking_reminders", "Runway booking reminders", NotificationManager.IMPORTANCE_HIGH)
        nm.createNotificationChannel(booking)
        nm.deleteNotificationChannel("start_nudge")
    }

    private fun appPendingIntent(context: Context, requestCode: Int = 0): PendingIntent =
        PendingIntent.getActivity(
            context, requestCode,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PI_FLAGS
        )

    /** Puts a non-"ready" notification into the shared app group (it alerts on its own; the summary stays silent). */
    private fun NotificationCompat.Builder.inAppGroup(): NotificationCompat.Builder =
        setGroup(READY_GROUP).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)

    /** Cancels [id] and, only if it was really posted, rebuilds the shared summary. */
    private fun cancelAndRefresh(context: Context, id: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val posted = runCatching { nm.activeNotifications.any { it.id == id } }.getOrDefault(false)
        NotificationManagerCompat.from(context).cancel(id)
        if (posted) refreshGroupSummary(context)
    }

    @SuppressLint("MissingPermission")
    fun show(context: Context, a: Account) {
        if (LedgerRepository.isDemoActive()) return
        ensureChannel(context)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val open = PendingIntent.getActivity(
            context, a.id.toInt() + 10_000,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN, a.id)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PI_FLAGS
        )
        // Check in only appears when there is a last task: it carries on with that task (the receiver keeps
        // the account's current task, so nothing is overwritten).
        val checkIn = if (a.displayTitle.isNotBlank()) PendingIntent.getBroadcast(
            context, a.id.toInt() + 50_000,
            Intent(context, CheckInReceiver::class.java).putExtra(EXTRA_ID, a.id),
            PI_FLAGS
        ) else null

        val channel = if (a.quietAlerts) QUIET_CHANNEL_ID else CHANNEL_ID
        // Every ready alert alerts on its own (sound, vibration and heads-up). The group summary is silent
        // (GROUP_ALERT_CHILDREN there). Handing the alert to the summary made the system mute the child and,
        // on current Android, no heads-up appeared: only a vibration.
        val n = readyBuilder(context, a, channel, open, checkIn)
            .setGroup(READY_GROUP)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .addExtras(android.os.Bundle().apply { putString(EXTRA_KIND, KIND_READY) })
            .build()

        NotificationManagerCompat.from(context).notify(notifId(a.id), n)
        // Remembered so a reboot only posts the alerts that were really missed.
        Prefs(context).let { it.readyAlerted = it.readyAlerted + (a.id to a.resetAt) }
        refreshGroupSummary(context, a)
    }

    /**
     * The "ready" notification itself, shared by the real alert and the test one so they always look the same.
     * It is a custom layout, so the account is identified without opening anything:
     *   collapsed = name / email / "Last: task"        (three lines, nothing squeezed into the header)
     *   expanded  = name / email / "Last task: ..." / "Cooldown finished. This account is ready to use."
     * The large icon is the profile picture. Buttons: Check in (only when [checkIn] is given) and Open; tapping the card opens the profile.
     */
    private fun readyBuilder(
        context: Context, a: Account, channel: String, open: PendingIntent, checkIn: PendingIntent?
    ): NotificationCompat.Builder {
        val taskTitle = a.displayTitle.trim()
        val optedThread = if (taskTitle.isNotBlank()) LedgerRepository.get(context).threadsAll()
            .firstOrNull { it.title.equals(taskTitle, ignoreCase = true) && Prefs(context).threadReminderEnabled(it.id) } else null
        val email = a.email.trim().ifBlank { "No email" }
        val headline = "${a.name} is ready"
        val lastShort = if (taskTitle.isNotBlank()) "Last: $taskTitle" else "No task yet"
        val lastFull = if (taskTitle.isNotBlank()) "Last task: $taskTitle" + (if (optedThread != null) " (thread reminder on)" else "") else "No task yet"
        val note = "Cooldown finished. This account is ready to use."

        val collapsed = RemoteViews(context.packageName, R.layout.notification_ready_collapsed).apply {
            setTextViewText(R.id.n_name, headline)
            setTextViewText(R.id.n_email, email)
            setTextViewText(R.id.n_task, lastShort)
        }
        val expanded = RemoteViews(context.packageName, R.layout.notification_ready_expanded).apply {
            setTextViewText(R.id.n_name, headline)
            setTextViewText(R.id.n_email, email)
            setTextViewText(R.id.n_task, lastFull)
            setTextViewText(R.id.n_note, note)
        }
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_kyrox)
            .setColor(PRISM_ACCENT)
            .setLargeIcon(notificationAvatar(context, a))
            // Plain title/text still carry the identity for the lock screen, watches and the bundled summary.
            .setContentTitle(a.name)
            .setContentText("$email \u00b7 $lastShort")
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(collapsed)
            .setCustomBigContentView(expanded)
            .setPriority(if (a.quietAlerts) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(open)
            // Buttons: "Check in" (carries on with the last task; only when there is one) and "Open" (the profile).
            // Tapping the card itself always opens the account profile too.
            .apply {
                if (checkIn != null) addAction(0, "Check in", checkIn)
                addAction(0, "Open", open)
            }
            .setAutoCancel(true)
    }

    /**
     * Test notification: built exactly like the real one from a real account (one with a last task if there is
     * one), so the person sees how it will look. Nothing is grouped or remembered, and its Check in button only
     * dismisses the test, so no real account is changed.
     */
    @SuppressLint("MissingPermission")
    fun showTest(context: Context) {
        if (LedgerRepository.isDemoActive()) return
        ensureChannel(context)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val all = runCatching { LedgerRepository.active(context).accounts() }.getOrDefault(emptyList())
        // A different real account each time (never the one used for the previous test while others exist).
        val pool = all.filter { it.active }.ifEmpty { all }
        val sample = pool.filter { it.id != lastTestAccountId }.ifEmpty { pool }.randomOrNull()
            ?: Account(id = 0L, name = "Test account", email = "test@example.com", taskTitle = "Write product description")
        lastTestAccountId = sample.id
        val dismiss = PendingIntent.getBroadcast(
            context, 900_002,
            Intent(context, TestAlarmReceiver::class.java).setAction(ACTION_DISMISS_TEST),
            PI_FLAGS
        )
        val checkIn = if (sample.displayTitle.isNotBlank()) dismiss else null
        val n = readyBuilder(context, sample, CHANNEL_ID, appPendingIntent(context), checkIn).build()
        NotificationManagerCompat.from(context).notify(TEST_NOTIFICATION_ID, n)
    }

    @Volatile private var lastTestAccountId: Long = -1L

    const val ACTION_DISMISS_TEST = "com.kyrox.ledger.action.DISMISS_TEST"
    const val TEST_NOTIFICATION_ID = 900_001

    /**
     * The person has now seen this account (opened its profile, expanded its card, or came in through its
     * notification), so its "ready" alert has done its job: remove it and update the bundle.
     */
    fun dismissForAccount(context: Context, accountId: Long) {
        if (LedgerRepository.isDemoActive()) return
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.activeNotifications.none { it.id == notifId(accountId) }) return
            NotificationManagerCompat.from(context).cancel(notifId(accountId))
            refreshGroupSummary(context)
        }
    }

    /** Rebuilds the expandable group summary from currently posted child notifications. */
    @SuppressLint("MissingPermission")
    fun refreshGroupSummary(context: Context, justPosted: Account? = null, recheck: Boolean = true) {
        if (LedgerRepository.isDemoActive()) return
        // cancel()/notify() reach the system asynchronously, so activeNotifications can still list a child that was
        // just cancelled. With the summary now kept for a single child, that stale read left a lone
        // "1 account ready" summary on screen after the last alert was cleared. Re-read once a moment later.
        if (recheck) {
            val app = context.applicationContext
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                { runCatching { refreshGroupSummary(app, null, recheck = false) } }, 600L
            )
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val children = nm.activeNotifications.filter { sbn ->
            sbn.notification.group == READY_GROUP &&
                (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
        }
        val postedMissing = justPosted != null && children.none { it.id == notifId(justPosted.id) }
        val count = children.size + if (postedMissing) 1 else 0
        // The summary is kept from the first child on (the system shows a lone child by itself). Creating it only
        // at the second alert left the first one outside the bundle on some launchers.
        if (count < 1) {
            nm.cancel(READY_SUMMARY_ID)
            return
        }
        val readyChildren = children.filter { it.notification.extras.getString(EXTRA_KIND) == KIND_READY }
        val onlyReady = children.size == readyChildren.size
        val names = children.map { sbn ->
            sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
                ?: "Account"
        }.toMutableList().apply { if (postedMissing) add(justPosted!!.name) }
        val quietChannels = setOf(QUIET_CHANNEL_ID, "dormant_alerts", "renewal_reminders")
        val allQuiet = children.all { it.notification.channelId in quietChannels } &&
            (!postedMissing || justPosted!!.quietAlerts)
        val summaryChannel = if (allQuiet) QUIET_CHANNEL_ID else CHANNEL_ID
        // Tapping the bundle opens a profile too: the account just posted, else the newest ready one.
        val openId: Long? = justPosted?.id
            ?: readyChildren.maxByOrNull { it.postTime }?.let { (it.id - 1000).toLong() }
        val summaryOpen = if (openId != null) PendingIntent.getActivity(
            context, READY_SUMMARY_ID,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN, openId)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PI_FLAGS
        ) else appPendingIntent(context)
        val title = when {
            onlyReady && count == 1 -> "1 account ready"
            onlyReady -> "$count accounts ready"
            count == 1 -> "1 Ledger notification"
            else -> "$count Ledger notifications"
        }
        val summary = NotificationCompat.Builder(context, summaryChannel)
            .setSmallIcon(R.drawable.ic_stat_kyrox)
            .setColor(PRISM_ACCENT)
            .setContentTitle(title)
            .setContentText(if (onlyReady) "Tap to view ready accounts" else "Tap to open Ledger")
            .setStyle(NotificationCompat.InboxStyle().setBigContentTitle(title).also { style -> names.forEach { style.addLine(it) } })
            .setGroup(READY_GROUP)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setOnlyAlertOnce(true)
            .setContentIntent(summaryOpen)
            .setAutoCancel(true)
            .build()
        nm.notify(READY_SUMMARY_ID, summary)
    }

    /** One low-priority notification listing newly dormant accounts. */
    @SuppressLint("MissingPermission")
    fun showDormant(context: Context, accounts: List<Account>, thresholdDays: Int) {
        if (LedgerRepository.isDemoActive() || accounts.isEmpty()) return
        ensureChannel(context)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val count = accounts.size
        val title = "$count account${if (count == 1) "" else "s"} not used for $thresholdDays+ days"
        val names = accounts.map { it.name }
        val open = PendingIntent.getActivity(
            context, 20_999,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PI_FLAGS
        )
        val notification = NotificationCompat.Builder(context, "dormant_alerts")
            .setSmallIcon(R.drawable.ic_stat_kyrox)
            .setColor(Color.rgb(255, 149, 0))
            .setContentTitle(title)
            .setContentText("Tap to review dormant accounts")
            .setStyle(NotificationCompat.InboxStyle().setBigContentTitle(title).also { style -> names.forEach { style.addLine(it) } })
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(open)
            .setAutoCancel(true)
            .inAppGroup()
            .build()
        NotificationManagerCompat.from(context).notify(DORMANT_NOTIFICATION_ID, notification)
        refreshGroupSummary(context)
    }

    @SuppressLint("MissingPermission")
    fun showBooking(context: Context, booking: SlotBooking, account: Account, thread: WorkThread) {
        if (LedgerRepository.isDemoActive() || !account.notifyOn || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ensureChannel(context)
        val requestCode = 400_000 + booking.id.toInt()
        val open = PendingIntent.getActivity(
            context, requestCode,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN_LEDGER, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PI_FLAGS
        )
        val title = "Slot open: continue ${thread.title} on ${account.name}"
        val channel = if (account.quietAlerts) QUIET_CHANNEL_ID else "booking_reminders"
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_kyrox)
            .setColor(PRISM_ACCENT)
            .setContentTitle(title)
            .setContentText("Your booked Runway slot is ready.")
            .setStyle(NotificationCompat.BigTextStyle().bigText(title))
            .setPriority(if (account.quietAlerts) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .inAppGroup()
            .build()
        NotificationManagerCompat.from(context).notify(requestCode, notification)
        refreshGroupSummary(context)
    }

    fun cancelBooking(context: Context, bookingId: Long) {
        cancelAndRefresh(context, 400_000 + bookingId.toInt())
    }

    @SuppressLint("MissingPermission")
    fun showRenewal(context: Context, account: Account, days: Long) {
        if (LedgerRepository.isDemoActive() || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ensureChannel(context)
        val title = if (days == 0L) "${account.name} renews today" else "${account.name} renews in $days days"
        val text = account.budget?.let { "Budget: ${fmtBudget(it)}" } ?: "Subscription renewal reminder"
        val open = appPendingIntent(context, 30_000 + account.id.toInt())
        val n = NotificationCompat.Builder(context, "renewal_reminders")
            .setSmallIcon(R.drawable.ic_stat_kyrox).setColor(Color.rgb(255, 149, 0))
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_LOW).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open).setAutoCancel(true).inAppGroup().build()
        NotificationManagerCompat.from(context).notify(30_000 + account.id.toInt(), n)
        refreshGroupSummary(context)
    }

    fun cancelRenewal(context: Context, accountId: Long) {
        cancelAndRefresh(context, 30_000 + accountId.toInt())
    }

    fun cancelDormant(context: Context) {
        cancelAndRefresh(context, DORMANT_NOTIFICATION_ID)
    }

    private const val DORMANT_NOTIFICATION_ID = 998
}

/** One inexact alarm, daily at the next local 09:00, for dormant-account alerts. */
object DormantScheduler {
    private const val REQUEST_CODE = 20_998

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQUEST_CODE, Intent(context, DormantReceiver::class.java), PI_FLAGS
    )

    private fun cancelAlarm(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.cancel(pendingIntent(context))
    }

    fun cancel(context: Context) {
        cancelAlarm(context)
        NotificationHelper.cancelDormant(context)
    }

    fun sync(context: Context) {
        if (LedgerRepository.isDemoActive()) {
            cancel(context)
            return
        }
        val prefs = Prefs(context)
        cancelAlarm(context)
        if (!prefs.dormantNotify || prefs.dormantDays <= 0) {
            NotificationHelper.cancelDormant(context)
            return
        }
        val trigger = nextDormantAlertAt(System.currentTimeMillis(), ZoneId.systemDefault())
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pendingIntent(context))
    }
}

class DormantReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (LedgerRepository.isDemoActive()) {
            DormantScheduler.cancel(context)
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = Prefs(context)
                val threshold = prefs.dormantDays
                if (!prefs.dormantNotify || threshold <= 0) {
                    DormantScheduler.cancel(context)
                    return@launch
                }
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now(zone).toEpochDay()
                if (prefs.dormantLastNotifiedDay != today && NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                    NotificationHelper.ensureChannel(context)
                    val channelEnabled = (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                        .getNotificationChannel("dormant_alerts")?.importance != NotificationManager.IMPORTANCE_NONE
                    if (channelEnabled) {
                        val dormant = LedgerRepository.active(context).accounts()
                            .filter { isDormant(it, System.currentTimeMillis(), threshold) }
                        val notified = prefs.dormantNotified
                        val fresh = dormant.filter { notified[it.id] != it.lastCheckIn }
                        if (fresh.isNotEmpty()) {
                            NotificationHelper.showDormant(context, fresh, threshold)
                            prefs.dormantNotified = notified + fresh.associate { it.id to it.lastCheckIn }
                            prefs.dormantLastNotifiedDay = today
                        }
                    }
                }
            } finally {
                DormantScheduler.sync(context)
                pending.finish()
            }
        }
    }
}

class ResetAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (id < 0 || LedgerRepository.isDemoActive()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val now = System.currentTimeMillis()
                val a = LedgerRepository.active(context).getAccount(id)
                if (a != null && a.active && a.notifyOn && a.resetAt <= now) {
                    val prefs = Prefs(context)
                    val deferredUntil = if (prefs.quietEnabled) {
                        alertTime(a.resetAt, prefs.quietStartMinutes, prefs.quietEndMinutes, ZoneId.systemDefault())
                    } else a.resetAt
                    if (deferredUntil <= now) NotificationHelper.show(context, a)
                    else ReminderScheduler.sync(context, a)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** The "Check in" button on the notification. */
class CheckInReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (id < 0 || LedgerRepository.isDemoActive()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = LedgerRepository.active(context)
                val current = repo.getAccount(id)
                val nowMs = System.currentTimeMillis()
                // An old "Ready" notification can outlive the state it announced (limit marked, already
                // checked in, switched to Not in use). Only an account that is in use and Ready checks in.
                if (current == null || !current.active || !current.isReady(nowMs)) {
                    NotificationManagerCompat.from(context).cancel(NotificationHelper.notifId(id))
                    NotificationHelper.refreshGroupSummary(context)
                    val why = when {
                        current == null -> "That account no longer exists"
                        !current.active -> "${current.name} is not in use"
                        current.isCooling(nowMs) -> "${current.name} is cooling, not ready"
                        else -> "${current.name} is already running"
                    }
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(context.applicationContext, why, android.widget.Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }
                val updated = run {
                    val prefs = Prefs(context)
                    val minutes = checkInMinutes(current, prefs.cycleMinutes, prefs.providerWindows)
                    repo.checkIn(id, null, nowMs, minutes, via = HistoryVia.NOTIFICATION)
                }
                if (updated != null) {
                    ReminderScheduler.sync(context, updated)
                    BookingScheduler.syncAll(context)
                }
                NotificationManagerCompat.from(context).cancel(NotificationHelper.notifId(id))
                NotificationHelper.refreshGroupSummary(context)
            } finally {
                pending.finish()
            }
        }
    }
}


/** Inexact one-shot reminders for booked Runway slots; no new exact-alarm permission is required. */
object BookingScheduler {
    private fun pending(context: Context, bookingId: Long): PendingIntent = PendingIntent.getBroadcast(
        context, 400_000 + bookingId.toInt(),
        Intent(context, BookingReceiver::class.java).putExtra(EXTRA_BOOKING_ID, bookingId), PI_FLAGS
    )

    private fun cancelAlarm(context: Context, bookingId: Long) {
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(context, bookingId))
    }

    fun cancel(context: Context, bookingId: Long) {
        cancelAlarm(context, bookingId)
        NotificationHelper.cancelBooking(context, bookingId)
    }

    fun cancelForThread(context: Context, threadId: Long) {
        LedgerRepository.active(context).bookingsAll().filter { it.threadId == threadId }.forEach { cancel(context, it.id) }
    }

    fun cancelForAccount(context: Context, accountId: Long) {
        LedgerRepository.active(context).bookingsAll().filter { it.accountId == accountId }.forEach { cancel(context, it.id) }
    }

    fun sync(context: Context, booking: SlotBooking) {
        cancelAlarm(context, booking.id)
        if (LedgerRepository.isDemoActive() || booking.done) {
            NotificationHelper.cancelBooking(context, booking.id)
            return
        }
        val repo = LedgerRepository.active(context)
        val account = repo.getAccount(booking.accountId)
        val thread = repo.threadsAll().firstOrNull { it.id == booking.threadId }
        if (account == null || thread == null || !account.active || !account.notifyOn || thread.status == ThreadStatus.DONE) {
            NotificationHelper.cancelBooking(context, booking.id)
            return
        }
        val prefs = Prefs(context)
        val now = System.currentTimeMillis()
        val trigger = if (prefs.quietEnabled) alertTime(
            booking.slotAt, prefs.quietStartMinutes, prefs.quietEndMinutes, ZoneId.systemDefault()
        ) else booking.slotAt
        if (trigger <= now) {
            if (prefs.quietEnabled && trigger > booking.slotAt) {
                // A quiet-hours deferral is still in the future.
                val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending(context, booking.id))
            } else if (booking.slotAt >= now - 60_000L && account.isReady(now)) {
                // Only announce a slot while the account really is ready (it may have been used or limited since).
                NotificationHelper.showBooking(context, booking, account, thread)
            }
            return
        }
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending(context, booking.id))
    }

    fun syncAll(context: Context) {
        if (LedgerRepository.isDemoActive()) return
        LedgerRepository.active(context).bookingsAll().forEach { sync(context, it) }
    }
}

class BookingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_BOOKING_ID, -1L)
        if (id <= 0L || LedgerRepository.isDemoActive()) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = LedgerRepository.active(context)
                val booking = repo.bookingsAll().firstOrNull { it.id == id } ?: return@launch
                if (booking.done) return@launch
                val account = repo.getAccount(booking.accountId) ?: return@launch
                val thread = repo.threadsAll().firstOrNull { it.id == booking.threadId } ?: return@launch
                if (!account.active || !account.notifyOn || thread.status == ThreadStatus.DONE) {
                    BookingScheduler.cancel(context, id)
                    return@launch
                }
                val prefs = Prefs(context)
                val now = System.currentTimeMillis()
                val deferred = if (prefs.quietEnabled) alertTime(
                    booking.slotAt, prefs.quietStartMinutes, prefs.quietEndMinutes, ZoneId.systemDefault()
                ) else booking.slotAt
                if (deferred > now) {
                    val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                    alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, deferred, PendingIntent.getBroadcast(
                        context, 400_000 + booking.id.toInt(),
                        Intent(context, BookingReceiver::class.java).putExtra(EXTRA_BOOKING_ID, booking.id), PI_FLAGS
                    ))
                } else if (account.isReady(now)) {
                    // The slot was booked for this account's reset. If it was checked in early, restarted or
                    // limited since, the account is not ready and the alert would be wrong, so none is shown.
                    NotificationHelper.showBooking(context, booking, account, thread)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/** Inexact renewal reminders for paid accounts; lead time is configurable and alarms are never exact. */
object RenewalScheduler {
    private fun pending(context: Context, accountId: Long): PendingIntent = PendingIntent.getBroadcast(
        context, 200_000 + accountId.toInt(), Intent(context, RenewalReceiver::class.java).putExtra(EXTRA_ID, accountId), PI_FLAGS
    )

    fun cancel(context: Context, accountId: Long) {
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(context, accountId))
        NotificationHelper.cancelRenewal(context, accountId)
    }

    fun sync(context: Context, account: Account) {
        if (LedgerRepository.isDemoActive()) { cancel(context, account.id); return }
        cancel(context, account.id)
        val lead = Prefs(context).renewalLeadDays
        val day = account.billingDay?.takeIf { it in 1..31 }
        if (account.plan != Plan.PAID || day == null || lead <= 0) {
            NotificationHelper.cancelRenewal(context, account.id)
            return
        }
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        var renewal = nextRenewal(day, today)
        var trigger = reminderTime(renewal, lead, zone)
        val now = System.currentTimeMillis()
        if (trigger <= now) {
            val nextMonth = renewal.plusMonths(1)
            renewal = renewalDate(day, nextMonth.year, nextMonth.monthValue)
            trigger = reminderTime(renewal, lead, zone)
        }
        if (trigger <= now) return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending(context, account.id))
    }
}

class RenewalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (id <= 0L) return
        if (LedgerRepository.isDemoActive()) { RenewalScheduler.cancel(context, id); return }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val account = LedgerRepository.active(context).getAccount(id)
                val lead = Prefs(context).renewalLeadDays
                val day = account?.billingDay?.takeIf { it in 1..31 }
                if (account != null && account.plan == Plan.PAID && day != null && lead > 0) {
                    val today = LocalDate.now(ZoneId.systemDefault())
                    val renewal = nextRenewal(day, today)
                    val remaining = daysUntil(renewal, today)
                    NotificationHelper.showRenewal(context, account, remaining)
                }
                account?.let { RenewalScheduler.sync(context, it) }
            } finally { pending.finish() }
        }
    }
}

class TestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == NotificationHelper.ACTION_DISMISS_TEST) {
            NotificationManagerCompat.from(context).cancel(NotificationHelper.TEST_NOTIFICATION_ID)
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { NotificationHelper.showTest(context) } finally { pending.finish() }
        }
    }
}

fun scheduleTestNotification(context: Context) {
    if (LedgerRepository.isDemoActive()) return
    val pi = PendingIntent.getBroadcast(context, 900_001, Intent(context, TestAlarmReceiver::class.java), PI_FLAGS)
    val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 5_000L, pi)
}

/** Alarms are cleared on reboot, so re-arm every future reset time. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED") || LedgerRepository.isDemoActive()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                LedgerRepository.active(context).accounts().forEach {
                    ReminderScheduler.sync(context, it)
                    RenewalScheduler.sync(context, it)
                }
                // After a reboot: resets that passed while the phone was off never rang. Post each one once
                // (resets of the last 24 hours that were never alerted, and not held back by quiet hours).
                if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
                    val now = System.currentTimeMillis()
                    val prefs = Prefs(context)
                    val repo = LedgerRepository.active(context)
                    val all = repo.accounts()
                    val alerted = prefs.readyAlerted
                    all.filter { a ->
                        a.active && a.notifyOn && a.resetAt > 0L && a.isReady(now) &&
                            now - a.resetAt <= 24L * HOUR_MS && alerted[a.id] != a.resetAt &&
                            (!prefs.quietEnabled ||
                                alertTime(a.resetAt, prefs.quietStartMinutes, prefs.quietEndMinutes, ZoneId.systemDefault()) <= now)
                    }.forEach { NotificationHelper.show(context, it) }
                    val ids = all.map { it.id }.toSet()
                    prefs.readyAlerted = prefs.readyAlerted.filterKeys { it in ids }
                }
                DormantScheduler.sync(context)
                BookingScheduler.syncAll(context)
                AutoBackupScheduler.scheduleNext(context)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Notifications returned to the user after a successful external automation request. */
object AutomationFeedback {
    private const val CHANNEL = "automation_feedback"
    private const val SUCCESS_BASE = 300_000
    private const val NO_READY_ID = 399_999

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Automation feedback", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun success(context: Context, account: Account, actionLabel: String) {
        if (LedgerRepository.isDemoActive()) return
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, account.id.toInt() + 60_000,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN, account.id)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PI_FLAGS
        )
        val title = "Checked in: ${account.name}"
        val details = listOf(account.email.takeIf { it.isNotBlank() }, actionLabel, "Use this account in your AI provider app.").filterNotNull().joinToString(" · ")
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_kyrox)
            .setColor(PRISM_ACCENT)
            .setContentTitle(title)
            .setContentText(details)
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setGroup(READY_GROUP).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .build()
        NotificationManagerCompat.from(context).notify(SUCCESS_BASE + account.id.toInt(), n)
        NotificationHelper.refreshGroupSummary(context)
    }

    fun noReadyAccounts(context: Context) {
        if (LedgerRepository.isDemoActive()) return
        ensureChannel(context)
        val open = PendingIntent.getActivity(context, NO_READY_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PI_FLAGS)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_kyrox)
            .setColor(PRISM_ACCENT)
            .setContentTitle("No accounts available")
            .setContentText("All active accounts are currently in cooldown.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setGroup(READY_GROUP).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .build()
        NotificationManagerCompat.from(context).notify(NO_READY_ID, n)
        NotificationHelper.refreshGroupSummary(context)
    }

    fun failure(context: Context, title: String, text: String) {
        if (LedgerRepository.isDemoActive()) return
        ensureChannel(context)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_kyrox).setContentTitle(title).setContentText(text)
            .setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setGroup(READY_GROUP).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .build()
        NotificationManagerCompat.from(context).notify(NO_READY_ID - 1, n)
        NotificationHelper.refreshGroupSummary(context)
    }
}

const val ACTION_AUTOMATION_CHECK_IN = "com.kyrox.ledger.action.CHECK_IN"
const val ACTION_AUTOMATION_USE_NEXT = "com.kyrox.ledger.action.USE_NEXT"
const val EXTRA_HOOK_TOKEN = "token"
const val EXTRA_AUTOMATION_ACCOUNT_ID = "account_id"
const val EXTRA_AUTOMATION_EMAIL = "email"
/** Optional with email: narrows the match when the same email is used on several providers (e.g. "CHATGPT"). */
const val EXTRA_AUTOMATION_PROVIDER = "provider"

/** External automation. All invalid credentials/settings fail silently to avoid leaking status. */
class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (LedgerRepository.isDemoActive()) return
        val prefs = Prefs(context)
        if (!prefs.hookEnabled) return
        val given = runCatching { intent.getStringExtra(EXTRA_HOOK_TOKEN) }.getOrNull()
        if (!tokenMatches(prefs.hookToken, given)) return
        val action = intent.action ?: return
        if (action != ACTION_AUTOMATION_CHECK_IN && action != ACTION_AUTOMATION_USE_NEXT) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (LedgerRepository.isDemoActive() || !prefs.hookEnabled || !tokenMatches(prefs.hookToken, given)) return@launch
                val repo = LedgerRepository.active(context)
                val accounts = repo.accounts()
                val now = System.currentTimeMillis()
                val target = when (action) {
                    ACTION_AUTOMATION_CHECK_IN -> resolveTarget(
                        accounts,
                        if (intent.hasExtra(EXTRA_AUTOMATION_ACCOUNT_ID)) runCatching { intent.getLongExtra(EXTRA_AUTOMATION_ACCOUNT_ID, -1L) }.getOrNull()?.takeIf { it > 0L } else null,
                        runCatching { intent.getStringExtra(EXTRA_AUTOMATION_EMAIL) }.getOrNull(),
                        providerFromExtra(runCatching { intent.getStringExtra(EXTRA_AUTOMATION_PROVIDER) }.getOrNull()),
                        intent.hasExtra(EXTRA_AUTOMATION_PROVIDER)
                    )?.takeIf { it.active }
                    else -> pickNext(accounts, now, repo.pickEvents(), windowMinutesFor = { account -> windowFor(account, prefs.cycleMinutes, prefs.providerWindows) })?.account
                }
                if (action == ACTION_AUTOMATION_USE_NEXT && target == null) {
                    AutomationFeedback.noReadyAccounts(context)
                    return@launch
                }
                if (target == null) {
                    AutomationFeedback.failure(context, "Check-in not completed", "The requested account was not found, is inactive, or the email matches several providers (add a provider extra or use the account id).")
                    return@launch
                }
                if (!target.isReady(now)) {
                    AutomationFeedback.failure(context, "Check-in not completed", "${target.name} is not ready (running or cooling). Nothing was changed.")
                    return@launch
                }
                val updated = repo.checkIn(
                    target.id, null, now, checkInMinutes(target, prefs.cycleMinutes, prefs.providerWindows),
                    if (action == ACTION_AUTOMATION_USE_NEXT) PickKind.UP_NEXT else PickKind.MANUAL,
                    HistoryVia.AUTOMATION
                )
                if (updated == null) {
                    AutomationFeedback.failure(context, "Check-in not completed", "The account could not be updated. Open Kyrox Ledger and try again.")
                    return@launch
                }
                ReminderScheduler.sync(context, updated)
                BookingScheduler.syncAll(context)
                NotificationManagerCompat.from(context).cancel(NotificationHelper.notifId(updated.id))
                AutomationFeedback.success(context, updated, if (action == ACTION_AUTOMATION_USE_NEXT) "Use Next" else "Specific-account check-in")
            } catch (_: Exception) {
                // Do not expose exception contents (they may contain input values); only a generic feedback alert.
                AutomationFeedback.failure(context, "Automation failed", "Kyrox Ledger could not complete the check-in. Open the app to retry.")
            } finally {
                pending.finish()
            }
        }
    }
}
