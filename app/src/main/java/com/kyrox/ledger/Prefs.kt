package com.kyrox.ledger

import android.content.Context
import android.util.Base64
import java.security.SecureRandom

class Prefs(context: Context) {
    companion object {
        val RENEWAL_LEAD_CHOICES = listOf(0, 1, 2, 3, 5, 7)
        val DORMANT_CHOICES = listOf(0, 14, 30, 60, 90)
        /** [CardPart.LOGO]'s bit, added after the first release of the toggles. */
        const val LOGO_BIT = 32
        /** [CardPart.RATING]'s bit, added with the power tab: saved masks from before it keep the tab on. */
        const val RATING_BIT = 64

        // Up next swipe state for the current demo session only. It lives in memory (never saved), so
        // every new demo starts with no skipped accounts and the first-swipe warning unseen, and the
        // real account's own state is never touched by the demo.
        @Volatile private var demoSkipNoticeShown = false
        @Volatile private var demoRecentSearches: List<String> = emptyList()

        /** Called whenever demo mode is entered or left. */
        fun resetDemoSwipeState() {
            demoSkipNoticeShown = false
            demoRecentSearches = emptyList()
        }
    }
    private val sp = context.applicationContext
        .getSharedPreferences("ledger_settings", Context.MODE_PRIVATE)

    /** True once the user has passed the welcome / sign-in page (signed in or chose to continue without an account). */
    var welcomeDone: Boolean
        get() = sp.getBoolean("welcome_done", false)
        set(value) { sp.edit().putBoolean("welcome_done", value).apply() }

    /** Signed-in Google account (empty when the user continued without one). */
    var googleEmail: String
        get() = sp.getString("google_email", "") ?: ""
        set(value) { sp.edit().putString("google_email", value).apply() }

    var googleName: String
        get() = sp.getString("google_name", "") ?: ""
        set(value) { sp.edit().putString("google_name", value).apply() }

