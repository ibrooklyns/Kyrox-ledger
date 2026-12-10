package com.kyrox.ledger

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Launcher long-press shortcuts (res/xml/shortcuts.xml) open MainActivity with one of these actions. */
const val ACTION_SHORTCUT_CHECK_IN_NEXT = "com.kyrox.ledger.action.SHORTCUT_CHECK_IN_NEXT"
const val ACTION_SHORTCUT_OPEN_PROMPTS = "com.kyrox.ledger.action.SHORTCUT_OPEN_PROMPTS"

/** What the Quick Settings tile does without opening the app. */
object QuickActions {
    sealed interface Outcome {
        data class Done(val account: Account) : Outcome
        data object NoneReady : Outcome
        data object NeedsApp : Outcome
        data object Failed : Outcome
    }

    /** App lock and the demo ledger always go through the app, so nothing is read or changed behind them. */
    fun needsApp(context: Context): Boolean =
        LedgerRepository.isDemoActive() || Prefs(context).appLockEnabled

    /** The account "Up next" would pick right now, or null. Blocking: call off the main thread. */
    fun peekNext(context: Context): Account? {
        if (needsApp(context)) return null
        val prefs = Prefs(context)
        val repo = LedgerRepository.active(context)
        return pickNext(
            repo.accounts(), System.currentTimeMillis(), repo.pickEvents(),
            windowMinutesFor = { windowFor(it, prefs.cycleMinutes, prefs.providerWindows) }
        )?.account
    }

    /** Checks in the Up next pick with no task (a blank task keeps the current one). Blocking. */
    fun checkInNext(context: Context): Outcome {
        if (needsApp(context)) return Outcome.NeedsApp
        return try {
            val prefs = Prefs(context)
            val repo = LedgerRepository.active(context)
            val now = System.currentTimeMillis()
            val target = pickNext(
                repo.accounts(), now, repo.pickEvents(),
                windowMinutesFor = { windowFor(it, prefs.cycleMinutes, prefs.providerWindows) }
            )?.account ?: return Outcome.NoneReady
            val updated = repo.checkIn(
                target.id, null, now, checkInMinutes(target, prefs.cycleMinutes, prefs.providerWindows), PickKind.UP_NEXT
            ) ?: return Outcome.Failed
            ReminderScheduler.sync(context, updated)
            BookingScheduler.syncAll(context)
            NotificationManagerCompat.from(context).cancel(NotificationHelper.notifId(updated.id))
            Outcome.Done(updated)
        } catch (_: Exception) {
            Outcome.Failed
        }
    }
}

/** Quick Settings tile: tap to check in the Up next pick. The subtitle names it while one is ready. */
class CheckInNextTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun refresh() {
        scope.launch {
            val next = withContext(Dispatchers.IO) { runCatching { QuickActions.peekNext(applicationContext) }.getOrNull() }
            val tile = qsTile ?: return@launch
            val appOnly = QuickActions.needsApp(applicationContext)
            tile.label = getString(R.string.tile_check_in_label)
            tile.state = if (next != null || appOnly) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            // The account name stays off the tile when the app is locked or in demo mode.
            if (Build.VERSION.SDK_INT >= 29) tile.subtitle = if (appOnly) null else next?.name ?: "None ready"
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (QuickActions.needsApp(applicationContext)) {
            openApp()
            return
        }
        unlockAndRun {
            scope.launch {
                val result = withContext(Dispatchers.IO) { QuickActions.checkInNext(applicationContext) }
                val message = when (result) {
                    is QuickActions.Outcome.Done -> "Checked in · ${result.account.name}"
                    QuickActions.Outcome.NoneReady -> "No account is ready right now"
                    QuickActions.Outcome.Failed -> "Check-in not completed. Open Kyrox Ledger and try again."
                    QuickActions.Outcome.NeedsApp -> null
                }
                if (result is QuickActions.Outcome.NeedsApp) openApp()
                message?.let { Toast.makeText(applicationContext, it, Toast.LENGTH_SHORT).show() }
                refresh()
            }
        }
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
