package com.kyrox.ledger

import java.io.File

import android.app.Application
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx: Application = app
    private val repo: LedgerRepository get() = LedgerRepository.active(ctx)
    private val prefs = Prefs(app)
    private val repoMutex = Mutex()
    // TaskFields autosaves while the user types. Keep the original value until the
    // editor is explicitly finished, then write one activity event for the whole edit.
    private data class PendingTaskEditLog(
        val originalTitle: String,
        val originalDetails: String
    )
    private val pendingTaskEditLogs = mutableMapOf<Long, PendingTaskEditLog>()

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    // Demo is session-only; any leftover state is cleared on launch.
    private val _demoMode = MutableStateFlow(false)
    val demoMode: StateFlow<Boolean> = _demoMode.asStateFlow()
    // Full-screen splash shown only during explicit switching.
    private val _demoSplash = MutableStateFlow<DemoSplashState?>(null)
    val demoSplash: StateFlow<DemoSplashState?> = _demoSplash.asStateFlow()
    val accounts: StateFlow<List<Account>> = _accounts

    // The "Group order" setting was removed from the Sort sheet: groups always keep your own order.
    private val _groupSort = MutableStateFlow(GroupSort.MANUAL.also { prefs.groupSort = it })
    val groupSort: StateFlow<GroupSort> = _groupSort.asStateFlow()

    private val _groups = MutableStateFlow<List<GroupInfo>>(emptyList())
    val groups: StateFlow<List<GroupInfo>> = _groups

    private val _models = MutableStateFlow<List<String>>(emptyList())
    val models: StateFlow<List<String>> = _models

    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val history: StateFlow<List<HistoryEntry>> = _history
    private val _threads = MutableStateFlow<List<WorkThread>>(emptyList())
    val threads: StateFlow<List<WorkThread>> = _threads
    private val _checkpoints = MutableStateFlow<List<Checkpoint>>(emptyList())
    val checkpoints: StateFlow<List<Checkpoint>> = _checkpoints
    private val _bookings = MutableStateFlow<List<SlotBooking>>(emptyList())
    val bookings: StateFlow<List<SlotBooking>> = _bookings
    private val _prompts = MutableStateFlow<List<PromptCard>>(emptyList())
    val prompts: StateFlow<List<PromptCard>> = _prompts
    // One-shot UI event: only a newly created prompt triggers the board's scroll/highlight.
    private val _newPromptId = MutableStateFlow<Long?>(null)
    val newPromptId: StateFlow<Long?> = _newPromptId.asStateFlow()
    fun clearNewPromptEvent(id: Long) {
        if (_newPromptId.value == id) _newPromptId.value = null
    }

    private val _promptDraft = MutableStateFlow(PromptDraft())
    /** The Prompt writer draft of the active (real or demo) database. */
    val promptDraft: StateFlow<PromptDraft> = _promptDraft.asStateFlow()
    private val _promptSort = MutableStateFlow(prefs.promptSort)
    val promptSort: StateFlow<PromptSort> = _promptSort.asStateFlow()
    fun setPromptSort(sort: PromptSort) {
        prefs.promptSort = sort
        _promptSort.value = sort
    }

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _theme = MutableStateFlow(prefs.theme)
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    private val _sort = MutableStateFlow(prefs.sort)
    val sort: StateFlow<SortMode> = _sort.asStateFlow()

    /** What the Up next picker learns from: check-ins with how they were chosen, and swipes. */
    private val _pickEvents = MutableStateFlow<List<PickEvent>>(emptyList())
    val pickEvents: StateFlow<List<PickEvent>> = _pickEvents.asStateFlow()

    /** Rated check-in windows; the account power scores and the return prompt come from them. */
    private val _ratings = MutableStateFlow<List<WindowRating>>(emptyList())
    val ratings: StateFlow<List<WindowRating>> = _ratings.asStateFlow()

    /** Saves a window rating (or a dismissed prompt: no answers). Shown at once, saved in the background. */
    fun rateWindow(r: WindowRating) {
        _ratings.value = _ratings.value.filterNot { it.histId == r.histId } + r
        io { repo.saveRating(r) }
    }

    private val _saveSharedText = MutableStateFlow(prefs.saveSharedText)
    val saveSharedText: StateFlow<Boolean> = _saveSharedText.asStateFlow()

    fun setSaveSharedText(enabled: Boolean) {
        prefs.saveSharedText = enabled
        _saveSharedText.value = enabled
    }

    private val _showUpNext = MutableStateFlow(prefs.showUpNext)
    val showUpNext: StateFlow<Boolean> = _showUpNext.asStateFlow()

    // Power save mode. PowerSave.on is the snapshot state the UI reads; it is primed here, before the first frame.
    private val _powerSave = MutableStateFlow(prefs.powerSave.also { PowerSave.on = it })
    val powerSave: StateFlow<Boolean> = _powerSave.asStateFlow()

    private val _noTaskStrip = MutableStateFlow(prefs.noTaskStrip)
    val noTaskStrip: StateFlow<Boolean> = _noTaskStrip.asStateFlow()

    // The "Hide nav bar when scrolling" setting was removed from Settings, so this is always off.
    // MainScreen's scroll-hide code is kept in case the option comes back.
    private val _navAutoHide = MutableStateFlow(false)
    val navAutoHide: StateFlow<Boolean> = _navAutoHide.asStateFlow()

    private val _dormantDays = MutableStateFlow(prefs.dormantDays)
    val dormantDays: StateFlow<Int> = _dormantDays.asStateFlow()

    private val _dormantNotify = MutableStateFlow(prefs.dormantNotify)
    val dormantNotify: StateFlow<Boolean> = _dormantNotify.asStateFlow()

    private val _renewalLeadDays = MutableStateFlow(prefs.renewalLeadDays)
    val renewalLeadDays: StateFlow<Int> = _renewalLeadDays.asStateFlow()

    private val _cycle = MutableStateFlow(prefs.cycleMinutes)
    val cycleMinutes: StateFlow<Int> = _cycle.asStateFlow()

    /** Services whose window differs from the default; also mirrored in [ProviderWindows] for windowFor(). */
    private val _providerWindows = MutableStateFlow(prefs.providerWindows.also { ProviderWindows.current = it })

    /** Sets one service's window in minutes ([NO_WINDOW] = no timed window); null goes back to the default. */
    fun setProviderWindow(provider: Provider, minutes: Int?) {
        val previous = _providerWindows.value[provider]
        val next = _providerWindows.value.toMutableMap().also {
            if (minutes == null) it.remove(provider) else it[provider] = snapOrOff(minutes)
        }
        if (previous == next[provider]) return
        prefs.providerWindows = next
        _providerWindows.value = next
        ProviderWindows.current = next
        io {
            repo.accounts().filter { it.provider == provider }.forEach { account ->
                logActivity(account.id, "WINDOW_CHANGED", "Window: ${previous ?: "Default"} → ${next[provider] ?: "Default"} minutes")
            }
            refreshHistory()
        }
    }

    // "Glass tint", "Separate content accent", "Text size" and "Haptic feedback" were removed from Settings. Anyone who had changed them is
    // moved to the defaults once, so nobody is stuck on a value they can no longer change.
    private fun normaliseRemovedAppearanceSettings() {
        prefs.glassTint = true
        prefs.separateContent = false
        prefs.contentAccent = prefs.accent
        // Text size and the haptic switch were removed too: the app follows Android's own font size, haptics stay on.
        prefs.fontScale = 1f
        prefs.haptics = true
    }
    init { normaliseRemovedAppearanceSettings() }

    private val _appearance = MutableStateFlow(
        Appearance(
            prefs.fontScale, prefs.accent, prefs.contentAccent, prefs.transparency,
            prefs.trueBlack, prefs.glassTint, prefs.separateContent
        )
    )
    // ---- Pro ------------------------------------------------------------------------------
    private val deviceHash: ByteArray by lazy { License.deviceHash(ctx) }
    val deviceCode: String get() = License.deviceCode(deviceHash)
    private val _license = MutableStateFlow(
        (License.check(prefs.proLicense, deviceHash) as? License.Check.Valid)?.info
    )
    /** Who the Pro license is for, or null on the free version. */
    val license: StateFlow<License.Info?> = _license.asStateFlow()
    val isPro: StateFlow<Boolean> = _license.map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, _license.value != null)

    /** Null on success, otherwise the message to show under the key field. */
    fun activatePro(key: String): String? = when (val c = License.check(key, deviceHash)) {
        is License.Check.Valid -> {
            prefs.proLicense = License.normalize(key)
            _license.value = c.info
            null
        }
        License.Check.OtherDevice -> "This key is for another device"
        License.Check.Invalid -> "Invalid key"
    }

    fun removePro() {
        prefs.proLicense = ""
        _license.value = null
    }

    /** The look in use: locked accents fall back to Auto for free users; the saved picks stay as they are. */
    val appearance: StateFlow<Appearance> = combine(_appearance, _license) { a, lic ->
        val pro = lic != null
        a.copy(accent = ProLimits.effective(a.accent, pro), contentAccent = ProLimits.effective(a.contentAccent, pro))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, _appearance.value.let {
        val pro = _license.value != null
        it.copy(accent = ProLimits.effective(it.accent, pro), contentAccent = ProLimits.effective(it.contentAccent, pro))
    })

    private val _cardToggles = MutableStateFlow(
        CardTogglesState(
            CardToggles(prefs.globalToggles),
            prefs.groupToggles.mapValues { CardToggles(it.value) }
        )
    )
    val cardToggles: StateFlow<CardTogglesState> = _cardToggles.asStateFlow()

    private val _exportExtras = MutableStateFlow(prefs.exportExtras)
    val exportExtras: StateFlow<Boolean> = _exportExtras.asStateFlow()
    private val _includeProjects = MutableStateFlow(prefs.includeProjects)
    val includeProjects: StateFlow<Boolean> = _includeProjects.asStateFlow()

    /** LogoKit key, on/off switch, per-service domains and a cache epoch (see LogoKit.kt). */
    private val _logoConfig = MutableStateFlow(
        LogoConfig(
            enabled = prefs.logoKitEnabled,
            source = LogoSource.fromId(prefs.logoSource),
            kitToken = prefs.logoKitToken,
            devToken = prefs.logoDevToken,
            custom = LogoDomains.parseCustom(prefs.logoDomains),
            embedded = LogoDomains.parseSet(prefs.logoEmbedded)
        )
    )
    val logoConfig: StateFlow<LogoConfig> = _logoConfig.asStateFlow()

    private val _lastBackup = MutableStateFlow(prefs.lastBackupAt)
    val lastBackup: StateFlow<Long> = _lastBackup.asStateFlow()
    fun refreshLastBackup() { _lastBackup.value = prefs.lastBackupAt }
    private val _lastDriveBackup = MutableStateFlow(prefs.lastDriveBackupAt)
    val lastDriveBackup: StateFlow<Long> = _lastDriveBackup.asStateFlow()

    private val _backupBusy = MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy.asStateFlow()

    private val _restorePreview = MutableStateFlow<RestorePreview?>(null)
    val restorePreview: StateFlow<RestorePreview?> = _restorePreview.asStateFlow()

    private var pendingRestore: BackupData? = null
    private var pendingFile: ByteArray? = null
    private var backupPassword: CharArray? = null

    private val _restoreNeedsPassword = MutableStateFlow(false)
    val restoreNeedsPassword: StateFlow<Boolean> = _restoreNeedsPassword.asStateFlow()

    private val _restorePasswordError = MutableStateFlow<String?>(null)
    val restorePasswordError: StateFlow<String?> = _restorePasswordError.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    // Shared between the content layer and the overlay layer (nav bar + sheets).
    private val _tab = MutableStateFlow(MainTab.ACCOUNTS)
    val tab: StateFlow<MainTab> = _tab.asStateFlow()

    /** When set, Project Flow opens the project containing this account (from its detail page). */
    private val _ledgerAccount = MutableStateFlow<Long?>(null)
    val ledgerAccount: StateFlow<Long?> = _ledgerAccount.asStateFlow()

    private val _ledgerOpenAllVersion = MutableStateFlow(0)
    val ledgerOpenAllVersion: StateFlow<Int> = _ledgerOpenAllVersion.asStateFlow()
    private val _ledgerLogOpenVersion = MutableStateFlow(0)
    val ledgerLogOpenVersion: StateFlow<Int> = _ledgerLogOpenVersion.asStateFlow()
    private val _ledgerNowOpenVersion = MutableStateFlow(0)
    val ledgerNowOpenVersion: StateFlow<Int> = _ledgerNowOpenVersion.asStateFlow()

    private val _llmFilter = MutableStateFlow(LlmFilter.ALL)
    val llmFilter: StateFlow<LlmFilter> = _llmFilter.asStateFlow()

    private val ticker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(30_000)
        }
    }

    /** Derived from accounts + selected LLM + cycle length + a 30 s clock tick. */
    val resetSummary: StateFlow<ResetSummary> =
        combine(accounts, _llmFilter, _cycle, ticker, _providerWindows) { list, f, cycle, now, overrides ->
            buildResetSummary(list, f, cycle, now, overrides)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ResetSummary.EMPTY)

    private val _sheets = MutableStateFlow<List<Sheet>>(emptyList())
    val sheets: StateFlow<List<Sheet>> = _sheets.asStateFlow()

    private val _filter = MutableStateFlow(ListFilter())
    val filter: StateFlow<ListFilter> = _filter.asStateFlow()

    private val _reorder = MutableStateFlow(false)
    val reorder: StateFlow<Boolean> = _reorder.asStateFlow()

    private var pendingOpen: Long? = null

    init {
        Haptics.enabled = prefs.haptics
        LogoStore.init(app)
        // Demo is session-only: reset flags and destroy any throwaway DB left by a prior process.
        prefs.demoMode = false
        prefs.clearDemoKeepOnRestart()
        LedgerRepository.setDemoActive(false)
        AutoBackupScheduler.scheduleNext(app)
        LedgerRepository.wipeDemo(app)
        PhotoStore.clearDemo(app)
        reload()
    }

    private fun io(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) { repoMutex.withLock { block() } }
    }

    private fun refreshAccounts() {
        _accounts.value = repo.accounts()
        _groups.value = repo.groups()
    }

    private fun fmtDateTime(at: Long): String = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(at))

    /** Additive activity-log event. The task field carries a compact before → after description. */
    private fun logActivity(accountId: Long, kind: String, description: String, at: Long = System.currentTimeMillis()) {
        if (LedgerRepository.isDemoActive()) return
        repo.addHistory(accountId, at, description, kind = kind)
    }

    private fun refreshHistory() {
        _history.value = repo.historyAll()
        _threads.value = repo.threadsAll()
        _checkpoints.value = repo.checkpointsAll()
        _bookings.value = repo.bookingsAll()
        _pickEvents.value = repo.pickEvents()
        _ratings.value = repo.ratingsAll()
    }

    /** Reads everything from the currently selected database again. */
    private suspend fun reloadActive() = withContext(Dispatchers.IO) {
        repoMutex.withLock {
            val activeRepo = repo
            val nowMs = System.currentTimeMillis()
            // A cooldown that has ended must not keep its "limited" flag (nothing reads it then, but it is stale).
            val list = activeRepo.accounts().map { a ->
                if (a.limited && a.resetAt <= nowMs) a.copy(limited = false).also { activeRepo.update(it) } else a
            }
            _accounts.value = list
            _history.value = activeRepo.historyAll()
            _threads.value = activeRepo.threadsAll()
            _checkpoints.value = activeRepo.checkpointsAll()
            _bookings.value = activeRepo.bookingsAll()
            _prompts.value = promptsFromJson(activeRepo.promptsJson())
            _promptDraft.value = promptDraftFromJson(activeRepo.promptDraftJson())
            _pickEvents.value = activeRepo.pickEvents()
            _ratings.value = activeRepo.ratingsAll()
            _models.value = activeRepo.models()
            _groups.value = activeRepo.groups()
            _loaded.value = true
            // An app that already holds accounts keeps the sort it has.
            if (!LedgerRepository.isDemoActive() && list.isNotEmpty()) prefs.sortChosen = true
            if (!LedgerRepository.isDemoActive()) {
                list.forEach { ReminderScheduler.sync(ctx, it); RenewalScheduler.sync(ctx, it) }
                DormantScheduler.sync(ctx)
            } else {
                DormantScheduler.cancel(ctx)
                LedgerRepository.get(ctx).accounts().forEach { RenewalScheduler.cancel(ctx, it.id) }
            }
            consumePendingOpen()
        }
    }

    fun reload() {
        viewModelScope.launch { reloadActive() }
    }

    /**
     * Switch isolated demo database on/off using the existing splash timing.
     * The real database is never selected for writes while demo mode is active.
     */
    fun setDemoMode(enabled: Boolean) {
        if (_demoSplash.value != null || _demoMode.value == enabled) return
        if (_backupBusy.value) {
            _toast.value = "Finish the current data operation first"
            return
        }
        cancelBackup()
        cancelRestore()
        val emptyDemo = enabled && prefs.demoEmpty
        _demoSplash.value = DemoSplashState(entering = enabled, done = false, empty = emptyDemo)
        viewModelScope.launch {
            val startedAt = android.os.SystemClock.elapsedRealtime()
            var generated = 0
            delay(300) // let the splash fade in before touching databases
            try {
                withContext(Dispatchers.IO) {
                    repoMutex.withLock {
                        if (enabled) {
                            DormantScheduler.cancel(ctx)
                            LedgerRepository.wipeDemo(ctx)
                            PhotoStore.clearDemo(ctx)
                            // Generate the disposable content before selecting it. This is within the
                            // existing switching splash, and only touches the demo repository.
                            // Developer option "Demo with no data": skip the sample set and start empty.
                            generated = if (emptyDemo) 0 else DemoData.populate(LedgerRepository.demo(ctx), _cycle.value)
                            // Silence/cancel any real-account reminders for the demo session. They are
                            // restored from the real ledger when demo is exited.
                            _accounts.value.forEach { account ->
                                ReminderScheduler.cancel(ctx, account.id)
                                NotificationManagerCompat.from(ctx).cancel(NotificationHelper.notifId(account.id))
                            }
                            NotificationHelper.refreshGroupSummary(ctx)
                        } else {
                            LedgerRepository.wipeDemo(ctx)
                            PhotoStore.clearDemo(ctx)
                        }
                        Prefs.resetDemoSwipeState()
                        LedgerRepository.setDemoActive(enabled)
                        prefs.demoMode = false
                        if (!enabled) AutoBackupScheduler.scheduleNext(ctx)
                        else AutoBackupScheduler.schedule(ctx, AutoBackupScheduler.OFF)
                    }
                }
            } catch (e: Exception) {
                // A failed switch must not strand the app in demo mode or leave the splash stuck.
                Prefs.resetDemoSwipeState()
                LedgerRepository.setDemoActive(false)
                prefs.demoMode = false
                AutoBackupScheduler.scheduleNext(ctx)
                runCatching { LedgerRepository.wipeDemo(ctx) }
                runCatching { PhotoStore.clearDemo(ctx) }
                _toast.value = "Couldn't switch Demo Mode. Please try again."
            }
            _demoMode.value = LedgerRepository.isDemoActive()
            reloadActive()
            // Hold the switching screen for a minimum time (3s entering, 1.3s returning); a slow
            // generator simply extends it.
            val minMs = if (enabled) 3000L else 1300L
            val remaining = minMs - (android.os.SystemClock.elapsedRealtime() - startedAt)
            if (remaining > 0) delay(remaining)
            _demoSplash.value = DemoSplashState(entering = _demoMode.value, done = true, count = generated, empty = emptyDemo && _demoMode.value)
            delay(if (_demoMode.value) 1300L else 1200L)
            _demoSplash.value = null
        }
    }

    fun selectTab(tab: MainTab) {
        _tab.value = tab
    }

    /** Opens the current Project Flow activity view. */
    fun openLedger() {
        _ledgerAccount.value = null
        _ledgerOpenAllVersion.value += 1
        _ledgerNowOpenVersion.value += 1
        _tab.value = MainTab.LEDGER
    }

    /** Opens Project Flow at the project containing this account and closes any open sheets. */
    fun openLedgerFor(accountId: Long) {
        _ledgerAccount.value = accountId
        _ledgerNowOpenVersion.value += 1
        _tab.value = MainTab.LEDGER
        _sheets.value = emptyList()
    }

    /** Opens the activity Log filtered to this account and closes any open sheets. */
    fun openLedgerLogFor(accountId: Long) {
        _ledgerAccount.value = accountId
        _ledgerLogOpenVersion.value += 1
        _tab.value = MainTab.LEDGER
        _sheets.value = emptyList()
    }

    fun clearLedgerAccount() {
        _ledgerAccount.value = null
    }

    fun selectLlmFilter(filter: LlmFilter) {
        _llmFilter.value = filter
    }

    fun push(sheet: Sheet) {
        // A double tap must not open the same sheet twice.
        if (_sheets.value.lastOrNull() == sheet) return
        if (sheet is Sheet.Detail) NotificationHelper.dismissForAccount(ctx, sheet.id)
        _sheets.value = _sheets.value + sheet
    }

    fun pop() {
        _sheets.value = _sheets.value.dropLast(1)
    }

    fun setFilter(filter: ListFilter) {
        _filter.value = filter
    }

    fun setReorder(on: Boolean) {
        _reorder.value = on
    }

    /** Called when a notification is tapped: show that account's detail page. */
    fun requestOpen(id: Long) {
        pendingOpen = id
        if (_loaded.value) consumePendingOpen()
    }

    private fun consumePendingOpen() {
        val id = pendingOpen ?: return
        if (_accounts.value.any { it.id == id }) {
            pendingOpen = null
            NotificationHelper.dismissForAccount(ctx, id)
            _tab.value = MainTab.ACCOUNTS
            _reorder.value = false
            _sheets.value = listOf(Sheet.Detail(id))
        } else if (_loaded.value) {
            pendingOpen = null
        }
    }

    /** A toast that offers one action ("Undo"). Shown only while [toast] still holds this message. */
    class ToastUndo(val message: String, val action: () -> Unit)

    private val _toastUndo = MutableStateFlow<ToastUndo?>(null)
    val toastUndo: StateFlow<ToastUndo?> = _toastUndo.asStateFlow()

    fun showToast(message: String, undo: (() -> Unit)? = null) {
        _toastUndo.value = undo?.let { ToastUndo(message, it) }
        _toast.value = message
    }

    fun clearToast() {
        _toast.value = null
        _toastUndo.value = null
    }

    // ---- accounts -------------------------------------------------------------------------

    fun addAccount(
        name: String, email: String, group: String, provider: Provider, photo: Uri?,
        model: String = "", animal: String? = null, quietAlerts: Boolean = false,
        bestFor: Set<Skill> = emptySet()
    ) = io {
        if (email.isNotBlank() && !isEmailShape(email.trim())) { _toast.value = "Check the email address"; return@io }
        val wasEmpty = repo.accounts().isEmpty()
        duplicateEmailAccount(repo.accounts(), email, provider)?.let { _toast.value = "An account with this email already exists on ${provider.label} (${it.name})"; return@io }
        if (!LedgerRepository.isDemoActive()) {
            ProLimits.blockReason(repo.accounts(), provider, isPro.value)?.let { _toast.value = it; return@io }
        }
        val id = try {
            repo.insert(
                Account(
                    0L, cleanName(name), email.trim(), cleanName(group),
                    provider = provider, model = model.trim(), quietAlerts = quietAlerts, bestFor = bestFor
                )
            )
        } catch (e: Exception) {
            -1L
        }
        if (id <= 0L) {
            // Never say "Added" when nothing was written.
            _toast.value = "Couldn't save the account. Please try again."
            return@io
        }
        if (photo != null) {
            val path = PhotoStore.save(ctx, id, photo, LedgerRepository.isDemoActive())
            if (path != null) repo.getAccount(id)?.let { repo.update(it.copy(photo = path)) }
        } else if (animal != null) {
            repo.getAccount(id)?.let { repo.update(it.copy(photo = animal)) }
        }
        firstAccountSwitchesToMyOrder(wasEmpty)
        logActivity(id, "ACCOUNT_ADDED", "Account added")
        refreshAccounts()
        refreshHistory()
        _toast.value = "Added ${cleanName(name)}"
    }

    fun editAccount(
        id: Long, name: String, email: String, group: String,
        provider: Provider, photo: Uri?, removePhoto: Boolean,
        model: String = "", animal: String? = null, quietAlerts: Boolean? = null,
        bestFor: Set<Skill>? = null
    ) = io {
        if (email.isNotBlank() && !isEmailShape(email.trim())) { _toast.value = "Check the email address"; return@io }
        duplicateEmailAccount(repo.accounts(), email, provider, id)?.let { _toast.value = "An account with this email already exists on ${provider.label} (${it.name})"; return@io }
        val a = repo.getAccount(id) ?: return@io
        if (provider != a.provider && !LedgerRepository.isDemoActive()) {
            ProLimits.blockReason(repo.accounts(), provider, isPro.value, movingId = id)?.let { _toast.value = it; return@io }
        }
        var path = a.photo
        if (photo != null) {
            val saved = PhotoStore.save(ctx, id, photo, LedgerRepository.isDemoActive())
            if (saved != null) {
                PhotoStore.delete(path)
                path = saved
            }
        } else if (animal != null) {
            PhotoStore.delete(path)
            path = animal
        } else if (removePhoto) {
            PhotoStore.delete(path)
            path = ""
        }
        val edited = a.copy(
            name = cleanName(name), email = email.trim(), group = cleanName(group),
            provider = provider, photo = path,
            model = model.trim(), quietAlerts = quietAlerts ?: a.quietAlerts,
            bestFor = bestFor ?: a.bestFor
        )
        // A run with no timer belongs to a service without a window. If the new service has one, that run
        // would count up forever with no reset time, so it ends here and the account is Ready again.
        val staleOpenRun = edited.openRun && provider != a.provider && checkInMinutes(edited, _cycle.value) > 0
        repo.update(if (staleOpenRun) edited.copy(openRun = false, resetAt = 0L, limited = false).withoutUndo() else edited)
        val changes = buildList {
            if (a.name != edited.name) add("Name: ${a.name} → ${edited.name}")
            if (a.provider != edited.provider) add("Provider: ${a.provider.label} → ${edited.provider.label}")
            if (a.email != edited.email) add("Email changed")
            if (a.group != edited.group) add("Group: ${a.group.ifBlank { "None" }} → ${edited.group.ifBlank { "None" }}")
            if (a.model != edited.model) add("Model: ${a.model.ifBlank { "None" }} → ${edited.model.ifBlank { "None" }}")
            if (a.quietAlerts != edited.quietAlerts) add("Quiet alerts: ${a.quietAlerts} → ${edited.quietAlerts}")
        }
        if (changes.isNotEmpty()) logActivity(id, "STATUS_CHANGED", changes.joinToString(" · "))
        if (staleOpenRun) _toast.value = "Run ended: ${provider.label} has a timed window"
        repo.getAccount(id)?.let { RenewalScheduler.sync(ctx, it) }
        refreshAccounts()
        refreshHistory()
    }

    /**
     * The account that just accepted a passed task. The Accounts list pins it to the top, scrolls up
     * to it and pulses it green once it is on screen. [at] makes every handoff a fresh event, even to
     * the same account. [undone] means the handoff was taken back, so the pin goes away.
     * Stays set until the Accounts list picks it up with [consumePassedTo], however long that takes
     * (it may be opened from another tab much later).
     */
    data class PassedTo(val accountId: Long, val at: Long, val undone: Boolean = false)

    private val _passedTo = MutableStateFlow<PassedTo?>(null)
    val passedTo: StateFlow<PassedTo?> = _passedTo.asStateFlow()

    fun consumePassedTo(event: PassedTo) {
        if (_passedTo.value == event) _passedTo.value = null
    }

    /**
     * Disconnects an account from the shared task it is in: its handoff tag (and the tags of the check-ins it
     * passed on) are cleared, so the task is no longer shared with it. The task itself and its timer stay as they are.
     */
    fun detachFromTask(accountId: Long) = io {
        val account = repo.getAccount(accountId) ?: run { _toast.value = "Couldn't find that account"; return@io }
        val rows = HandoffPaths(repo.historyAll(), repo.accounts()).linkRowIds(accountId)
        if (rows.isEmpty()) {
            _toast.value = "${account.name} isn't in a shared task"
            return@io
        }
        val saved = try {
            repo.unlinkHandoff(rows)
        } catch (_: Exception) {
            _toast.value = "Couldn't disconnect. Try again."
            return@io
        }
        refreshAccounts()
        refreshHistory()
        showToast("${account.name} disconnected from the task") {
            io {
                repo.relinkHandoff(saved)
                refreshAccounts()
                refreshHistory()
            }
        }
    }

    fun handoff(fromId: Long, toId: Long, limitedUntil: Long) = io {
        // Every early exit says why, so the Move button never looks like it did nothing.
        val fromBefore = repo.getAccount(fromId)
        val toBefore = repo.getAccount(toId)
        if (fromBefore == null || toBefore == null) {
            _toast.value = "Couldn't find that account"
            return@io
        }
        val handoffNow = System.currentTimeMillis()
        // A running account that passes its task keeps running: both run it together (collab).
        val share = fromBefore.isRunning(handoffNow)
        val toBlocked = HandoffPaths(repo.historyAll(), repo.accounts()).holds(toId) && toBefore.isRunning(handoffNow)
        val problem = when {
            fromId == toId -> "Pick a different account to move to"
            !fromBefore.active -> "${fromBefore.name} is not in use"
            // A Ready account has nothing to move, and would be put on a new full-window limit for no reason.
            !fromBefore.isRunning(handoffNow) && !fromBefore.isCooling(handoffNow) ->
                "${fromBefore.name} isn't running or cooling, so there is nothing to move"
            !toBefore.active -> "${toBefore.name} is not in use"
            !toBefore.isReady(handoffNow) && !toBefore.isRunning(handoffNow) -> "${toBefore.name} is no longer available"
            toBlocked -> "${toBefore.name} is still running a shared task"
            !share && limitedUntil <= handoffNow -> "${fromBefore.name}'s limit has already ended"
            else -> null
        }
        if (problem != null) {
            _toast.value = problem
            return@io
        }
        var updatedTo: Account? = null
        try {
            repo.inTransaction {
                if (!share) repo.update(fromBefore.afterHandoffAway(limitedUntil, handoffNow))
                updatedTo = repo.checkIn(
                    toId, composeTask(fromBefore.displayTitle, fromBefore.displayDetails),
                    handoffNow, checkInMinutes(toBefore, _cycle.value), via = HistoryVia.PASSED, fromAccountId = fromId
                ) ?: throw IllegalStateException("handoff target missing")
            }
        } catch (_: Exception) {
            _toast.value = "Couldn't move the task. Try again."
            return@io
        }
        BookingScheduler.syncAll(ctx)
        _bookings.value = repo.bookingsAll()
        val updatedFrom = repo.getAccount(fromId) ?: fromBefore
        updatedTo?.let { target ->
            // Alarms and notifications are extras. If one of them fails, the move itself
            // is already saved, so the screen must still refresh.
            try {
                ReminderScheduler.sync(ctx, updatedFrom)
                ReminderScheduler.sync(ctx, target)
                if (!LedgerRepository.isDemoActive()) {
                    NotificationManagerCompat.from(ctx).cancel(NotificationHelper.notifId(fromId))
                    NotificationManagerCompat.from(ctx).cancel(NotificationHelper.notifId(toId))
                    NotificationHelper.refreshGroupSummary(ctx)
                }
            } catch (_: Exception) {
            }
            refreshAccounts()
            refreshHistory()
            _passedTo.value = PassedTo(toId, System.currentTimeMillis())
            // How both accounts look right after the move: Undo only runs if they are still like this.
            val fromAfter = repo.getAccount(fromId)
            val toAfter = repo.getAccount(toId)
            showToast(if (share) "Shared with ${target.name}" else "Moved to ${target.name}") {
                io {
                    val changed = handoffChangedAccount(
                        repo.getAccount(fromId), fromAfter, repo.getAccount(toId), toAfter, fromBefore.name, target.name
                    )
                    if (changed != null) {
                        _toast.value = "Can't undo: $changed changed since the move"
                        return@io
                    }
                    repo.inTransaction {
                        repo.update(fromBefore)
                        repo.cancelCheckIn(toId)
                        logActivity(fromId, "UNDO", "Undo handoff to ${target.name}")
                    }
                    try {
                        repo.getAccount(fromId)?.let { ReminderScheduler.sync(ctx, it) }
                        repo.getAccount(toId)?.let { ReminderScheduler.sync(ctx, it) }
                        if (!LedgerRepository.isDemoActive()) {
                            NotificationManagerCompat.from(ctx).cancel(NotificationHelper.notifId(fromId))
                            NotificationManagerCompat.from(ctx).cancel(NotificationHelper.notifId(toId))
                            NotificationHelper.refreshGroupSummary(ctx)
                        }
                    } catch (_: Exception) {
                    }
                    refreshAccounts()
                    refreshHistory()
                    _passedTo.value = PassedTo(toId, System.currentTimeMillis(), undone = true)
                    _toast.value = "Handoff undone"
                }
            }
        }
    }

    fun setPhoto(id: Long, uri: Uri) = io {
        val a = repo.getAccount(id) ?: return@io
        val saved = PhotoStore.save(ctx, id, uri, LedgerRepository.isDemoActive())
        if (saved == null) {
            _toast.value = "Couldn't load that image"
            return@io
        }
        PhotoStore.delete(a.photo)
        repo.update(a.copy(photo = saved))
        refreshAccounts()
    }

    fun setAnimal(id: Long, animal: String /* full value, e.g. "animal:fox" or "orb:3fa9c1d2" */) = io {
        val a = repo.getAccount(id) ?: return@io
        PhotoStore.delete(a.photo)
        repo.update(a.copy(photo = animal))
        refreshAccounts()
    }

    fun deleteAccount(id: Long) = io {
        val a = repo.getAccount(id)
        pendingTaskEditLogs.remove(id)
        ReminderScheduler.cancel(ctx, id)
        RenewalScheduler.cancel(ctx, id)
        NotificationManagerCompat.from(ctx).cancel(NotificationHelper.notifId(id))
        NotificationHelper.refreshGroupSummary(ctx)
        BookingScheduler.cancelForAccount(ctx, id)
        if (a != null) logActivity(id, "ACCOUNT_DELETED", "Account deleted · ${a.name} (${a.provider.label})")
        repo.delete(id)
        if (a != null) PhotoStore.delete(a.photo)
        refreshAccounts()
        refreshHistory()
        _toast.value = "Account deleted"
    }

    fun setNote(id: Long, note: String) = io {
        val a = repo.getAccount(id) ?: return@io
        repo.update(a.copy(note = note))
        refreshAccounts()
    }

    /** [task] is title + details as one text (see composeTask); blank clears the task. */
    fun setLastTask(id: Long, task: String) = io {
        val a = repo.getAccount(id) ?: return@io
        val (title, details) = splitTask(task)
        val wasUnnamed = a.displayTitle.isBlank()
        repo.update(a.copy(taskTitle = title, lastTask = details))
        if (a.taskTitle != title || a.lastTask != details) {
            if (id !in pendingTaskEditLogs) {
                pendingTaskEditLogs[id] = PendingTaskEditLog(a.taskTitle, a.lastTask)
            }
        }
        // Check in first, name it later: the edit lands on the check-in this account's task belongs to
        // (by id), so the Ledger shows that activity under the new title. Best effort, like the rename.
        try { retitleCurrentCheckIn(a, task, title) } catch (_: Exception) {}
        // A task passed on before it had a name takes the name its owner gives it afterwards. Best effort:
        // the rename itself is already saved, and a failure here changes nothing.
        if (wasUnnamed && title.isNotBlank()) {
            try { nameBlankHandoffReceivers(id, title) } catch (_: Exception) {}
        }
        refreshAccounts()
        refreshHistory()
    }

    /** Commit one task-edit activity event when the user presses Done or closes the editor. */
    fun finishTaskEdit(id: Long, task: String) = io {
        val latest = repo.getAccount(id) ?: run {
            pendingTaskEditLogs.remove(id)
            return@io
        }
        val pending = pendingTaskEditLogs.remove(id)
            ?: PendingTaskEditLog(latest.taskTitle, latest.lastTask)
        val (title, details) = splitTask(task)
        if (title.isBlank()) return@io
        val wasUnnamed = latest.displayTitle.isBlank()
        if (latest.taskTitle != title || latest.lastTask != details) {
            repo.update(latest.copy(taskTitle = title, lastTask = details))
            try { retitleCurrentCheckIn(latest, task, title) } catch (_: Exception) {}
            if (wasUnnamed) {
                try { nameBlankHandoffReceivers(id, title) } catch (_: Exception) {}
            }
        }
        if (pending.originalTitle != title || pending.originalDetails != details) {
            logActivity(
                id, "TASK_EDITED",
                "Task: ${pending.originalTitle.ifBlank { "None" }} → ${title.ifBlank { "None" }}"
            )
        }
        refreshAccounts()
        refreshHistory()
    }

    /**
     * Applies an edited task to the one check-in [a] points at ([Account.currentCheckInId]): its text and
     * its plan link. Other check-ins of the account, earlier or later, are untouched. A plan this check-in
     * created automatically and nothing else uses any more is removed, so renames leave no stray plans.
     */
    private fun retitleCurrentCheckIn(a: Account, task: String, title: String) {
        val histId = a.currentCheckInId
        if (histId <= 0L) return
        val row = repo.historyAll().firstOrNull { it.id == histId && it.accountId == a.id } ?: return
        if (row.task == task && (title.isBlank() == (row.threadId == null))) return
        val now = System.currentTimeMillis()
        repo.inTransaction {
            val oldThreadId = row.threadId
            val newThreadId: Long? = if (title.isBlank()) null else {
                val matched = matchThreadTitle(title, repo.threadsAll())
                if (matched != null) {
                    if (matched.status != ThreadStatus.ACTIVE && matched.status != ThreadStatus.WAITING) {
                        repo.saveThread(matched.copy(status = ThreadStatus.ACTIVE, updatedAt = now))
                    }
                    matched.id
                } else repo.saveThread(WorkThread(0, title.trim(), ThreadStatus.ACTIVE, 2, createdAt = now, updatedAt = now, source = ThreadSource.CHECK_IN))
            }
            repo.retitleHistory(histId, task, newThreadId)
            if (oldThreadId != null && oldThreadId != newThreadId) {
                val old = repo.threadsAll().firstOrNull { it.id == oldThreadId }
                val unused = old != null && old.source == ThreadSource.CHECK_IN && old.status == ThreadStatus.ACTIVE &&
                    old.briefGoal.isBlank() && old.briefDecisions.isBlank() && old.briefState.isBlank() &&
                    repo.historyCountForThread(oldThreadId) == 0 &&
                    repo.checkpointsForThread(oldThreadId).isEmpty() &&
                    repo.bookingsAll().none { it.threadId == oldThreadId }
                if (unused) repo.deleteThread(oldThreadId)
            }
        }
    }

    private fun nameBlankHandoffReceivers(passerId: Long, title: String) {
        val fills = blankHandoffReceivers(repo.historyAll(), repo.accounts(), passerId)
        if (fills.isEmpty()) return
        val now = System.currentTimeMillis()
        repo.inTransaction {
            val matched = matchThreadTitle(title, repo.threadsAll())
            val threadId = if (matched != null) {
                if (matched.status != ThreadStatus.ACTIVE && matched.status != ThreadStatus.WAITING) {
                    repo.saveThread(matched.copy(status = ThreadStatus.ACTIVE, updatedAt = now))
                }
                matched.id
            } else repo.saveThread(WorkThread(0, title.trim(), ThreadStatus.ACTIVE, 2, createdAt = now, updatedAt = now, source = ThreadSource.CHECK_IN))
            fills.forEach { f ->
                val receiver = repo.getAccount(f.receiverId) ?: return@forEach
                if (receiver.displayTitle.isNotBlank()) return@forEach
                repo.update(receiver.copy(taskTitle = title.trim()))
                logActivity(receiver.id, "TASK_EDITED", "Task: None → ${title.trim()}")
                repo.linkHistory(f.historyId, threadId)
            }
        }
    }

    /**
     * "Not in use" accounts never notify and show no timer, but the timer is kept: a cooldown that is
     * still running when the account is switched off is still there when it is switched back on. A timer
     * that has ended meanwhile is dropped, so the account comes back Ready. A run with no timer simply ends.
     */
    fun setActive(id: Long, active: Boolean) = io {
        val a = repo.getAccount(id) ?: return@io
        val timerEnded = a.resetAt <= System.currentTimeMillis()
        val u = if (active && timerEnded) a.copy(active = true, resetAt = 0L, limited = false, openRun = false).withoutUndo()
        else a.copy(active = active, openRun = false)
        repo.update(u)
        logActivity(id, "STATUS_CHANGED", "In use: ${a.active} → $active")
        ReminderScheduler.sync(ctx, u)
        if (!active) {
            NotificationManagerCompat.from(ctx).cancel(NotificationHelper.notifId(id))
            NotificationHelper.refreshGroupSummary(ctx)
        }
        refreshAccounts()
        refreshHistory()
    }

    fun setNotify(id: Long, on: Boolean) = io {
        val a = repo.getAccount(id) ?: return@io
        val u = a.copy(notifyOn = on)
        repo.update(u)
        logActivity(id, "STATUS_CHANGED", "Alerts: ${a.notifyOn} → $on")
        ReminderScheduler.sync(ctx, u)
        BookingScheduler.syncAll(ctx)
        if (!on) {
            NotificationManagerCompat.from(ctx).cancel(NotificationHelper.notifId(id))
            NotificationHelper.refreshGroupSummary(ctx)
        }
        refreshAccounts()
        refreshHistory()
    }

    fun setQuietAlerts(id: Long, quiet: Boolean) = io {
        val a = repo.getAccount(id) ?: return@io
        val u = a.copy(quietAlerts = quiet)
        repo.update(u)
        logActivity(id, "STATUS_CHANGED", "Quiet alerts: ${a.quietAlerts} → $quiet")
        ReminderScheduler.sync(ctx, u)
        BookingScheduler.syncAll(ctx)
        refreshAccounts()
        refreshHistory()
    }

    /** Quiet-hours preference changes re-arm every real-account reminder using the new boundary. */
    fun setQuietHours(enabled: Boolean, startMinutes: Int, endMinutes: Int) = io {
        val oldQuiet = "${prefs.quietEnabled} ${prefs.quietStartMinutes}-${prefs.quietEndMinutes}"
        val newQuiet = "$enabled $startMinutes-$endMinutes"
        if (oldQuiet == newQuiet) return@io
        prefs.quietEnabled = enabled
        prefs.quietStartMinutes = startMinutes
        prefs.quietEndMinutes = endMinutes
        if (!LedgerRepository.isDemoActive()) {
            repo.accounts().forEach { logActivity(it.id, "STATUS_CHANGED", "Quiet hours: $oldQuiet → $newQuiet") }

            repo.accounts().forEach { ReminderScheduler.sync(ctx, it) }
            BookingScheduler.syncAll(ctx)
            refreshHistory()
        }
    }

    /** Updates dormant-account alert preferences and arms/cancels its single daily alarm. */
    fun setRenewalLeadDays(days: Int) = io {
        prefs.renewalLeadDays = days
        _renewalLeadDays.value = prefs.renewalLeadDays
        if (!LedgerRepository.isDemoActive()) repo.accounts().forEach { RenewalScheduler.sync(ctx, it) }
    }

    fun setDormantSettings(days: Int, notify: Boolean) = io {
        prefs.dormantDays = days
        prefs.dormantNotify = notify && prefs.dormantDays > 0
        _dormantDays.value = prefs.dormantDays
        _dormantNotify.value = prefs.dormantNotify
        DormantScheduler.sync(ctx)
    }

    fun setResetTime(id: Long, hour: Int, minute: Int) = io {
        val a = repo.getAccount(id) ?: return@io
        setResetAtInternal(a, nextOccurrence(hour, minute))
    }

    fun setResetAt(id: Long, resetAt: Long) = io {
        val a = repo.getAccount(id) ?: return@io
        if (resetAt <= System.currentTimeMillis()) return@io
        setResetAtInternal(a, resetAt)
    }

    /** The account is no longer Ready, so its "Account ready" notification (and its Check in button) must go. */
    private fun dismissReadyAlert(id: Long) {
        if (LedgerRepository.isDemoActive()) return
        try {
            NotificationManagerCompat.from(ctx).cancel(NotificationHelper.notifId(id))
            NotificationHelper.refreshGroupSummary(ctx)
        } catch (_: Exception) {
        }
    }

    private fun setResetAtInternal(a: Account, resetAt: Long) {
        if (resetAt <= System.currentTimeMillis()) return
        // A timer set by hand switches the account on; a Not in use account is never switched on this way.
        if (!a.active) { _toast.value = "${a.name} is not in use"; return }
        val updated = a.withManualTimer(resetAt, System.currentTimeMillis())
        repo.update(updated)
        logActivity(a.id, "RESET_CHANGED", "Reset: ${if (a.resetAt > 0L) fmtDateTime(a.resetAt) else "None"} → ${fmtDateTime(resetAt)}")
        ReminderScheduler.sync(ctx, updated)
        dismissReadyAlert(a.id)
        refreshAccounts()
        refreshHistory()
    }

    fun clearTimer(id: Long) = io {
        val a = repo.getAccount(id) ?: return@io
        val u = a.copy(resetAt = 0L, limited = false, openRun = false).withoutUndo()
        repo.update(u)
        logActivity(id, "RESET_CHANGED", "Reset: ${if (a.resetAt > 0) fmtDateTime(a.resetAt) else "None"} → None")
        ReminderScheduler.sync(ctx, u)
        refreshAccounts()
        refreshHistory()
        // On a service with no timer this is "Finish": the run ends and the account is ready again.
        _toast.value = if (a.openRun) "Finished · ready again" else "Timer cleared"
    }

    /** Hand off is for an account that is running or cooling. A ready one has to be checked in first. */
    fun requestHandoff(id: Long) {
        val a = _accounts.value.firstOrNull { it.id == id } ?: return
        val now = System.currentTimeMillis()
        if (!a.isRunning(now) && !a.isCooling(now)) { _toast.value = "Check in first"; return }
        push(Sheet.Handoff(id))
    }

    /** The limit was hit on a running window: the account is cooling until its reset time. */
    fun markLimited(id: Long) = io {
        val a = repo.getAccount(id) ?: return@io
        if (!a.active) return@io
        // A run with no timer has no reset time to keep, so ask when the limit resets (that makes it COOLING).
        if (a.openRun) {
            _toast.value = "Pick when the limit resets"
            push(Sheet.Time(id))
            return@io
        }
        // Idle taps say why, so a grey action never looks broken.
        if (a.resetAt <= System.currentTimeMillis()) { _toast.value = "Check in first"; return@io }
        // On a Cooling card the same slot reads "Cancel limit": back to Running with the same reset time.
        // Only the limit flag changes; the check-in, its history and the task are left alone.
        if (a.limited) {
            repo.update(a.copy(limited = false))
            logActivity(id, "STATUS_CHANGED", "Limit: true → false")
            refreshAccounts()
            refreshHistory()
            _toast.value = "Limit cancelled · running until ${fmtTime(a.resetAt)}"
            return@io
        }
        repo.update(a.copy(limited = true))
        logActivity(id, "LIMIT_HIT", "Limit hit · resets ${fmtDateTime(a.resetAt)}")
        dismissReadyAlert(id)
        refreshAccounts()
        refreshHistory()
        _toast.value = "Limit hit · back at ${fmtTime(a.resetAt)}"
    }

    private val lastCheckInTap = HashMap<Long, Long>()

    fun checkIn(id: Long, task: String, startedAt: Long = System.currentTimeMillis(), source: String = PickKind.MANUAL, via: String? = null) {
        // A double tap must not record two check-ins for the same account.
        val tapped = android.os.SystemClock.uptimeMillis()
        if (tapped - (lastCheckInTap[id] ?: -10_000L) < 1500L) return
        lastCheckInTap[id] = tapped
        doCheckIn(id, task, startedAt, source, via)
    }

    /** Launcher shortcut: check in whichever account Up next would pick now (no task; the current one is kept). */
    fun checkInNextPick() {
        viewModelScope.launch(Dispatchers.IO) {
            val pick = repoMutex.withLock {
                pickNext(
                    repo.accounts(), System.currentTimeMillis(), repo.pickEvents(),
                    windowMinutesFor = { windowFor(it, _cycle.value) }
                )?.account
            }
            if (pick == null) {
                _toast.value = "No account is ready right now"
                return@launch
            }
            checkIn(pick.id, "", source = PickKind.UP_NEXT)
        }
    }

    /** The person swiped this account off the Up next card. Shown at once, saved in the background. */
    fun logUpNextSwipe(id: Long) {
        val at = System.currentTimeMillis()
        _pickEvents.value = _pickEvents.value + PickEvent(id, at, PickKind.SWIPE)
        io { repo.addSwipe(id, at) }
    }

    private fun doCheckIn(id: Long, task: String, startedAt: Long = System.currentTimeMillis(), source: String = PickKind.MANUAL, via: String? = null) = io {
        val before = repo.getAccount(id)
        val restarted = before != null && before.active && (before.resetAt > System.currentTimeMillis() || before.openRun)
        val account = before ?: return@io
        if (!account.active) { _toast.value = "${account.name} is not in use"; return@io }
        val u = repo.checkIn(id, task, startedAt, checkInMinutes(account, _cycle.value), source, via) ?: return@io
        if (!LedgerRepository.isDemoActive()) {
            BookingScheduler.syncAll(ctx)
            _bookings.value = repo.bookingsAll()
            if (u.resetAt > System.currentTimeMillis()) ReminderScheduler.sync(ctx, u)
            else ReminderScheduler.cancel(ctx, u.id)
            NotificationManagerCompat.from(ctx).cancel(NotificationHelper.notifId(id))
            NotificationHelper.refreshGroupSummary(ctx)
        }
        refreshAccounts()
        refreshHistory()
        _toast.value = if (u.openRun) (if (restarted) "Checked in again" else "Checked in") + " · running"
        else if (u.resetAt <= System.currentTimeMillis()) "Checked in, window already ended"
        else (if (restarted) "Window restarted" else "Checked in") + " · next reset ${fmtTime(u.resetAt)}"
    }

    fun cancelCheckIn(id: Long) {
        lastCheckInTap.remove(id)
        doCancelCheckIn(id)
    }

    private fun doCancelCheckIn(id: Long) = io {
        val before = repo.getAccount(id) ?: return@io
        val u = repo.cancelCheckIn(id) ?: return@io
        logActivity(id, "UNDO", "Undo check-in · ${before.displayTitle.ifBlank { "task" }}")
        ReminderScheduler.sync(ctx, u)
        refreshAccounts()
        refreshHistory()
        _toast.value = "Check-in cancelled"
    }

    // ---- ordering -------------------------------------------------------------------------

    fun commitOrder() = io {
        repo.savePositions(_accounts.value.map { it.id })
    }

    // ---- history --------------------------------------------------------------------------

    fun deleteThread(id: Long) = io {
        BookingScheduler.cancelForThread(ctx, id)
        repo.deleteThread(id)
        refreshHistory()
        _bookings.value = repo.bookingsAll()
    }

    fun saveThread(thread: WorkThread) = io {
        if (thread.status == ThreadStatus.DONE) BookingScheduler.cancelForThread(ctx, thread.id)
        repo.saveThread(thread.copy(updatedAt = System.currentTimeMillis()))
        refreshHistory()
        _bookings.value = repo.bookingsAll()
    }

    /** Handles text shared from another app; the save sheet is blocked in demo mode or when disabled. */
    fun handleSharedText(text: String) {
        val incoming = text.trim()
        if (incoming.isEmpty()) return
        if (LedgerRepository.isDemoActive()) {
            _toast.value = "Shared text isn't saved in demo mode"
            return
        }
        if (!prefs.saveSharedText) {
            _toast.value = "Shared text saving is off"
            return
        }
        push(Sheet.SaveCheckpoint(incoming))
    }

    fun saveSharedCheckpoint(threadId: Long?, text: String) = io {
        if (LedgerRepository.isDemoActive() || !prefs.saveSharedText) {
            _toast.value = "Shared text wasn't saved"
            return@io
        }
        val now = System.currentTimeMillis()
        val safe = text.takeLast(CHECKPOINT_MAX)
        val targetThread = if (threadId != null) {
            repo.threadsAll().firstOrNull { it.id == threadId }
        } else null
        val id = targetThread?.id ?: repo.saveThread(
            WorkThread(0, safe.lineSequence().firstOrNull()?.take(80)?.ifBlank { "Shared work" } ?: "Shared work",
                ThreadStatus.ACTIVE, 2, nextStep = "Review the saved checkpoint and continue",
                createdAt = now, updatedAt = now, source = ThreadSource.MANUAL)
        )
        val recent = repo.historyAll().filter { it.threadId == id }.maxByOrNull { it.ts }
        val account = recent?.let { repo.getAccount(it.accountId) }
        repo.addCheckpoint(id, account?.id, account?.provider ?: Provider.OTHER, now, safe, CheckpointSource.SHARED)
        _checkpoints.value = repo.checkpointsAll()
        _threads.value = repo.threadsAll()
        _toast.value = "Checkpoint saved"
    }

    fun addCheckpoint(threadId: Long, accountId: Long?, provider: Provider, text: String, source: String = CheckpointSource.MANUAL) = io {
        if (LedgerRepository.isDemoActive()) return@io
        val safeText = text.takeLast(CHECKPOINT_MAX)
        repo.addCheckpoint(threadId, accountId, provider, System.currentTimeMillis(), safeText, source)
        _checkpoints.value = repo.checkpointsAll()
        _toast.value = "Checkpoint saved"
    }

    fun deleteCheckpoint(id: Long) = io {
        if (LedgerRepository.isDemoActive()) return@io
        repo.deleteCheckpoint(id)
        _checkpoints.value = repo.checkpointsAll()
        _toast.value = "Checkpoint deleted"
    }

    fun setAccountBestFor(accountId: Long, skills: Set<Skill>) = io {
        repo.setAccountBestFor(accountId, skills)
        refreshAccounts()
    }

    fun setThreadNeeds(threadId: Long, skill: Skill?) = io {
        repo.setThreadNeeds(threadId, skill)
        refreshHistory()
    }

    fun createSlotBooking(threadId: Long, accountId: Long, slotAt: Long) = io {
        if (LedgerRepository.isDemoActive()) return@io
        val bookingId = repo.createBooking(threadId, accountId, slotAt, System.currentTimeMillis())
        repo.bookingsAll().firstOrNull { it.id == bookingId }?.let { BookingScheduler.sync(ctx, it) }
        _bookings.value = repo.bookingsAll()
        _toast.value = "Slot booked"
    }

    // ---- Prompt Board -----------------------------------------------------------------------

    private fun writePrompts(list: List<PromptCard>) {
        repo.savePromptsJson(promptsToJson(list))
        _prompts.value = list
    }

    /** [id] null adds a new prompt at the top of the board; otherwise that prompt is edited in place. */
    fun savePrompt(id: Long?, title: String, body: String, tags: List<String> = emptyList()) = io {
        // Empty lines are dropped so the text below moves up (indentation is kept).
        val cleanBody = body.lines().map { it.trimEnd() }.filter { it.isNotBlank() }.joinToString("\n").trim().take(PROMPT_BODY_MAX)
        if (cleanBody.isEmpty()) return@io
        val cleanTitle = promptTitleFrom(title)
        val cleanName = promptNameFrom(cleanBody)
        val cleanTags = tags.map { normalizeTag(it) }.filter { it.isNotEmpty() }.distinct().take(PROMPT_TAGS_PER_CARD)
        val list = _prompts.value
        if (id == null) {
            val added = PromptCard(nextPromptId(list), cleanTitle, cleanBody, false, System.currentTimeMillis(), cleanTags, name = cleanName)
            writePrompts(listOf(added) + list)
            _newPromptId.value = added.id
            _toast.value = "Prompt added"
        } else {
            // An edited pack prompt becomes the person's own (pack = ""), so removing the pack later keeps it.
            writePrompts(list.map { if (it.id == id) it.copy(title = cleanTitle, body = cleanBody, tags = cleanTags, name = cleanName, pack = "") else it })
        }
    }

    /** Autosave for the Prompt writer. Goes to the database that is active right now, so demo never touches the real draft. */
    fun updatePromptDraft(d: PromptDraft) {
        _promptDraft.value = d
        val target = repo
        io { target.savePromptDraftJson(promptDraftToJson(d)) }
    }

    fun togglePromptPin(id: Long) = io {
        writePrompts(_prompts.value.map { if (it.id == id) it.copy(pinned = !it.pinned) else it })
    }

    fun pinPrompts(ids: Set<Long>) = io {
        if (ids.isEmpty()) return@io
        writePrompts(_prompts.value.map { if (it.id in ids) it.copy(pinned = true) else it })
        _toast.value = if (ids.size == 1) "Prompt pinned" else "${ids.size} prompts pinned"
    }

    fun tagPrompts(ids: Set<Long>, tag: String) = io {
        val clean = normalizeTag(tag)
        if (clean.isEmpty() || ids.isEmpty()) return@io
        writePrompts(_prompts.value.map {
            if (it.id in ids && clean !in it.tags && it.tags.size < PROMPT_TAGS_PER_CARD) it.copy(tags = it.tags + clean) else it
        })
        _toast.value = "Tagged #$clean"
    }

    /** Moves prompts into the archive (or back). Undo puts the previous archive flags back. */
    fun setPromptsArchived(ids: Set<Long>, archived: Boolean) = io {
        if (ids.isEmpty()) return@io
        val before = _prompts.value.filter { it.id in ids }.associate { it.id to it.archived }
        writePrompts(_prompts.value.map { if (it.id in ids) it.copy(archived = archived) else it })
        val n = ids.size
        showToast(
            if (archived) (if (n == 1) "Prompt archived" else "$n prompts archived")
            else (if (n == 1) "Prompt restored" else "$n prompts restored")
        ) {
            io { writePrompts(_prompts.value.map { c -> before[c.id]?.let { c.copy(archived = it) } ?: c }) }
        }
    }

    fun deletePrompt(id: Long) = deletePrompts(setOf(id))

    fun deletePrompts(ids: Set<Long>) = io {
        val list = _prompts.value
        val gone = list.filter { it.id in ids }
        if (gone.isEmpty()) return@io
        writePrompts(list.filter { it.id !in ids })
        showToast(if (gone.size == 1) "Prompt deleted" else "${gone.size} prompts deleted") { restorePrompts(list, gone) }
    }

    /** Adds a bundled prompt pack to the board (a no-op when it is already installed). */
    fun installPromptPack(packId: String) = io {
        val pack = promptPackById(packId) ?: return@io
        val list = _prompts.value
        val next = installPack(list, pack, System.currentTimeMillis())
        if (next !== list) writePrompts(next)
    }

    /** Removes the pack's prompts (the ones still marked with its id). Undo puts them back. */
    fun removePromptPack(packId: String) = io {
        val list = _prompts.value
        val gone = list.filter { it.pack == packId }
        if (gone.isEmpty()) return@io
        writePrompts(removePack(list, packId))
        showToast("Pack removed") { restorePrompts(list, gone) }
    }

    /** Puts deleted cards back where they were, keeping any edits made to the other cards since. */
    private fun restorePrompts(original: List<PromptCard>, gone: List<PromptCard>) = io {
        val current = _prompts.value
        val goneIds = gone.map { it.id }.toSet()
        val currentById = current.associateBy { it.id }
        val restored = ArrayList<PromptCard>()
        for (c in original) {
            if (c.id in goneIds) { if (currentById[c.id] == null) restored.add(c) } else currentById[c.id]?.let { restored.add(it) }
        }
        val seen = restored.map { it.id }.toSet()
        restored.addAll(current.filter { it.id !in seen })
        writePrompts(restored)
    }

    fun duplicatePrompt(id: Long) = io {
        val list = _prompts.value
        val at = list.indexOfFirst { it.id == id }
        if (at < 0) return@io
        val src = list[at]
        val copy = src.copy(
            id = nextPromptId(list),
            // An untitled prompt stays untitled; a typed title gets " copy" added.
            title = if (src.title.isBlank()) "" else (src.title + " copy").take(PROMPT_TITLE_MAX),
            pinned = false, archived = false, uses = 0, lastUsed = 0L, pack = "",
            createdAt = System.currentTimeMillis()
        )
        writePrompts(list.toMutableList().apply { add(at + 1, copy) })
        _toast.value = "Prompt duplicated"
    }

    /** Manual order: [delta] -1 moves the prompt up one place, +1 down one (within its pinned / unpinned group). */
    fun movePromptBy(id: Long, delta: Int) = io {
        val moved = movePromptInList(_prompts.value, id, delta)
        if (moved !== _prompts.value) writePrompts(moved)
    }

    /** Counts a successful Copy: feeds the Quick copy strip and the "Most / Recently used" sorts. */
    fun recordPromptCopy(id: Long) = io {
        val now = System.currentTimeMillis()
        writePrompts(_prompts.value.map { if (it.id == id) it.copy(uses = it.uses + 1, lastUsed = now) else it })
    }

    fun removeSlotBooking(id: Long) = io {
        BookingScheduler.cancel(ctx, id)
        repo.deleteBooking(id)
        _bookings.value = repo.bookingsAll()
        _toast.value = "Booking removed"
    }

    /** Records a quiet activity row after a Relay prompt was successfully copied. */
    fun logRelayPrompt(threadId: Long, accountId: Long) = io {
        val thread = repo.threadsAll().firstOrNull { it.id == threadId } ?: return@io
        if (repo.getAccount(accountId) == null) return@io
        repo.addHistory(accountId, System.currentTimeMillis(), thread.title, threadId, "THREAD_RELAY")
        refreshHistory()
    }

    /** Logs a deliberate Ledger continuation or handoff choice against its target account. */
    fun logThreadAction(threadId: Long, accountId: Long, choice: String) = io {
        val thread = repo.threadsAll().firstOrNull { it.id == threadId } ?: return@io
        val account = repo.getAccount(accountId) ?: return@io
        repo.addHistory(accountId, System.currentTimeMillis(), thread.title, threadId, "THREAD_$choice")
        refreshHistory()
        _toast.value = if (choice == "HANDOFF") "Handoff selected" else "Thread continued"
    }

    fun pinHistory(id: Long, pinned: Boolean) = io {
        repo.pinHistory(id, pinned)
        refreshHistory()
    }

    fun linkHistory(id: Long, threadId: Long?) = io {
        repo.linkHistory(id, threadId)
        refreshHistory()
    }

    fun clearHistory(accountId: Long?) = io {
        if (accountId == null) {
            val checkInThreadIds = repo.threadsAll().filter { it.source == ThreadSource.CHECK_IN }.map { it.id }.toSet()
            repo.bookingsAll().filter { it.done || it.threadId in checkInThreadIds }.forEach { BookingScheduler.cancel(ctx, it.id) }
        }
        repo.clearHistory(accountId)
        refreshAccounts()
        refreshHistory()
        _toast.value = "History cleared"
    }

    // ---- import / export ------------------------------------------------------------------

    fun importText(text: String) = io {
        if (LedgerRepository.isDemoActive()) {
            _toast.value = "Not available in demo mode"
            return@io
        }
        if (isProjectsCsv(text)) {
            val imported = projectsCsvToJson(text, _accounts.value.associate { it.name to it.id })
            if (imported == null) {
                _toast.value = "No valid Projects rows found"
            } else {
                repo.saveProjectsJson(imported)
                _toast.value = "Imported Projects"
            }
            return@io
        }
        val rows = rowsToImport(parseTable(text))
        if (rows.isEmpty()) {
            _toast.value = "No accounts found. Each line needs an email."
            return@io
        }
        val wasEmpty = repo.accounts().isEmpty()
        val known = repo.accounts().map { it.email.lowercase() }.toMutableSet()
        var added = 0
        var skipped = 0
        for (r in rows) {
            if (!known.add(r.email.lowercase())) {
                skipped++
                continue
            }
            val importedId = repo.insert(
                Account(
                    id = 0L, name = r.name, email = r.email, group = r.group,
                    note = r.note, active = r.active, provider = r.provider,
                    lastTask = splitTask(r.lastTask).second, taskTitle = splitTask(r.lastTask).first,
                    resetAt = r.resetAt, limited = r.resetAt > 0L && r.limited, quietAlerts = r.quietAlerts,
                    plan = r.plan, budget = r.budget, billingDay = r.billingDay
                )
            )
            added++
            if (importedId > 0) {
                logActivity(importedId, "ACCOUNT_ADDED", "Account added by import")
                repo.getAccount(importedId)?.let { RenewalScheduler.sync(ctx, it) }
            }
        }
        if (added > 0) firstAccountSwitchesToMyOrder(wasEmpty)
        refreshAccounts()
        refreshHistory()
        _toast.value = if (skipped > 0) "Imported $added · skipped $skipped duplicates" else "Imported $added accounts"
        if (added > 0 && !isPro.value && ProLimits.overFree(repo.accounts())) {
            _toast.value = _toast.value + " · Adding more needs Pro"
        }
    }

    fun projectsCsv(): String {
        if (LedgerRepository.isDemoActive()) {
            _toast.value = "Not available in demo mode"
            return ""
        }
        return projectsJsonToCsv(repo.projectsJson(), _accounts.value.associate { it.id to it.name })
    }

    fun accountsCsv(): String {
        if (LedgerRepository.isDemoActive()) {
            _toast.value = "Not available in demo mode"
            return ""
        }
        return accountsToCsv(_accounts.value, _exportExtras.value, System.currentTimeMillis())
    }

    fun historyCsv(): String {
        if (LedgerRepository.isDemoActive()) {
            _toast.value = "Not available in demo mode"
            return ""
        }
        return historyToCsv(_history.value, _accounts.value)
    }

    /** CSV of the Ledger entries currently listed (same writer as Export history). Blocked in demo mode. */
    fun ledgerCsv(entries: List<HistoryEntry>): String {
        if (LedgerRepository.isDemoActive()) {
            _toast.value = "Not available in demo mode"
            return ""
        }
        return historyToCsv(entries, _accounts.value)
    }

    // ---- backup & restore -------------------------------------------------------------------

    /** The password chosen for the next backup; kept only until the picker answers. */
    fun setBackupPassword(pw: CharArray) {
        backupPassword?.fill('\u0000')
        backupPassword = pw
    }

    fun cancelBackup() {
        backupPassword?.fill('\u0000')
        backupPassword = null
    }

    /** Uploads an encrypted backup to the app's private Google Drive space (password set via [setBackupPassword]). */
    fun driveBackup(token: String) {
        if (LedgerRepository.isDemoActive()) {
            cancelBackup()
            _toast.value = "Not available in demo mode"
            return
        }
        val pw = backupPassword
        if (pw == null) {
            _toast.value = "Backup failed. Set a password first."
            return
        }
        if (!_backupBusy.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repoMutex.withLock {
                    if (LedgerRepository.isDemoActive()) {
                        _toast.value = "Not available in demo mode"
                        return@withLock
                    }
                    val startedAt = System.currentTimeMillis()
                    val bytes = LedgerBackup.build(LedgerRepository.get(ctx).snapshot(includeProjects = prefs.includeProjects), startedAt, pw)
                    DriveBackup.upload(token, bytes)
                    prefs.lastDriveBackupAt = startedAt
                    _lastDriveBackup.value = startedAt
                    _toast.value = "Backed up to Google Drive"
                }
            } catch (e: Exception) {
                _toast.value = "Drive backup failed. Check your connection and try again."
            } catch (e: OutOfMemoryError) {
                _toast.value = "Backup failed: not enough memory"
            } finally {
                cancelBackup()
                _backupBusy.value = false
            }
        }
    }

    /** Downloads the Drive backup and hands it to the normal restore flow (password, preview, confirm). */
    fun driveRestoreFetch(token: String) {
        if (LedgerRepository.isDemoActive()) {
            _toast.value = "Not available in demo mode"
            return
        }
        if (!_backupBusy.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bytes = DriveBackup.download(token)
                if (bytes == null) {
                    _toast.value = "No backup found in Google Drive yet"
                } else {
                    repoMutex.withLock {
                        if (LedgerRepository.isDemoActive()) return@withLock
                        if (!BackupCrypto.looksEncrypted(bytes)) throw BackupException("That isn't a valid backup file")
                        pendingFile = bytes
                        _restorePasswordError.value = null
                        _restoreNeedsPassword.value = true
                    }
                }
            } catch (e: BackupException) {
                _toast.value = e.message ?: "Couldn't read that backup"
            } catch (e: Exception) {
                _toast.value = "Couldn't get your backup from Google Drive"
            } catch (e: OutOfMemoryError) {
                _toast.value = "That backup is too large to restore"
            } finally {
                _backupBusy.value = false
            }
        }
    }

    /** Writes an encrypted backup to the file the user picked. The "last backup" time only moves on success. */
    fun backupTo(uri: Uri) {
        if (LedgerRepository.isDemoActive()) {
            cancelBackup()
            _toast.value = "Not available in demo mode"
            return
        }
        val pw = backupPassword
        if (pw == null) {
            _toast.value = "Backup failed. Set a password first."
            return
        }
        if (!_backupBusy.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repoMutex.withLock {
                    if (LedgerRepository.isDemoActive()) {
                        _toast.value = "Not available in demo mode"
                        return@withLock
                    }
                    val startedAt = System.currentTimeMillis()
                    val bytes = LedgerBackup.build(LedgerRepository.get(ctx).snapshot(includeProjects = prefs.includeProjects), startedAt, pw)
                    LedgerBackup.writeFile(ctx, uri, bytes)
                    prefs.lastBackupAt = startedAt
                    _lastBackup.value = startedAt
                    _toast.value = "Encrypted backup saved"
                }
            } catch (e: Exception) {
                _toast.value = "Backup failed. Try another location."
            } catch (e: OutOfMemoryError) {
                _toast.value = "Backup failed: not enough memory"
            } finally {
                cancelBackup()
                _backupBusy.value = false
            }
        }
    }

    /** Opens a locally scheduled backup through the same encrypted restore checks as a picked file. */
    fun previewRestoreLocal(file: File) {
        if (LedgerRepository.isDemoActive()) {
            _toast.value = "Not available in demo mode"
            return
        }
        if (!file.isFile || file.length() !in 1..(48L * 1024 * 1024)) {
            _toast.value = "That automatic backup is missing or too large"
            return
        }
        if (!_backupBusy.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repoMutex.withLock {
                    if (LedgerRepository.isDemoActive()) return@withLock
                    val bytes = file.readBytes()
                    if (!BackupCrypto.looksEncrypted(bytes)) throw BackupException("That isn't a valid backup file")
                    pendingFile = bytes
                    _restorePasswordError.value = null
                    _restoreNeedsPassword.value = true
                }
            } catch (e: BackupException) {
                _toast.value = e.message ?: "Couldn't read that backup"
            } catch (_: Exception) {
                _toast.value = "Couldn't read that automatic backup"
            } finally {
                _backupBusy.value = false
            }
        }
    }

    /** Reads the picked file; if it is a ledger backup, asks for its password next. */
    fun previewRestore(uri: Uri) {
        if (LedgerRepository.isDemoActive()) {
            _toast.value = "Not available in demo mode"
            return
        }
        if (!_backupBusy.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repoMutex.withLock {
                    if (LedgerRepository.isDemoActive()) {
                        _toast.value = "Not available in demo mode"
                        return@withLock
                    }
                    pendingFile = LedgerBackup.readFile(ctx, uri)
                    _restorePasswordError.value = null
                    _restoreNeedsPassword.value = true
                }
            } catch (e: BackupException) {
                _toast.value = e.message ?: "Couldn't read that file"
            } catch (e: Exception) {
                _toast.value = "Couldn't read that file"
            } catch (e: OutOfMemoryError) {
                _toast.value = "That file is too large to restore"
            } finally {
                _backupBusy.value = false
            }
        }
    }

    /** Decrypts and checks the file; nothing is changed until the user confirms the replace dialog. */
    fun unlockRestore(pw: CharArray) {
        if (LedgerRepository.isDemoActive()) {
            pw.fill('\u0000')
            _toast.value = "Not available in demo mode"
            cancelRestore()
            return
        }
        val file = pendingFile ?: return
        if (!_backupBusy.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val data = LedgerBackup.open(file, pw)
                pendingRestore = data
                pendingFile = null
                _restoreNeedsPassword.value = false
                _restorePasswordError.value = null
                _restorePreview.value = RestorePreview(data.accounts.size, data.history.size, data.createdAt)
            } catch (e: BackupException) {
                _restorePasswordError.value = e.message ?: "Couldn't open that backup"
            } catch (e: Exception) {
                _restorePasswordError.value = "Couldn't open that backup"
            } catch (e: OutOfMemoryError) {
                _restorePasswordError.value = "That backup is too large to open"
            } finally {
                pw.fill('\u0000')
                _backupBusy.value = false
            }
        }
    }

    fun cancelRestore() {
        pendingRestore = null
        pendingFile = null
        _restoreNeedsPassword.value = false
        _restorePasswordError.value = null
        _restorePreview.value = null
    }

    /** Replaces all current data with the checked backup. All or nothing. */
    fun confirmRestore() {
        if (LedgerRepository.isDemoActive()) {
            _toast.value = "Not available in demo mode"
            cancelRestore()
            return
        }
        val data = pendingRestore ?: return
        pendingRestore = null
        _restorePreview.value = null
        if (!_backupBusy.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repoMutex.withLock {
                    if (LedgerRepository.isDemoActive()) {
                        _toast.value = "Not available in demo mode"
                        return@withLock
                    }
                    val realRepo = LedgerRepository.get(ctx)
                    val old = realRepo.accounts()
                    val oldBookings = realRepo.bookingsAll()
                    val newPhotos = ArrayList<String>()
                    val ok = try {
                        val restored = data.accounts.map { b ->
                            val path = b.photoBytes?.let { PhotoStore.restore(ctx, b.account.id, it, false) }.orEmpty()
                            if (path.isNotEmpty()) newPhotos.add(path)
                            // A chosen animal is kept as text; only gallery photos are files.
                            b.account.copy(photo = path.ifEmpty { b.account.photo.takeIf { isGeneratedPhoto(it) }.orEmpty() })
                        }
                        realRepo.replaceAll(restored, data.history, data.groups, data.models, data.lastExpanded, data.threads, data.checkpoints, data.bookings, data.projectsJson)
                        true
                    } catch (e: Exception) {
                        newPhotos.forEach { PhotoStore.delete(it) }
                        false
                    }
                    if (ok) {
                        oldBookings.forEach { BookingScheduler.cancel(ctx, it.id) }
                        old.forEach { a ->
                            ReminderScheduler.cancel(ctx, a.id)
                            RenewalScheduler.cancel(ctx, a.id)
                            NotificationManagerCompat.from(ctx).cancel(NotificationHelper.notifId(a.id))
                            if (a.photo !in newPhotos) PhotoStore.delete(a.photo)
                        }
                        realRepo.accounts().forEach { account ->
                            RenewalScheduler.sync(ctx, account)
                            ReminderScheduler.sync(ctx, account)
                        }
                        BookingScheduler.syncAll(ctx)
                        NotificationHelper.refreshGroupSummary(ctx)
                        _sheets.value = emptyList()
                        _filter.value = ListFilter()
                        _reorder.value = false
                        reload()
                        _toast.value = "Restored ${data.accounts.size} accounts"
                    } else {
                        _toast.value = "Restore failed. Your current data is unchanged."
                    }
                }
            } finally {
                _backupBusy.value = false
            }
        }
    }

    // ---- settings -------------------------------------------------------------------------

    fun setTheme(mode: ThemeMode) {
        prefs.theme = mode
        _theme.value = mode
    }

    fun setSort(mode: SortMode) {
        prefs.sortChosen = true
        prefs.sort = mode
        _sort.value = mode
    }

    /**
     * A new install starts on Default while the list is empty. The first account added (or imported)
     * switches it to My order once: registration order, first registered on top. Moving cards up and
     * down in reorder mode keeps it My order. A sort the person picked, or an app that already had
     * accounts, is never touched.
     */
    private fun firstAccountSwitchesToMyOrder(wasEmpty: Boolean) {
        if (!wasEmpty || LedgerRepository.isDemoActive() || prefs.sortChosen) return
        prefs.sortChosen = true
        if (_sort.value == SortMode.DEFAULT) {
            prefs.sort = SortMode.MANUAL
            _sort.value = SortMode.MANUAL
        }
    }

    fun setShowUpNext(enabled: Boolean) {
        prefs.showUpNext = enabled
        _showUpNext.value = enabled
    }

    fun setPowerSave(enabled: Boolean) {
        prefs.powerSave = enabled
        _powerSave.value = enabled
        PowerSave.on = enabled
    }

    fun setNoTaskStrip(enabled: Boolean) {
        prefs.noTaskStrip = enabled
        _noTaskStrip.value = enabled
    }

    /** Window length in minutes; snapped to 10-minute steps within 10..720 before it is stored. */
    fun setCycleMinutes(minutes: Int) {
        val m = snapWindowMinutes(minutes)
        val old = _cycle.value
        prefs.cycleMinutes = m
        _cycle.value = m
        if (old != m) io {
            repo.accounts().filter { it.provider !in _providerWindows.value }.forEach {
                logActivity(it.id, "WINDOW_CHANGED", "Default window: $old → $m minutes")
            }
            refreshHistory()
        }
    }

    // ---- appearance, haptics, export option ------------------------------------------------

    fun setFontScale(value: Float) {
        prefs.fontScale = value
        _appearance.value = _appearance.value.copy(fontScale = prefs.fontScale)
    }

    fun setAccent(pick: AccentPick) {
        prefs.accent = pick
        var a = _appearance.value.copy(accent = pick)
        if (!a.separateContent) {
            // One shared accent: the content colours follow it.
            prefs.contentAccent = pick
            a = a.copy(contentAccent = pick)
        }
        _appearance.value = a
    }

    fun setTrueBlack(on: Boolean) {
        prefs.trueBlack = on
        _appearance.value = _appearance.value.copy(trueBlack = on)
    }

    fun setTransparency(value: Float) {
        prefs.transparency = value
        _appearance.value = _appearance.value.copy(transparency = prefs.transparency)
    }

    private fun applyAppearance(a: Appearance) {
        prefs.fontScale = a.fontScale
        prefs.accent = a.accent
        prefs.contentAccent = a.contentAccent
        prefs.transparency = a.transparency
        prefs.separateContent = a.separateContent
        _appearance.value = a.copy(fontScale = prefs.fontScale, transparency = prefs.transparency)
    }

    /** Text size, accents and transparency back to defaults (the dark / true black choice stays). */
    fun resetAppearance() {
        val before = _appearance.value
        applyAppearance(Appearance(trueBlack = before.trueBlack, glassTint = before.glassTint))
        showToast("Appearance reset", undo = { applyAppearance(before) })
    }

    // ---- card contents (what each account card shows) ----------------------------------------

    private fun saveToggles(s: CardTogglesState) {
        prefs.globalToggles = s.global.mask
        prefs.groupToggles = s.perGroup.mapValues { it.value.mask }
        _cardToggles.value = s
    }

    /** Global switch: applies to every group that has not been set from its own menu. */
    fun setGlobalToggle(part: CardPart, on: Boolean) {
        val s = _cardToggles.value
        saveToggles(s.copy(global = s.global.with(part, on)))
    }

    /** Per-group switch; the group starts from what it shows now, so only this one part changes. */
    fun setGroupToggle(group: String, part: CardPart, on: Boolean) {
        val key = group.trim().lowercase()
        if (key.isEmpty()) return
        val s = _cardToggles.value
        saveToggles(s.copy(perGroup = s.perGroup + (key to s.forGroup(key).with(part, on))))
    }

    /** Puts a group back on the global setting. */
    fun clearGroupToggles(group: String) {
        val s = _cardToggles.value
        saveToggles(s.copy(perGroup = s.perGroup - group.trim().lowercase()))
    }

    fun setExportExtras(on: Boolean) {
        prefs.exportExtras = on
        _exportExtras.value = on
    }

    fun setIncludeProjects(on: Boolean) {
        prefs.includeProjects = on
        _includeProjects.value = on
    }

    // --- LogoKit logos ---------------------------------------------------------------------

    /**
     * Applies [change] to the logo settings. With [dropCache] the cached logos are wiped first and the
     * epoch is bumped in the same step, so every visible logo reloads with the new settings and nothing
     * downloaded under the old key can come back.
     */
    private fun applyLogoConfig(dropCache: Boolean, retryMisses: Boolean = false, change: (LogoConfig) -> LogoConfig) {
        io {
            if (dropCache) LogoStore.clear() else if (retryMisses) LogoStore.forgetMisses()
            _logoConfig.update { cur ->
                val next = change(cur)
                if (dropCache || retryMisses) next.copy(epoch = cur.epoch + 1) else next
            }
        }
    }

    /**
     * Saves a new key for [source] (blank removes it). Saved logos are KEPT, they do not depend on the key;
     * only "no logo" answers and back-offs are forgotten so the new key gets a fresh try.
     */
    fun setLogoToken(source: LogoSource, raw: String) {
        val token = raw.trim()
        if (source == LogoSource.LOGODEV) prefs.logoDevToken = token else prefs.logoKitToken = token
        applyLogoConfig(dropCache = false, retryMisses = true) {
            if (source == LogoSource.LOGODEV) it.copy(devToken = token) else it.copy(kitToken = token)
        }
        showToast(if (token.isEmpty()) "${source.label} key removed" else "${source.label} key saved")
    }

    /** Switches the remote provider. Caches are per provider, so nothing needs to be wiped. */
    fun setLogoSource(source: LogoSource) {
        prefs.logoSource = source.id
        applyLogoConfig(dropCache = false) { it.copy(source = source) }
    }

    /** Pins [provider] to its embedded logo (on) or lets it use the remote logo again (off). */
    fun setLogoEmbedded(provider: Provider, on: Boolean) {
        val next = _logoConfig.value.embedded.let { if (on) it + provider.name else it - provider.name }
        prefs.logoEmbedded = LogoDomains.serializeSet(next)
        _logoConfig.update { it.copy(embedded = next) }
    }

    fun setLogoEnabled(on: Boolean) {
        prefs.logoKitEnabled = on
        applyLogoConfig(dropCache = false) { it.copy(enabled = on) }
    }

    /** The user's explicit delete: removes the saved logos (memory + disk); they are fetched again when shown. */
    fun refreshLogos() {
        applyLogoConfig(dropCache = true) { it }
        showToast("Downloaded logos deleted")
    }

    /**
     * Sets the domain used for [provider]'s logo. Blank, or the built-in domain, removes the override.
     * Returns false (and changes nothing) when [raw] is not a usable domain.
     */
    fun setLogoDomain(provider: Provider, raw: String): Boolean {
        val domain = LogoDomains.normalize(raw)
        if (raw.isNotBlank() && domain.isEmpty()) return false
        val next = LinkedHashMap(_logoConfig.value.custom)
        if (domain.isEmpty() || domain == provider.domain) next.remove(provider.name) else next[provider.name] = domain
        prefs.logoDomains = LogoDomains.serializeCustom(next)
        _logoConfig.update { it.copy(custom = next) }
        return true
    }

    /** Creates a group and moves the chosen accounts into it. */
    fun createGroup(name: String, description: String, memberIds: Set<Long>) = io {
        val n = cleanName(name)
        if (!repo.addGroup(n, description)) {
            _toast.value = "A group named $n already exists"
            return@io
        }
        val stored = repo.groups().firstOrNull { it.name.equals(n, true) }?.name ?: n
        if (memberIds.isNotEmpty()) repo.setGroup(memberIds, stored)
        _groups.value = repo.groups()
        refreshAccounts()
        _toast.value = "Created group $stored"
    }

    fun setGroupSort(mode: GroupSort) {
        prefs.groupSort = mode
        _groupSort.value = mode
    }

    /** Saves name, description and exact membership of an existing group. */
    fun updateGroup(old: String, name: String, description: String, memberIds: Set<Long>) = io {
        val n = cleanName(name)
        if (!repo.updateGroup(old, n, description, memberIds)) {
            _toast.value = "A group named $n already exists"
            return@io
        }
        val s = _cardToggles.value
        val oldKey = old.trim().lowercase()
        val mine = s.perGroup[oldKey]
        if (mine != null && !oldKey.equals(n.trim(), true)) {
            saveToggles(s.copy(perGroup = s.perGroup - oldKey + (n.trim().lowercase() to mine)))
        }
        refreshAccounts()
        _toast.value = "Saved $n"
    }

    /** Deletes a group; its accounts stay and become ungrouped. */
    fun deleteGroup(name: String) = io {
        repo.deleteGroup(name)
        clearGroupToggles(name)
        refreshAccounts()
        _toast.value = "Deleted group $name"
    }

    /** Moves a group one step up (-1) or down (+1) in the manual order. */
    fun moveGroup(name: String, delta: Int) = io {
        val names = repo.groups().map { it.name }.toMutableList()
        val from = names.indexOfFirst { it.equals(name, true) }
        val to = from + delta
        if (from < 0 || to !in names.indices) return@io
        names.add(to, names.removeAt(from))
        repo.saveGroupOrder(names)
        _groups.value = repo.groups()
    }

    // ---- plan / budget and grouped layout ----------------------------------------------------

    /** Free accounts never keep a budget, so switching to FREE clears it. */
    fun setPlan(id: Long, plan: Plan) = io {
        val a = repo.getAccount(id) ?: return@io
        if (a.plan == plan) return@io
        val updated = a.copy(plan = plan, budget = if (plan == Plan.FREE) null else a.budget)
        repo.update(updated)
        logActivity(id, "PLAN_CHANGED", "Plan: ${a.plan.name} → ${plan.name}")
        RenewalScheduler.sync(ctx, updated)
        refreshAccounts()
        refreshHistory()
    }

    /** Billing day is optional and valid only from 1 through 31. */
    fun setBillingDay(id: Long, day: Int?) = io {
        if (day != null && day !in 1..31) { _toast.value = "Billing day must be 1 to 31"; return@io }
        val a = repo.getAccount(id) ?: return@io
        if (a.plan != Plan.PAID || a.billingDay == day) return@io
        val updated = a.copy(billingDay = day)
        repo.update(updated)
        logActivity(id, "PLAN_CHANGED", "Billing day: ${a.billingDay ?: "None"} → ${day ?: "None"}")
        RenewalScheduler.sync(ctx, updated)
        refreshAccounts()
        refreshHistory()
    }

    /** Ignored for FREE accounts; null clears the budget. */
    fun setBudget(id: Long, budget: Double?) = io {
        val a = repo.getAccount(id) ?: return@io
        if (a.plan != Plan.PAID || a.budget == budget) return@io
        val updated = a.copy(budget = budget)
        repo.update(updated)
        logActivity(id, "PLAN_CHANGED", "Budget: ${a.budget ?: "None"} → ${budget ?: "None"}")
        RenewalScheduler.sync(ctx, updated)
        refreshAccounts()
        refreshHistory()
    }

    /**
     * Saves a new order for the members of one group (Groups tab, hold-and-drag or the Move
     * up / Move down actions). [orderedIds] must be exactly that group's current members;
     * anything else is ignored. The members swap places only among the list slots the group
     * already occupies, so no account changes group and every other account keeps its place.
     */
    fun commitGroupOrder(group: String, orderedIds: List<Long>) {
        val list = _accounts.value
        val slots = list.indices.filter { list[it].group.equals(group, true) }
        if (slots.size != orderedIds.size || slots.map { list[it].id }.toSet() != orderedIds.toSet()) return
        val byId = list.associateBy { it.id }
        val out = list.toMutableList()
        slots.forEachIndexed { i, slot -> out[slot] = byId.getValue(orderedIds[i]) }
        if (out.map { it.id } == list.map { it.id }) return
        _accounts.value = out
        io { repo.savePositions(out.map { it.id }) }
    }

    /** After drag and drop: new order and (possibly changed) groups, saved together. */
    fun commitLayout(list: List<Account>) {
        _accounts.value = list
        io {
            repo.saveLayout(list)
            _groups.value = repo.groups()
        }
    }
}