    var theme: ThemeMode
        get() = when (val raw = sp.getString("theme", null)) {
            null -> ThemeMode.AUTO                      // fresh install: follow the phone
            "GLASS", "AMOLED" -> ThemeMode.DARK         // removed glass theme / the old "Amoled" mode: same look as Dark
            else -> runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.AUTO)
        }
        set(value) { sp.edit().putString("theme", value.name).apply() }

    var sort: SortMode
        get() = runCatching { SortMode.valueOf(sp.getString("sort", null) ?: "DEFAULT") }
            .getOrDefault(SortMode.DEFAULT)
        set(value) { sp.edit().putString("sort", value.name).apply() }

    /** Group pill rail: saved order, hidden pills and pinned pills (group names). */
    var groupPillOrder: List<String>
        get() = readNames("group_pill_order")
        set(value) = writeNames("group_pill_order", value)

    var hiddenGroupPills: List<String>
        get() = readNames("group_pills_hidden")
        set(value) = writeNames("group_pills_hidden", value)

    var pinnedGroupPills: List<String>
        get() = readNames("group_pills_pinned")
        set(value) = writeNames("group_pills_pinned", value)

    private fun readNames(key: String): List<String> =
        (sp.getString(key, "") ?: "").split('\n').filter { it.isNotBlank() }

    private fun writeNames(key: String, value: List<String>) {
        sp.edit().putString(key, value.joinToString("\n")).apply()
    }

    /** Ledger search: the last few searches, newest first (never saved in demo mode). */
    var recentSearches: List<String>
        get() = if (LedgerRepository.isDemoActive()) demoRecentSearches
        else (sp.getString("recent_searches", "") ?: "").split('\n').filter { it.isNotBlank() }
        set(value) {
            if (LedgerRepository.isDemoActive()) demoRecentSearches = value
            else sp.edit().putString("recent_searches", value.joinToString("\n")).apply()
        }

    fun addRecentSearch(query: String) {
        val q = query.trim().replace(Regex("\\s+"), " ")
        if (q.isEmpty()) return
        recentSearches = (listOf(q) + recentSearches.filterNot { it.equals(q, ignoreCase = true) }).take(5)
    }

    /** True once the one-time "swiped to the back of the queue" notice has been shown. */
    var skipNoticeShown: Boolean
        get() = if (LedgerRepository.isDemoActive()) demoSkipNoticeShown else sp.getBoolean("skip_notice_shown", false)
        set(value) {
            if (LedgerRepository.isDemoActive()) demoSkipNoticeShown = value
            else sp.edit().putBoolean("skip_notice_shown", value).apply()
        }

    /** Show the Up next suggestion card at the top of the Accounts list. On by default. */
    var showUpNext: Boolean
        get() = sp.getBoolean("show_up_next", true)
        set(value) { sp.edit().putBoolean("show_up_next", value).apply() }

    /** Soft "No task yet" strip on checked-in cards without a task, plus a dot on the Accounts tab. On by default. */
    var noTaskStrip: Boolean
        get() = sp.getBoolean("no_task_strip", true)
        set(value) { sp.edit().putBoolean("no_task_strip", value).apply() }

    /** Slide the nav bar away while scrolling down, bring it back on scroll up. Off by default. */
    var navAutoHide: Boolean
        get() = sp.getBoolean("nav_auto_hide", false)
        set(value) { sp.edit().putBoolean("nav_auto_hide", value).apply() }

    /** The Prompt Board sort. Stored by name; survives restarts and app updates (plain SharedPreferences). */
    var promptSort: PromptSort
        get() = promptSortFromName(sp.getString("prompt_sort", null))
        set(value) { sp.edit().putString("prompt_sort", value.name).apply() }

    /** Prompt writer button: which screen edge it sits on, and how far down (0 = top limit, 1 = bottom limit). */
    var writerFabRight: Boolean
        get() = sp.getBoolean("writer_fab_right", true)
        set(value) { sp.edit().putBoolean("writer_fab_right", value).apply() }

    var writerFabY: Float
        get() = sp.getFloat("writer_fab_y", 0.62f).coerceIn(0f, 1f)
        set(value) { sp.edit().putFloat("writer_fab_y", value.coerceIn(0f, 1f)).apply() }

    /** "Don't show again" on the Prompt packs banner of the Prompt Board. */
    var packBannerHidden: Boolean
        get() = sp.getBoolean("pack_banner_hidden", false)
        set(value) { sp.edit().putBoolean("pack_banner_hidden", value).apply() }

    var groupSort: GroupSort
        get() = runCatching { GroupSort.valueOf(sp.getString("group_sort", null) ?: "MANUAL") }
            .getOrDefault(GroupSort.MANUAL)
        set(value) { sp.edit().putString("group_sort", value.name).apply() }

    /**
     * Length of one usage window in minutes (10-minute steps, 10..720); a check-in schedules the next
     * reset this many minutes ahead. Falls back to the legacy hour-based "cycle_hours" value (default 5h)
     * until the user changes it, so existing installs keep their window length.
     */
    var cycleMinutes: Int
        get() = snapWindowMinutes(
            if (sp.contains("cycle_minutes")) sp.getInt("cycle_minutes", DEFAULT_WINDOW_MINUTES)
            else sp.getInt("cycle_hours", DEFAULT_WINDOW_MINUTES / 60) * 60
        )
        set(value) { sp.edit().putInt("cycle_minutes", snapWindowMinutes(value)).apply() }

    /** Per-service window lengths that differ from [cycleMinutes]. */
    var providerWindows: Map<Provider, Int>
        get() = ProviderWindows.parse(sp.getString("provider_windows", "") ?: "")
        set(value) { sp.edit().putString("provider_windows", ProviderWindows.serialize(value)).apply() }

    /** Shared text can be captured as a checkpoint. Enabled by default. */
    var saveSharedText: Boolean
        get() = sp.getBoolean("relay_save_shared_text", true)
        set(value) { sp.edit().putBoolean("relay_save_shared_text", value).apply() }

    var relayLength: RelayLength
        get() = runCatching { RelayLength.valueOf(sp.getString("relay_prompt_length", "FULL") ?: "FULL") }
            .getOrDefault(RelayLength.FULL)
        set(value) { sp.edit().putString("relay_prompt_length", value.name).apply() }

    /** Optional token-protected automation hook. Disabled on fresh installs. */
    var hookEnabled: Boolean
        get() = sp.getBoolean("hook_enabled", false)
        set(value) {
            if (value && hookToken.isBlank()) hookToken = generateHookToken()
            sp.edit().putBoolean("hook_enabled", value).apply()
        }
    var hookToken: String
        get() = sp.getString("hook_token", "") ?: ""
        set(value) { sp.edit().putString("hook_token", value).apply() }
    fun newHookToken(): String {
        val token = generateHookToken()
        hookToken = token
        return token
    }
    private fun generateHookToken(): String {
        val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    /** Optional global quiet period for reset alerts. Times are minutes after midnight. */
    var quietEnabled: Boolean
        get() = sp.getBoolean("quiet_enabled", false)
        set(value) { sp.edit().putBoolean("quiet_enabled", value).apply() }

    var quietStartMinutes: Int
        get() = sp.getInt("quiet_start_minutes", 1320).coerceIn(0, 1439)
        set(value) { sp.edit().putInt("quiet_start_minutes", value.coerceIn(0, 1439)).apply() }

    var quietEndMinutes: Int
        get() = sp.getInt("quiet_end_minutes", 420).coerceIn(0, 1439)
        set(value) { sp.edit().putInt("quiet_end_minutes", value.coerceIn(0, 1439)).apply() }

    /** Idle-day threshold for dormant badges; zero disables the feature. */
    var dormantDays: Int
        get() = sp.getInt("dormant_days", 30).let { raw ->
            if (raw in DORMANT_CHOICES) raw else DORMANT_CHOICES.minByOrNull { kotlin.math.abs(it.toLong() - raw.toLong()) } ?: 30
        }
        set(value) {
            val safe = if (value in DORMANT_CHOICES) value else DORMANT_CHOICES.minByOrNull { kotlin.math.abs(it.toLong() - value.toLong()) } ?: 30
            sp.edit().putInt("dormant_days", safe).apply()
        }

    /** Optional daily 09:00 dormant-account notification. */
    var dormantNotify: Boolean
        get() = sp.getBoolean("dormant_notify", false)
        set(value) { sp.edit().putBoolean("dormant_notify", value).apply() }

    /** Account ID -> reset time for which an "Account ready" alert was already posted. */
    var readyAlerted: Map<Long, Long>
        get() {
            val out = LinkedHashMap<Long, Long>()
            (sp.getString("ready_alerted", "") ?: "").lines().forEach { line ->
                val i = line.indexOf('=')
                if (i <= 0) return@forEach
                val id = line.substring(0, i).toLongOrNull() ?: return@forEach
                val at = line.substring(i + 1).toLongOrNull() ?: return@forEach
                out[id] = at
            }
            return out
        }
        set(value) {
            sp.edit().putString("ready_alerted", value.entries.sortedBy { it.key }
                .joinToString("\n") { "${it.key}=${it.value}" }).apply()
        }

    /** Account ID -> lastCheckIn timestamp for which a dormant alert was already sent. */
    var dormantNotified: Map<Long, Long>
        get() {
            val out = LinkedHashMap<Long, Long>()
            (sp.getString("dormant_notified", "") ?: "").lines().forEach { line ->
                val i = line.indexOf('=')
                if (i <= 0) return@forEach
                val id = line.substring(0, i).toLongOrNull() ?: return@forEach
                val checkIn = line.substring(i + 1).toLongOrNull() ?: return@forEach
                out[id] = checkIn
            }
            return out
        }
        set(value) {
            sp.edit().putString("dormant_notified", value.entries.sortedBy { it.key }
                .joinToString("\n") { "${it.key}=${it.value}" }).apply()
        }

    /** Epoch day of the last dormant notification; prevents duplicate posting on repeated alarm delivery. */
    var dormantLastNotifiedDay: Long
        get() = sp.getLong("dormant_last_notified_day", -1L)
        set(value) { sp.edit().putLong("dormant_last_notified_day", value).apply() }

    /** Per-thread ready notification reminder opt-in; default off. Stored as a stable sorted ID list. */
    fun threadReminderEnabled(threadId: Long): Boolean = threadId in threadReminderIds

    var threadReminderIds: Set<Long>
        get() = (sp.getString("thread_reminder_ids", "") ?: "").lines().mapNotNull { it.toLongOrNull() }.toSet()
        set(value) { sp.edit().putString("thread_reminder_ids", value.sorted().joinToString("\n")).apply() }

    fun setThreadReminder(threadId: Long, enabled: Boolean) {
        threadReminderIds = if (enabled) threadReminderIds + threadId else threadReminderIds - threadId
    }

    var fontScale: Float
        get() = sp.getFloat("font_scale", 1f).coerceIn(0.85f, 1.3f)
        set(value) { sp.edit().putFloat("font_scale", value.coerceIn(0.85f, 1.3f)).apply() }

    /** Lead time for subscription renewal alerts; zero disables reminders. */
    var renewalLeadDays: Int
        get() = sp.getInt("renewal_lead_days", 2).let { if (it in RENEWAL_LEAD_CHOICES) it else RENEWAL_LEAD_CHOICES.minByOrNull { v -> kotlin.math.abs(v - it) } ?: 2 }
        set(value) { sp.edit().putInt("renewal_lead_days", if (value in RENEWAL_LEAD_CHOICES) value else 2).apply() }

    /** Nav bar accent (soft tint on the nav bar). */
    var accent: AccentPick
        get() = readPick("accent", "accent_custom")
        set(value) = writePick("accent", "accent_custom", value)

    /** Theme-contents accent (nav bar icons/titles, group names, account names). */
    var contentAccent: AccentPick
        get() = readPick("content_accent", "content_accent_custom")
        set(value) = writePick("content_accent", "content_accent_custom", value)

    /** Dark themes: pure black instead of the dark grey. */
    var trueBlack: Boolean
        get() = sp.getBoolean("true_black", false)
        set(value) { sp.edit().putBoolean("true_black", value).apply() }

    /**
     * Whether the content accent is picked on its own. Until the user flips the switch it is derived:
     * on only when the two picks already differ, so an existing split setup keeps working.
     */
    var separateContent: Boolean
        get() = if (sp.contains("separate_content")) sp.getBoolean("separate_content", false)
        else contentAccent != accent
        set(value) { sp.edit().putBoolean("separate_content", value).apply() }

    private fun readPick(indexKey: String, customKey: String) = AccentPick(
        sp.getInt(indexKey, 0).coerceIn(0, ACCENT_CUSTOM),
        sp.getInt(customKey, DEFAULT_CUSTOM_ACCENT)
    )

    private fun writePick(indexKey: String, customKey: String, v: AccentPick) {
        sp.edit().putInt(indexKey, v.index.coerceIn(0, ACCENT_CUSTOM)).putInt(customKey, v.custom).apply()
    }

    init {
        // Accent migration (runs once): the accent used to be a plain app-wide colour; it now tints
        // panels, so any colour a user had applied goes back to Auto. Fresh installs just record
        // the schema and keep Auto (the app default, visually untouched).
        if (sp.getInt("accent_schema", 0) < 2) {
            sp.edit().putInt("accent", 0).putInt("accent_schema", 2).apply()
        }
    }

    var transparency: Float
        get() = sp.getFloat("transparency", 0.5f).coerceIn(0f, 1f)
        set(value) { sp.edit().putFloat("transparency", value.coerceIn(0f, 1f)).apply() }

    /** Faint white tint on glass panels in dark themes (default on). */
    var glassTint: Boolean
        get() = sp.getBoolean("glass_tint", true)
        set(value) { sp.edit().putBoolean("glass_tint", value).apply() }

    /** Power save mode: no blur, no animation, no other battery-hungry effect. Off by default. */
    var powerSave: Boolean
        get() = sp.getBoolean("power_save", false)
        set(value) { sp.edit().putBoolean("power_save", value).apply() }

    var haptics: Boolean
        get() = sp.getBoolean("haptics", true)
        set(value) { sp.edit().putBoolean("haptics", value).apply() }

    /** When the last backup was written successfully (ms); 0 = never. */
    var lastBackupAt: Long
        get() = sp.getLong("last_backup_at", 0L)
        set(value) { sp.edit().putLong("last_backup_at", value).apply() }

    /** When the last Google Drive backup was uploaded (ms); 0 = never. */
    var lastDriveBackupAt: Long
        get() = sp.getLong("last_drive_backup_at", 0L)
        set(value) { sp.edit().putLong("last_drive_backup_at", value).apply() }

    /** Automatic local backup cadence. OFF preserves the original manual-only behaviour. */
    var autoBackupFrequency: String
        get() = sp.getString("auto_backup_frequency", "OFF") ?: "OFF"
        set(value) {
            val safe = value.takeIf { it in setOf("OFF", "DAILY", "WEEKLY", "MONTHLY") } ?: "OFF"
            sp.edit().putString("auto_backup_frequency", safe).apply()
        }

    /** Keystore-wrapped password used only by scheduled local backups. */
    var autoBackupPassword: String
        get() = sp.getString("auto_backup_password", "") ?: ""
        set(value) { sp.edit().putString("auto_backup_password", value).apply() }

    /** Include Projects in CSV exports and encrypted manual/automatic backups. Default is on. */
    var includeProjects: Boolean
        get() = sp.getBoolean("include_projects", true)
        set(value) { sp.edit().putBoolean("include_projects", value).apply() }

    /** Export accounts with last activity and the reset time as it was at export. */
    var exportExtras: Boolean
        get() = sp.getBoolean("export_extras", true)
        set(value) { sp.edit().putBoolean("export_extras", value).apply() }

    /**
     * LogoKit API key. Empty by default and never pre-filled: with no key the app shows letter badges
     * and makes no network request. Kept in the app's private storage (backups are off, and the key is
     * never written into CSV exports or ledger backups).
     */
    var logoKitToken: String
        get() = sp.getString("logokit_token", "") ?: ""
        set(value) { sp.edit().putString("logokit_token", value.trim()).apply() }

    /** Master switch for remote logos; off = badges only, even with a key saved. */
    var logoKitEnabled: Boolean
        get() = sp.getBoolean("logokit_enabled", true)
        set(value) { sp.edit().putBoolean("logokit_enabled", value).apply() }

    /** Logo.dev publishable key (pk_...). Same rules as the LogoKit key: empty by default, never pre-filled. */
    var logoDevToken: String
        get() = sp.getString("logodev_token", "") ?: ""
        set(value) { sp.edit().putString("logodev_token", value.trim()).apply() }

    /** Provider names whose block of cards is folded on the Accounts tab. */
    var collapsedProviders: Set<String>
        get() = sp.getStringSet("collapsed_providers", emptySet())?.toSet() ?: emptySet()
        set(value) { sp.edit().putStringSet("collapsed_providers", value.toSet()).apply() }

    /**
     * True once the sort order is settled: the person picked one themselves, the app already holds
     * accounts, or the first account switched it to My order. After that nothing changes it by itself.
     */
    var sortChosen: Boolean
        get() = sp.getBoolean("sort_chosen", false)
        set(value) { sp.edit().putBoolean("sort_chosen", value).apply() }

    /**
     * Which of the flat list's stacks ("available", "waiting") are folded. Each stack folds on its own.
     * An older install that had the single "folded" switch on starts with both stacks folded.
     */
    var flatFoldedKinds: Set<String>
        get() = if (sp.contains("flat_folded_kinds")) {
            sp.getStringSet("flat_folded_kinds", emptySet())?.toSet() ?: emptySet()
        } else if (sp.getBoolean("flat_folded", false)) {
            setOf("available", "waiting")
        } else emptySet()
        set(value) { sp.edit().putStringSet("flat_folded_kinds", value.toSet()).apply() }

    /** Which remote logo provider is used: "logokit" or "logodev". */
    /** The "Getting crowded?" tip on the Accounts tab was closed with its X; it stays gone. */
    var groupTipDismissed: Boolean
        get() = sp.getBoolean("group_tip_dismissed", false)
        set(value) { sp.edit().putBoolean("group_tip_dismissed", value).apply() }

    /** Card-content switches for every group without its own choice (bitmask, see [CardToggles]). */
    var globalToggles: Int
        get() {
            val raw = sp.getInt("card_toggles_global", CardToggles.ALL)
            // Saved before the logo switch existed: keep the logo on, like everything else was.
            val withLogo = if (sp.getBoolean("card_toggles_global_logo", false)) raw else raw or LOGO_BIT
            // Saved before the power tab existed: show it, like everything else was.
            val m = if (sp.getBoolean("card_toggles_global_rating", false)) withLogo else withLogo or RATING_BIT
            return m and CardToggles.ALL
        }
        set(value) {
            sp.edit().putInt("card_toggles_global", value and CardToggles.ALL)
                .putBoolean("card_toggles_global_logo", true)
                .putBoolean("card_toggles_global_rating", true).apply()
        }

    /** Per-group card-content switches, one "mask<TAB>group name (lower case)" per line. */
    var groupToggles: Map<String, Int>
        get() {
            val migrated = sp.getBoolean("card_toggles_groups_logo", false)
            val ratingMigrated = sp.getBoolean("card_toggles_groups_rating", false)
            val out = LinkedHashMap<String, Int>()
            (sp.getString("card_toggles_groups", "") ?: "").lines().forEach { line ->
                val i = line.indexOf('\t')
                if (i <= 0) return@forEach
                val mask = line.substring(0, i).toIntOrNull() ?: return@forEach
                val name = line.substring(i + 1)
                if (name.isNotBlank()) {
                    val withLogo = if (migrated) mask else mask or LOGO_BIT
                    out[name] = (if (ratingMigrated) withLogo else withLogo or RATING_BIT) and CardToggles.ALL
                }
            }
            return out
        }
        set(value) {
            sp.edit().putString(
                "card_toggles_groups",
                value.entries.joinToString("\n") { "${it.value}\t${it.key}" }
            ).putBoolean("card_toggles_groups_logo", true)
             .putBoolean("card_toggles_groups_rating", true).apply()
        }

    /** Legacy demo preferences are removed because demo sessions never persist across launches. */
    fun clearDemoKeepOnRestart() {
        sp.edit().remove("demo_keep_on_restart").apply()
    }

    /** Demo-mode marker is cleared at startup and toggled only during the current session. */
    var demoMode: Boolean
        get() = sp.getBoolean("demo_mode", false)
        set(value) { sp.edit().putBoolean("demo_mode", value).apply() }

    /** App lock: unlock with the phone's own screen lock (see AppLock.kt). */
    var appLockEnabled: Boolean
        get() = sp.getBoolean("app_lock", false)
        set(value) { sp.edit().putBoolean("app_lock", value).apply() }

    /** How long the app may stay in the background before it locks again; 0 = every time it is left. */
    var appLockDelayMs: Long
        get() = sp.getLong("app_lock_delay_ms", 60_000L)
        set(value) { sp.edit().putLong("app_lock_delay_ms", value).apply() }

    /** Blank the app's preview in the recent-apps list while the lock is on. */
    var appLockHideRecents: Boolean
        get() = sp.getBoolean("app_lock_hide_recents", true)
        set(value) { sp.edit().putBoolean("app_lock_hide_recents", value).apply() }

    /** Hidden developer options, switched on by tapping the app name in Settings > About 7 times. */
    var devMode: Boolean
        get() = sp.getBoolean("dev_mode", false)
        set(value) { sp.edit().putBoolean("dev_mode", value).apply() }

    /** Developer switch: entering demo mode shows the (fake) login page first. Off = straight into demo. */
    var demoLoginPage: Boolean
        get() = sp.getBoolean("demo_login_page", false)
        set(value) { sp.edit().putBoolean("demo_login_page", value).apply() }

    /** Developer switch: entering demo mode starts with no data (no accounts, groups or history) instead of the sample set. */
    var demoEmpty: Boolean
        get() = sp.getBoolean("demo_empty", false)
        set(value) { sp.edit().putBoolean("demo_empty", value).apply() }

    var logoSource: String
        get() = sp.getString("logo_source", "logokit") ?: "logokit"
        set(value) { sp.edit().putString("logo_source", value).apply() }

    /** Services forced to use their embedded logo instead of the remote one (comma separated names). */
    var logoEmbedded: String
        get() = sp.getString("logo_embedded", "") ?: ""
        set(value) { sp.edit().putString("logo_embedded", value).apply() }

    /** Per-service domain overrides, one "PROVIDER_NAME=domain" per line (see LogoDomains). */
    var logoDomains: String
        get() = sp.getString("logokit_domains", "") ?: ""
        set(value) { sp.edit().putString("logokit_domains", value).apply() }

    /** The accepted Pro license key ("" = free). Re-checked on every launch. */
    var proLicense: String
        get() = sp.getString("pro_license", "") ?: ""
        set(value) { sp.edit().putString("pro_license", value).apply() }
}
