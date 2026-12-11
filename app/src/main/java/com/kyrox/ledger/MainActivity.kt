package com.kyrox.ledger

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.graphics.Color
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    /** False until the user passes the welcome page (Google sign-in is optional). */
    private var welcomeDone by mutableStateOf(false)
    private var signInError by mutableStateOf<String?>(null)
    private var signingIn by mutableStateOf(false)
    // Demo mode shows the login page first (fake, no Google call), then the demo accounts. Cleared when demo ends.
    private var demoLoginPending by mutableStateOf(false)

    private var driveCallback: ((String?) -> Unit)? = null
    private val driveConsent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val cb = driveCallback
        driveCallback = null
        cb?.invoke(DriveBackup.tokenFromConsent(this, res.data))
    }

    /** Gets a Google Drive access token (showing Google's consent screen the first time); null on failure. */
    fun withDriveToken(onToken: (String?) -> Unit) {
        DriveBackup.authorize(this, Prefs(this).googleEmail) { auth ->
            val consent = auth?.consent
            when {
                auth == null -> onToken(null)
                auth.token != null -> onToken(auth.token)
                consent != null -> {
                    driveCallback = onToken
                    runCatching { driveConsent.launch(IntentSenderRequest.Builder(consent).build()) }
                        .onFailure { driveCallback = null; onToken(null) }
                }
                else -> onToken(null)
            }
        }
    }

    /** Google sign-in, used by the welcome page and by Settings. Saves the account on success. */
    fun startGoogleSignIn(onDone: (GoogleAuth.Outcome) -> Unit) {
        lifecycleScope.launch {
            val r = GoogleAuth.signIn(this@MainActivity)
            if (r is GoogleAuth.Outcome.Success) {
                val pr = Prefs(this@MainActivity)
                pr.googleEmail = r.account.email
                pr.googleName = r.account.name
                pr.welcomeDone = true
                welcomeDone = true
            }
            onDone(r)
        }
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            requestExactAlarmIfNeeded()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        // Crashing as it starts: show the report first and start the app only once it is dismissed.
        // Any other crash is kept for Settings > Developer.
        val crash = if (CrashLog.justCrashed(this)) CrashLog.read(this) else null
        if (crash != null) {
            setContentView(FrameLayout(this).apply { setBackgroundColor(Color.BLACK) })
            CrashLog.showReport(this, crash) { recreate() }
            return
        }
        welcomeDone = Prefs(this).welcomeDone
        // Decides whether this process starts locked, before anything is drawn.
        AppLock.load(this)
        enableEdgeToEdge()
        NotificationHelper.ensureChannel(this)

        // Two stacked Compose views, like the dialer's views: the nav bar and sheets sit in
        // the top one and blur the bottom one (the pages) live.
        val root = FrameLayout(this)
        val content = ComposeView(this).apply {
            setContent {
                val theme by vm.theme.collectAsState()
                val appearance by vm.appearance.collectAsState()
                // Auto resolves against the phone's current light/dark setting; keep the system bars in step.
                val dark = theme.resolved() != ThemeMode.LIGHT
                LaunchedEffect(dark) { applySystemBars(dark) }
                val demoOn by vm.demoMode.collectAsState()
                val demoSwitching by vm.demoSplash.collectAsState()
                LaunchedEffect(demoOn) { demoLoginPending = demoOn && Prefs(this@MainActivity).demoLoginPage }
                // Wait for the demo switching splash to finish, then show the login page.
                val demoLogin = demoOn && demoLoginPending && demoSwitching == null
                LedgerTheme(theme, appearance) {
                    if (welcomeDone && !demoLogin) {
                        ProvideLogoConfig(vm) { ContentLayer(vm) }
                    } else if (demoLogin) {
                        SignInScreen(
                            loading = false,
                            error = null,
                            onContinueWithGoogle = { demoLoginPending = false },
                            onSkip = { demoLoginPending = false }
                        )
                    } else {
                        SignInScreen(
                            loading = signingIn,
                            error = signInError,
                            onContinueWithGoogle = {
                                if (!signingIn) {
                                    signingIn = true
                                    signInError = null
                                    startGoogleSignIn { r ->
                                        signingIn = false
                                        if (r is GoogleAuth.Outcome.Failed) signInError = r.message
                                    }
                                }
                            },
                            onSkip = {
                                Prefs(this@MainActivity).welcomeDone = true
                                welcomeDone = true
                            }
                        )
                    }
                }
            }
        }
        val overlay = ComposeView(this).apply {
            setContent {
                val theme by vm.theme.collectAsState()
                val appearance by vm.appearance.collectAsState()
                val demoOn by vm.demoMode.collectAsState()
                val demoSwitching by vm.demoSplash.collectAsState()
                val demoLogin = demoOn && demoLoginPending && demoSwitching == null
                LedgerTheme(theme, appearance) { if (welcomeDone && !demoLogin) ProvideLogoConfig(vm) { OverlayLayer(vm) } }
            }
        }
        BlurSource.view = content
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        root.addView(content, FrameLayout.LayoutParams(match, match))
        root.addView(overlay, FrameLayout.LayoutParams(match, match))
        // Opening splash: on top of everything, once per app process, and gone after about 1.4 seconds.
        if (LaunchSplashGate.shouldPlay(savedInstanceState)) {
            val splash = ComposeView(this)
            splash.setContent { LaunchSplash { root.post { root.removeView(splash) } } }
            root.addView(splash, FrameLayout.LayoutParams(match, match))
        }
        // The app lock cover goes on top of everything, the opening splash included.
        val lockLayer = ComposeView(this).apply {
            setContent {
                val theme by vm.theme.collectAsState()
                val appearance by vm.appearance.collectAsState()
                LedgerTheme(theme, appearance) { AppLockLayer() }
            }
        }
        root.addView(lockLayer, FrameLayout.LayoutParams(match, match))
        setContentView(root)

        // While locked, screen readers must not be able to walk into the app underneath.
        lifecycleScope.launch {
            snapshotFlow { AppLock.locked }.collect { isLocked ->
                val mode = if (isLocked) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                content.importantForAccessibility = mode
                overlay.importantForAccessibility = mode
            }
        }
        // Blank recent-apps preview follows the lock settings.
        lifecycleScope.launch {
            snapshotFlow { AppLock.enabled to AppLock.hideInRecents }.collect {
                AppLock.applyRecentsPrivacy(this@MainActivity)
            }
        }

        handleIntent(intent)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            requestExactAlarmIfNeeded()
        }
    }

    /** Edge-to-edge bars for the theme that is actually showing (Light, or Dark / True black / Auto-dark). */
    private fun applySystemBars(dark: Boolean) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
            navigationBarStyle = SystemBarStyle.auto(
                Color.argb(0xE6, 0xFF, 0xFF, 0xFF), Color.argb(0x80, 0x1B, 0x1B, 0x1B)
            ) { dark }
        )
    }

    /** Any touch means the page may be scrolling: the glass redraws at full rate (see BlurActivity). */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        BlurActivity.poke()
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onPause() {
        // Recents, another app, screen off: stop competing with the system for the GPU.
        BlurActivity.paused = true
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        BlurActivity.paused = false
        BlurActivity.poke()
        BlurActivity.wake()
        // Pulls in check-ins made from the notification and re-arms alarms.
        vm.reload()
        AppLock.onForegrounded()
    }

    override fun onStop() {
        super.onStop()
        // A rotation or theme change recreates the activity; that is not leaving the app.
        if (!isChangingConfigurations) AppLock.onBackgrounded()
    }

    override fun onDestroy() {
        BlurSource.view = null
        super.onDestroy()
    }

    /** A tapped reset notification carries the account id: open that account's page. */
    private fun handleIntent(intent: Intent?) {
        val shared = if (intent?.action == Intent.ACTION_SEND &&
            (intent.type == "text/plain" || intent.type == null)
        ) intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() else null
        if (!shared.isNullOrBlank()) {
            vm.handleSharedText(shared)
            intent?.removeExtra(Intent.EXTRA_TEXT)
            intent?.action = Intent.ACTION_MAIN
        }
        // Launcher long-press shortcuts. The action is cleared once handled so a rotation or a restore
        // from recents never repeats it (a check-in must not be recorded twice).
        val fromHistory = (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        when (intent?.action) {
            ACTION_SHORTCUT_OPEN_PROMPTS -> {
                if (!fromHistory) vm.selectTab(MainTab.PROMPTS)
                intent?.action = Intent.ACTION_MAIN
            }
            ACTION_SHORTCUT_CHECK_IN_NEXT -> {
                // With app lock on, the shortcut only opens the app; nothing is changed behind the lock.
                if (!fromHistory && !AppLock.enabled) vm.checkInNextPick()
                intent?.action = Intent.ACTION_MAIN
            }
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_LEDGER, false) == true) {
            vm.selectTab(MainTab.LEDGER)
            intent.removeExtra(EXTRA_OPEN_LEDGER)
        }
        val id = intent?.getLongExtra(EXTRA_OPEN, -1L) ?: -1L
        if (id >= 0L) {
            vm.requestOpen(id)
            intent?.removeExtra(EXTRA_OPEN)
        }
    }

    private fun requestExactAlarmIfNeeded() {
        if (Build.VERSION.SDK_INT >= 31) {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!am.canScheduleExactAlarms()) {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                )
            }
        }
    }
}