/** Order here = order in the nav bar. */
enum class MainTab { ACCOUNTS, LEDGER, PROMPTS, PROJECTS, SETTINGS }

/**
 * One choice of the selector under the dial: "All" ([provider] = null) or one AI / LLM service. The
 * choices follow the Provider list, so every supported service is selectable. "Other" is not a service.
 */
data class LlmFilter(val provider: Provider?) {
    val label: String get() = provider?.label ?: "All"

    companion object {
        val ALL = LlmFilter(null)
        val entries: List<LlmFilter> =
            listOf(ALL) + Provider.entries.filter { it != Provider.OTHER }.map { LlmFilter(it) }
    }
}

/**
 * One account's reset window on the 24h dial. Angles are degrees clockwise from the TOP
 * (00:00 = 0, 06:00 = 90, 12:00 = 180, 18:00 = 270), matching the reference image.
 * For Canvas.drawArc use startAngle = startDeg - 90f.
 */
data class DialArc(
    val account: Account,
    val startDeg: Float,
    val sweepDeg: Float,
    val ready: Boolean
)

/**
 * One row of the selector list. [total] = every account of that service (also "not in use" ones),
 * [ready] / [cooling] only count the in-use ones, i.e. exactly what the dial shows for that filter.
 */
data class LlmStat(
    val total: Int,
    val ready: Int,
    val cooling: Int,
    /** Soonest reset among this service's in-use accounts that are still cooling; null when none is cooling. */
    val nextReadyAt: Long? = null
) {
    val inUse: Int get() = ready + cooling
}

data class ResetSummary(
    val now: Long,
    val readyCount: Int,
    val coolingCount: Int,
    val nextReadyTime: Long?,
    val arcs: List<DialArc>,
    /** In-use accounts per filter. */
    val counts: Map<LlmFilter, Int>,
    /** Connected / ready / cooling accounts per filter, for the selector list. */
    val stats: Map<LlmFilter, LlmStat> = emptyMap()
) {
    companion object {
        val EMPTY = ResetSummary(0L, 0, 0, null, emptyList(), emptyMap())
    }
}

fun dialAngle(ms: Long): Float = (hourOf(ms) * 60 + minuteOf(ms)) / 1440f * 360f

/** Window = [resetAt - cycle, resetAt]. Accounts without a reset time have no arc; "not in use" accounts are skipped. */
fun buildResetSummary(
    accounts: List<Account>, filter: LlmFilter, cycleMinutes: Int, now: Long,
    overrides: Map<Provider, Int> = emptyMap()
): ResetSummary {
    val inUse = accounts.filter { it.active }
    val counts = LlmFilter.entries.associateWith { f ->
        if (f.provider == null) inUse.size else inUse.count { it.provider == f.provider }
    }
    val stats = LlmFilter.entries.associateWith { f ->
        val all = if (f.provider == null) accounts else accounts.filter { it.provider == f.provider }
        val live = all.filter { it.active }
        val cool = live.count { it.isWaiting(now) }
        LlmStat(
            total = all.size,
            ready = live.size - cool,
            cooling = cool,
            nextReadyAt = live.filter { it.resetAt > now }.minOfOrNull { it.resetAt }
        )
    }
    val shown = filter.provider?.let { p -> inUse.filter { it.provider == p } } ?: inUse
    val cooling = shown.filter { it.isWaiting(now) }
    val arcs = shown.filter { it.resetAt > 0L }.map { a ->
        val window = windowFor(a, cycleMinutes, overrides)
        DialArc(
            account = a,
            startDeg = dialAngle(a.resetAt - window * MINUTE_MS),
            sweepDeg = window * 0.25f,
            ready = a.isReady(now)
        )
    }
    return ResetSummary(
        now = now,
        readyCount = shown.size - cooling.size,
        coolingCount = cooling.size,
        nextReadyTime = cooling.filter { it.resetAt > now }.minOfOrNull { it.resetAt },
        arcs = arcs,
        counts = counts,
        stats = stats
    )
}
