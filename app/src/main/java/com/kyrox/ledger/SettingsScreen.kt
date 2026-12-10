package com.kyrox.ledger

import java.io.File

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import android.graphics.Color as AndroidColor
import androidx.compose.runtime.collectAsState
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.app.NotificationManagerCompat

private const val APP_DISPLAY_NAME = "Kyrox Ledger"

private data class AppInfo(val versionName: String, val versionCode: Long)

/** Version string and code of the installed build, read from the package metadata (set in build.gradle.kts). */
@Suppress("DEPRECATION")
private fun readAppInfo(context: Context): AppInfo {
    val pi = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        ?: return AppInfo("unknown", 0L)
    val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    return AppInfo(pi.versionName ?: "unknown", code)
}

/**
 * Accordion card: a tappable header (title, short summary, rotating chevron) and a body that expands and
 * collapses smoothly. Only the open/closed flag lives here (saved across rotation / process restarts);
 * every setting inside keeps reading and writing the same ViewModel state as before.
 */
@Composable
private fun SettingsSection(
    title: String,
    summary: String?,
    startExpanded: Boolean = false,
    /** false = always open: no chevron, the header does nothing when tapped (used by About). */
    collapsible: Boolean = true,
    /** Row icon shown before the title (see SettingsGlyphs.kt). */
    icon: (@Composable () -> Unit)? = null,
    /** true = this row lives inside a [SettingsGroup]: no card of its own, the group draws it. */
    inGroup: Boolean = false,
    /** Divider above the row, for every row of a group except the first. */
    topDivider: Boolean = false,
    /** Small control shown in the header, left of the chevron, only while the section is open (e.g. a reset icon). */
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    var openFlag by rememberSaveable(title) { mutableStateOf(startExpanded) }
    val expanded = !collapsible || openFlag
    val rotation by animateFloatAsState(if (expanded) 90f else 0f, pTween(220), label = "sectionChevron")
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (inGroup) Modifier else Modifier.cardSurface(AppCardShape))
    ) {
        if (topDivider) {
            // Inset to line up with the titles, past the icon.
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 52.dp)
                    .height(HairlineWidth)
                    .background(p.hairline)
            )
        }
        Box(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (collapsible) {
                            Modifier
                                .pressable {
                                    haptic(Haptic.SELECT)
                                    openFlag = !openFlag
                                }
                                .semantics(mergeDescendants = true) {
                                    role = Role.Button
                                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                                }
                        } else Modifier.semantics(mergeDescendants = true) { heading() }
                    )
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) {
                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { icon() }
                    Spacer(Modifier.width(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (summary != null) Text(summary, color = p.faint, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
                }
                if (collapsible) ChevronGlyph(p.faint, size = 14.dp, rotation = rotation)
            }
            // Outside the header row: that row is one merged, tappable node for screen readers.
            if (action != null && expanded) {
                Box(Modifier.align(Alignment.CenterEnd).padding(end = 40.dp)) { action() }
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(pTween(240)) + fadeIn(pTween(240)),
            exit = shrinkVertically(pTween(200)) + fadeOut(pTween(160))
        ) {
            Column(Modifier.fillMaxWidth()) {
                Hairline()
                content()
            }
        }
    }
}

/** One rounded card holding several [SettingsSection] rows, split by thin dividers. */
@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .cardSurface(AppCardShape),
        content = content
    )
}

/**
 * A row inside a [SettingsGroup] that opens something (a dialog) instead of expanding. Same look as a
 * [SettingsSection] header, with a right-pointing chevron. Used where a section would hold only one row.
 */
@Composable
private fun SettingsLinkRow(
    title: String,
    summary: String?,
    icon: @Composable () -> Unit,
    topDivider: Boolean = false,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth()) {
        if (topDivider) {
            Box(Modifier.fillMaxWidth().padding(start = 52.dp).height(HairlineWidth).background(p.hairline))
        }
        Row(
            Modifier
                .fillMaxWidth()
                .pressable(Role.Button, onClick)
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { icon() }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (summary != null) Text(summary, color = p.faint, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
            }
            ChevronGlyph(p.faint, size = 14.dp)
        }
    }
}

/** Small dim heading above a group ("Preferences", "Data", "App"). */
@Composable
private fun GroupLabel(text: String) {
    val p = LocalPalette.current
    Text(
        text, color = p.sub, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 8.dp)
    )
}

/** One theme option: a small preview of the screen in that mode, a check badge when selected, label below. */
@Composable
private fun ThemeTile(mode: ThemeMode, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val shape = AppCardShape
    val lightBg = Color(0xFFF2F2F7)
    val darkBg = Color(0xFF1C1C1E)
    val label = when (mode) { ThemeMode.AUTO -> "Auto"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" }
    Column(
        modifier.pressable(Role.RadioButton, onClick).semantics { this.selected = selected },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.fillMaxWidth().height(64.dp).clip(shape)
                .drawBehind {
                    when (mode) {
                        ThemeMode.LIGHT -> drawRect(lightBg)
                        ThemeMode.DARK -> drawRect(darkBg)
                        ThemeMode.AUTO -> {
                            drawRect(lightBg)
                            val half = Path().apply {
                                moveTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close()
                            }
                            drawPath(half, darkBg)
                        }
                    }
                }
                .then(
                    if (selected) Modifier.border(2.dp, p.accent, shape)
                    else Modifier.hairlineBorder(shape)
                )
        ) {
            val bar = if (mode == ThemeMode.DARK) Color(0xFF48484A) else Color(0xFFC7C7CC)
            Column(Modifier.padding(start = 12.dp, top = 14.dp)) {
                Box(Modifier.width(46.dp).height(5.dp).clip(CircleShape).background(bar))
                Spacer(Modifier.height(6.dp))
                Box(Modifier.width(28.dp).height(5.dp).clip(CircleShape).background(bar))
            }
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(7.dp).size(20.dp).clip(CircleShape).background(p.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.size(11.dp)) {
                        val w = size.width
                        val st = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
                        val check = Path().apply {
                            moveTo(w * 0.1f, w * 0.55f); lineTo(w * 0.4f, w * 0.85f); lineTo(w * 0.92f, w * 0.18f)
                        }
                        drawPath(check, p.onAccent, style = st)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            label, color = if (selected) p.accent else p.sub, fontSize = 13.sp, lineHeight = 17.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

/** One titled paragraph of the Privacy section. */
@Composable
private fun PrivacyItem(title: String, body: String) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp)) {
        Text(title, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(3.dp))
        Text(body, color = p.sub, fontSize = 13.sp, lineHeight = 17.sp)
    }
}

/** Small caption that splits one section into labelled groups. */
@Composable
private fun SubHeader(text: String) {
    val p = LocalPalette.current
    Text(
        text.uppercase(), color = p.faint, fontSize = 11.sp, lineHeight = 14.sp,
        fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 2.dp)
    )
}

/** The saved crash report, with Copy and Clear. */
@Composable
private fun CrashReportDialog(report: String, onCopy: () -> Unit, onClear: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    GlassDialog(
        width = 340.dp,
        onDismissRequest = onDismiss,
        title = { Text("Last crash", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                Text(
                    report, color = p.sub, fontSize = 10.sp, lineHeight = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = onClear) { Text("Clear", color = p.red) }
                TextButton(onClick = onCopy) { Text("Copy", color = p.text, fontWeight = FontWeight.SemiBold) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close", color = p.sub) } }
    )
}

/** Collapsible "how do I get a key?" guide for the selected logo provider. */
@Composable
private fun KeyHelp(source: LogoSource, onOpen: (String) -> Unit) {
    val p = LocalPalette.current
    var open by remember(source) { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        if (open) -90f else 90f, pTween(220, easing = FastOutSlowInEasing), label = "keyHelpChevron"
    )
    val site: String
    val url: String
    val steps: List<String>
    when (source) {
        LogoSource.LOGODEV -> {
            site = "logo.dev"
            url = "https://www.logo.dev"
            steps = listOf(
                "Open logo.dev and create a free account.",
                "In your dashboard, open the API keys page.",
                "Copy the publishable key. It starts with pk_. Do not use the secret key (sk_).",
                "Paste it in the box below and tap Save key."
            )
        }
        LogoSource.LOGOKIT -> {
            site = "logokit.com"
            url = "https://logokit.com"
            steps = listOf(
                "Open logokit.com and create a free account.",
                "In your dashboard, find your API token.",
                "Copy the token.",
                "Paste it in the box below and tap Save key."
            )
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .pressable { open = !open }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "How do I get a key?", color = p.accent, fontSize = 13.sp, lineHeight = 17.sp,
            fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)
        )
        ChevronGlyph(p.faint, rotation = rotation)
    }
    AnimatedVisibility(
        visible = open,
        enter = expandVertically(pTween(240, easing = FastOutSlowInEasing)) + fadeIn(pTween(200)),
        exit = shrinkVertically(pTween(200, easing = FastOutSlowInEasing)) + fadeOut(pTween(120))
    ) {
        Column(Modifier.padding(bottom = 4.dp)) {
            steps.forEachIndexed { i, step ->
                Row(Modifier.padding(bottom = 6.dp)) {
                    Text("${i + 1}.", color = p.sub, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.width(22.dp))
                    Text(step, color = p.sub, fontSize = 13.sp, lineHeight = 17.sp)
                }
            }
            Spacer(Modifier.height(4.dp))
            TintButton("Open $site", { onOpen(url) }, Modifier.fillMaxWidth(), height = 40.dp)
            Spacer(Modifier.height(8.dp))
            Text(
                "Without a key the app still works: it shows its built-in logos and letter badges, " +
                    "and makes no network requests. Free plans have usage limits and may ask you to " +
                    "credit the provider, so check their terms. Menu names on their site can change.",
                color = p.faint, fontSize = 11.sp, lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun NavRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    color: Color? = null,
    /** Replaces the chevron, for rows that perform an action instead of opening a page. */
    trailing: (@Composable () -> Unit)? = null
) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = color ?: p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) Text(subtitle, color = p.faint, fontSize = 12.sp, lineHeight = 16.sp)
        }
        if (trailing != null) trailing() else ChevronGlyph(p.faint)
    }
}

/**
 * Live sample of an account card, drawn by the real [AccountCard] so it always matches the Accounts tab.
 * Reads the accent and the global card switches; taps do nothing and screen readers get one label.
 */
@Composable
private fun CardPreview(toggles: CardToggles) {
    val p = LocalPalette.current
    val now = remember { System.currentTimeMillis() }
    val sample = remember {
        Account(
            id = -1L, name = "Alex Morgan", email = "alex.morgan@example.com",
            resetAt = now + 155 * 60_000L, lastCheckIn = now - 145 * 60_000L,
            taskTitle = "Research brief", lastTask = "Research brief"
        )
    }
    val shape = AppCardShape
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .clip(shape)
            .background(p.insetSurface)
            .hairlineBorder(shape)
            .padding(10.dp)
            .clearAndSetSemantics { contentDescription = "Preview of an account card" }
    ) {
        AccountCard(
            a = sample, now = now, expanded = false, onToggle = {},
            onCheckIn = {}, onCancelCheckIn = {}, onSetTime = {}, onClearTimer = {},
            onDetails = {}, onCopyEmail = {}, onTask = {}, toggles = toggles, previewOnly = true
        )
    }
}

/** The card switches as a two-column checklist of tappable chips (the preview above explains each part). */
@Composable
private fun CardPartChips(toggles: CardToggles, onChange: (CardPart, Boolean) -> Unit) {
    val haptic = rememberHaptic()
    Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CardPart.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { part ->
                    PartChip(part.label, toggles.shows(part), Modifier.weight(1f)) {
                        haptic(Haptic.SELECT)
                        onChange(part, it)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun PartChip(
    label: String, on: Boolean, modifier: Modifier = Modifier,
    role: Role = Role.Checkbox, onDescription: String = "Shown", offDescription: String = "Hidden",
    onChange: (Boolean) -> Unit
) {
    val p = LocalPalette.current
    val shape = AppCardShape
    Row(
        modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(if (on) p.insetSurface else Color.Transparent)
            .hairlineBorder(shape)
            .pressable(role) { onChange(!on) }
            .semantics { stateDescription = if (on) onDescription else offDescription }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (on) p.accent else Color.Transparent)
                .then(if (on) Modifier else Modifier.border(1.5.dp, p.faint, CircleShape)),
            contentAlignment = Alignment.Center
        ) { if (on) CheckGlyph(p.onAccent) }
        Spacer(Modifier.width(8.dp))
        Text(
            label, color = if (on) p.text else p.sub, fontSize = 13.sp, lineHeight = 17.sp,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * A folded group of settings inside an open [SettingsSection]: a title row with a one-line summary of the
 * current state and a chevron. Closed by default; the open flag survives rotation.
 */
@Composable
private fun SubSection(title: String, summary: String, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    var open by rememberSaveable(title) { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (open) 90f else 0f, pTween(220), label = "subChevron")
    Column(Modifier.fillMaxWidth()) {
        Hairline()
        Row(
            Modifier
                .fillMaxWidth()
                .pressable(Role.Button) {
                    haptic(Haptic.SELECT)
                    open = !open
                }
                .semantics(mergeDescendants = true) { stateDescription = if (open) "Expanded" else "Collapsed" }
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (summary.isNotBlank()) {
                Text(
                    summary, color = p.faint, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 170.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            ChevronGlyph(p.faint, size = 14.dp, rotation = rotation)
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(pTween(220)) + fadeIn(pTween(220)),
            exit = shrinkVertically(pTween(180)) + fadeOut(pTween(140))
        ) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun StepButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier
            .size(30.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(CircleShape)
            .background(p.insetSurface)
            .hairlineBorder(CircleShape)
            .then(if (enabled) Modifier.pressable(onClick) else Modifier)
            .semantics { contentDescription = if (label == "+") "Increase" else "Decrease" },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    }
}

/** Haptic for one tap on the window − / + buttons: heavier on a full hour and at either limit. */
private fun windowStepHaptic(minutes: Int): Haptic = when {
    minutes <= MIN_WINDOW_MINUTES || minutes >= MAX_WINDOW_MINUTES -> Haptic.EDGE
    minutes % 60 == 0 -> Haptic.MAJOR
    else -> Haptic.STEP
}

/** Tick drawn on the selected swatch. */
@Composable
private fun CheckGlyph(tint: Color) {
    Canvas(Modifier.size(13.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.12f, h * 0.55f)
            lineTo(w * 0.40f, h * 0.82f)
            lineTo(w * 0.88f, h * 0.20f)
        }
        drawPath(path, tint, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** One cell of the swatch bar: a 24dp colour disc inside a ring that fades in when selected. */
@Composable
private fun Swatch(
    selected: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    discModifier: Modifier,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val p = LocalPalette.current
    val ring by animateFloatAsState(if (selected) 1f else 0f, pTween(160), label = "swatchRing")
    Box(
        modifier
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                this.selected = selected
                contentDescription = description
            }
            .pressable(onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(38.dp)
                .alpha(ring)
                .border(2.dp, p.text, CircleShape)
        )
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .then(discModifier),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

private val AccentNames = listOf("Blue", "Teal", "Green", "Orange", "Pink", "Purple")

/**
 * One accent setting as a single collapsed row: title (and subtitle) on the left, the current colour
 * dot, its name and a chevron on the right. Tapping opens the swatches in a small popup: Auto, the
 * presets, then the colour picker as the last cell. Picks go through the same [AccentPick] as before.
 */
@Composable
private fun AccentBarRow(
    title: String,
    subtitle: String?,
    pick: AccentPick,
    onPick: (AccentPick) -> Unit,
    onOpenPicker: () -> Unit,
    /** false = only Auto and Blue can be picked; the rest show a lock and run [onLocked]. */
    pro: Boolean = true,
    onLocked: () -> Unit = {}
) {
    val p = LocalPalette.current
    var open by rememberSaveable { mutableStateOf(false) }
    val choice = when {
        pick.index == 0 -> "Auto"
        pick.index == ACCENT_CUSTOM -> "Custom"
        else -> AccentNames.getOrNull(pick.index - 1) ?: "Custom"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = choice
            }
            .pressable { open = true }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) Text(subtitle, color = p.faint, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .then(
                    if (pick.index == 0) Modifier.background(p.sectionSurface).hairlineBorder(CircleShape)
                    else Modifier.background(pick.color ?: p.faint)
                ),
            contentAlignment = Alignment.Center
        ) { if (pick.index == 0) AutoGlyph(p.sub, 12.dp) }
        Spacer(Modifier.width(8.dp))
        Text(choice, color = p.sub, fontSize = 14.sp, lineHeight = 18.sp)
        Spacer(Modifier.width(8.dp))
        ChevronGlyph(p.faint, 12.dp)
    }
    if (open) {
        GlassDialogShell(onDismissRequest = { open = false }, width = 300.dp) {
            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(choice, color = p.sub, fontSize = 13.sp, lineHeight = 17.sp)
                }
                Spacer(Modifier.height(8.dp))
                val cell = Modifier.weight(1f).height(52.dp)
                Row(Modifier.fillMaxWidth()) {
                    Swatch(
                        selected = pick.index == 0,
                        description = "Automatic accent",
                        modifier = cell,
                        discModifier = Modifier.background(p.sectionSurface).hairlineBorder(CircleShape),
                        onClick = { onPick(pick.copy(index = 0)); open = false }
                    ) { AutoGlyph(p.sub, 16.dp) }
                    AccentChoices.take(3).forEachIndexed { i, color ->
                        val on = pick.index == i + 1
                        Swatch(
                            selected = on,
                            description = (AccentNames.getOrNull(i) ?: "Colour ${i + 1}") + " accent",
                            modifier = cell,
                            discModifier = Modifier.background(color),
                            onClick = {
                                open = false
                                if (pro || ProLimits.accentFree(i + 1)) onPick(pick.copy(index = i + 1)) else onLocked()
                            }
                        ) {
                            when {
                                on -> CheckGlyph(if (color.luminance() > 0.6f) Color.Black else Color.White)
                                !pro && !ProLimits.accentFree(i + 1) -> LockGlyph(if (color.luminance() > 0.6f) Color.Black else Color.White, 12.dp)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    AccentChoices.drop(3).forEachIndexed { j, color ->
                        val i = j + 3
                        val on = pick.index == i + 1
                        Swatch(
                            selected = on,
                            description = (AccentNames.getOrNull(i) ?: "Colour ${i + 1}") + " accent",
                            modifier = cell,
                            discModifier = Modifier.background(color),
                            onClick = {
                                open = false
                                if (pro || ProLimits.accentFree(i + 1)) onPick(pick.copy(index = i + 1)) else onLocked()
                            }
                        ) {
                            when {
                                on -> CheckGlyph(if (color.luminance() > 0.6f) Color.Black else Color.White)
                                !pro && !ProLimits.accentFree(i + 1) -> LockGlyph(if (color.luminance() > 0.6f) Color.Black else Color.White, 12.dp)
                            }
                        }
                    }
                    val custom = pick.index == ACCENT_CUSTOM
                    val customColor = Color(pick.custom or 0xFF000000.toInt())
                    Swatch(
                        selected = custom,
                        description = "Custom colour",
                        modifier = cell,
                        discModifier = Modifier.background(Brush.sweepGradient(PickerRainbow)),
                        onClick = { open = false; if (pro) onOpenPicker() else onLocked() }
                    ) {
                        if (!pro) LockGlyph(Color.White, 12.dp)
                        if (custom) {
                            Box(
                                Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(customColor)
                                    .hairlineBorder(CircleShape, Color.White),
                                contentAlignment = Alignment.Center
                            ) { CheckGlyph(if (customColor.luminance() > 0.6f) Color.Black else Color.White) }
                        }
                    }
                }
            }
        }
    }
}

private val PickerRainbow = listOf(
    Color(0xFFFF3B30), Color(0xFFFFCC00), Color(0xFF34C759),
    Color(0xFF32ADE6), Color(0xFF5856D6), Color(0xFFFF2D55), Color(0xFFFF3B30)
)

/** 2D pad: saturation runs left to right, brightness bottom to top, for the current [hue]. */
@Composable
private fun SatValPanel(hue: Float, sat: Float, value: Float, onChange: (Float, Float) -> Unit) {
    var box by remember { mutableStateOf(IntSize.Zero) }
    val cb by rememberUpdatedState(onChange)
    fun at(o: Offset) {
        if (box.width == 0 || box.height == 0) return
        cb(
            (o.x / box.width).coerceIn(0f, 1f),
            1f - (o.y / box.height).coerceIn(0f, 1f)
        )
    }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(170.dp)
            .clip(AppCardShape)
            .onSizeChanged { box = it }
            .pointerInput(Unit) { detectTapGestures { at(it) } }
            .pointerInput(Unit) {
                detectDragGestures(onDragStart = { at(it) }) { change, _ ->
                    change.consume()
                    at(change.position)
                }
            }
    ) {
        drawRect(Color.hsv(hue, 1f, 1f))
        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.Transparent)))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        val c = Offset(sat * size.width, (1f - value) * size.height)
        drawCircle(Color.Black.copy(alpha = 0.45f), 11.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
        drawCircle(Color.White, 9.dp.toPx(), c, style = Stroke(2.5.dp.toPx()))
    }
}

/** Hue bar under the pad (the one value the 2D pad cannot carry). */
@Composable
private fun HueStrip(hue: Float, onChange: (Float) -> Unit) {
    var box by remember { mutableStateOf(IntSize.Zero) }
    val cb by rememberUpdatedState(onChange)
    fun at(o: Offset) {
        if (box.width == 0) return
        cb((o.x / box.width).coerceIn(0f, 1f) * 360f)
    }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .clip(AppPillShape)
            .onSizeChanged { box = it }
            .pointerInput(Unit) { detectTapGestures { at(it) } }
            .pointerInput(Unit) {
                detectDragGestures(onDragStart = { at(it) }) { change, _ ->
                    change.consume()
                    at(change.position)
                }
            }
    ) {
        drawRect(Brush.horizontalGradient(List(7) { Color.hsv(it * 60f, 1f, 1f) }))
        val c = Offset(hue / 360f * size.width, size.height / 2f)
        drawCircle(Color.Black.copy(alpha = 0.45f), 12.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
        drawCircle(Color.White, 10.dp.toPx(), c, style = Stroke(2.5.dp.toPx()))
    }
}

/** Colour picker: 2D saturation/brightness pad plus a hue bar; Apply stores the colour as the custom choice. */
@Composable
private fun ColorPickerDialog(initial: Int, onApply: (Int) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val hsv = remember(initial) {
        FloatArray(3).also { AndroidColor.colorToHSV(initial or 0xFF000000.toInt(), it) }
    }
    var hue by remember { mutableStateOf(hsv[0]) }
    var sat by remember { mutableStateOf(hsv[1]) }
    var value by remember { mutableStateOf(hsv[2]) }
    val argb = AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))
    GlassDialog(
        width = 300.dp,
        onDismissRequest = onDismiss,
        title = { Text("Custom colour", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .hairlineBorder(CircleShape)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        String.format("#%06X", argb and 0xFFFFFF),
                        color = p.sub, fontSize = 14.sp, fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.height(14.dp))
                SatValPanel(hue, sat, value) { sa, v -> sat = sa; value = v }
                Spacer(Modifier.height(14.dp))
                HueStrip(hue) { hue = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(argb) }) {
                Text("Apply", color = p.text, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.sub) }
        }
    )
}

/** Eye icon: open = the password is hidden (tap to show); slashed = it is showing (tap to hide). */
@Composable
private fun EyeGlyph(open: Boolean, tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val sw = 1.8.dp.toPx()
        val almond = Path().apply {
            moveTo(w * 0.04f, h * 0.5f)
            quadraticBezierTo(w * 0.5f, -h * 0.05f, w * 0.96f, h * 0.5f)
            quadraticBezierTo(w * 0.5f, h * 1.05f, w * 0.04f, h * 0.5f)
            close()
        }
        drawPath(almond, tint, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(tint, w * 0.15f, Offset(w * 0.5f, h * 0.5f))
        if (!open) {
            drawLine(tint, Offset(w * 0.14f, h * 0.9f), Offset(w * 0.86f, h * 0.1f), sw, StrokeCap.Round)
        }
    }
}

/** Password input framed by the shared 0.5dp hairline (brighter while focused). Replaces Material's 1-2dp outlined field. */
@Composable
private fun PasswordField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    transform: VisualTransformation,
    trailing: @Composable () -> Unit
) {
    val p = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    val shape = AppCardShape
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .hairlineBorder(shape, active = focused)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            visualTransformation = transform,
            textStyle = TextStyle(fontFamily = AppFont, color = p.text, fontSize = 15.sp, lineHeight = AppLineHeight, lineHeightStyle = AppLineHeightStyle),
            cursorBrush = SolidColor(p.text),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Box(Modifier.padding(vertical = 14.dp)) {
                    if (value.isEmpty()) Text(label, color = p.faint, fontSize = 15.sp)
                    inner()
                }
            }
        )
        trailing()
    }
}

/** Single-line domain input framed by the shared 0.5dp hairline (brighter while focused). */
@Composable
private fun DomainField(value: String, onChange: (String) -> Unit, placeholder: String) {
    val p = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    val shape = AppCardShape
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(fontFamily = AppFont, color = p.text, fontSize = 15.sp, lineHeight = AppLineHeight, lineHeightStyle = AppLineHeightStyle),
        cursorBrush = SolidColor(p.text),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
            capitalization = KeyboardCapitalization.None
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .hairlineBorder(shape, active = focused)
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Box(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                if (value.isEmpty()) Text(placeholder, color = p.faint, fontSize = 15.sp, maxLines = 1)
                inner()
            }
        }
    )
}

/** One-tap window lengths. The slider stays for fine tuning. */
@Composable
private fun WindowPresets(selected: Int, onPick: (Int) -> Unit) {
    val p = LocalPalette.current
    val shape = AppPillShape
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(60, 120, 300, 480, 720).forEach { m ->
            val on = selected == m
            Box(
                Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(shape)
                    .background(if (on) p.accent.copy(alpha = 0.20f) else p.insetSurface)
                    .hairlineBorder(shape, if (on) p.accent.copy(alpha = 0.55f) else p.hairline)
                    .pressable(Role.RadioButton) { onPick(m) }
                    .semantics { this.selected = on },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    fmtWindow(m), color = if (on) p.text else p.sub, fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1
                )
            }
        }
    }
}

/** Services the person has accounts for (or already customised), each with its window. */
@Composable
private fun ProviderWindowsListSheet(
    providers: List<Provider>,
    overrides: Map<Provider, Int>,
    default: Int,
    onPick: (Provider) -> Unit,
    onDismiss: () -> Unit
) {
    GlassFloatingCard(onDismiss = onDismiss) { _ ->
        val p = LocalPalette.current
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 14.dp)) {
            Text(
                "Per-service windows", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp)
            )
            Text(
                "Some services reset on a different schedule. Set the length for each one here.",
                color = p.faint, fontSize = 12.sp, lineHeight = 16.sp,
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 8.dp)
            )
            if (providers.isEmpty()) {
                Text(
                    "Add an account first. Its service will appear here.",
                    color = p.sub, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                )
            }
            providers.forEachIndexed { i, provider ->
                if (i > 0) Hairline(inset = 18.dp)
                val custom = overrides[provider]
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable(Role.Button) { onPick(provider) }
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProviderBadge(provider, 28.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(provider.label, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text(
                        if (custom != null) fmtProviderWindow(custom) else "Default · ${fmtWindow(default)}",
                        color = if (custom != null) p.accent else p.faint, fontSize = 14.sp
                    )
                    Spacer(Modifier.width(8.dp))
                    ChevronGlyph(p.faint)
                }
            }
        }
    }
}

/** Window length of one service, as a floating card: stepper, presets, slider, an Off switch, Save, and a way back to the default. */
@Composable
internal fun ProviderWindowSheet(
    provider: Provider,
    custom: Int?,
    default: Int,
    onSet: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val startOff = custom == NO_WINDOW
    val startMinutes = custom?.takeIf { it != NO_WINDOW } ?: default
    var off by remember { mutableStateOf(startOff) }
    var minutes by remember { mutableStateOf(startMinutes) }
    val changed = off != startOff || (!off && minutes != startMinutes)
    GlassDialog(
        onDismissRequest = onDismiss,
        width = 340.dp,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProviderBadge(provider, 28.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${provider.label} window", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Default is ${fmtWindow(default)} · applies from the next check-in",
                        color = p.faint, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal
                    )
                }
            }
        },
        text = {
            Column {
                SwitchRow(
                    title = "No timed window",
                    subtitle = "For services that only reset weekly or monthly. A check-in then starts no countdown.",
                    checked = off,
                    onChange = { haptic(Haptic.SELECT); off = it },
                    inset = 0.dp
                )
                if (!off) {
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        StepButton("−", enabled = minutes > MIN_WINDOW_MINUTES) {
                            minutes = snapWindowMinutes(minutes - WINDOW_STEP_MINUTES); haptic(Haptic.SELECT)
                        }
                        Text(
                            fmtWindow(minutes), color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 110.dp).padding(horizontal = 6.dp)
                        )
                        StepButton("+", enabled = minutes < MAX_WINDOW_MINUTES) {
                            minutes = snapWindowMinutes(minutes + WINDOW_STEP_MINUTES); haptic(Haptic.SELECT)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    WindowPresets(minutes) { haptic(Haptic.SELECT); minutes = it }
                    Spacer(Modifier.height(6.dp))
                    IosSlider(
                        value = minutes.toFloat(),
                        onValueChange = { minutes = snapWindowMinutes(it.roundToInt()) },
                        onValueChangeFinished = { haptic(Haptic.CONFIRM) },
                        valueRange = MIN_WINDOW_MINUTES.toFloat()..MAX_WINDOW_MINUTES.toFloat(),
                        steps = (MAX_WINDOW_MINUTES - MIN_WINDOW_MINUTES) / WINDOW_STEP_MINUTES - 1,
                        majorEvery = 60f
                    )
                }
                if (custom != null) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = { haptic(Haptic.CONFIRM); onSet(null); onDismiss() },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) { Text("Use default (${fmtWindow(default)})", color = p.sub, fontWeight = FontWeight.Medium) }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = p.sub) } },
        confirmButton = {
            TextButton(
                enabled = changed,
                onClick = { onSet(if (off) NO_WINDOW else if (minutes == default) null else minutes); onDismiss() }
            ) {
                Text("Save", color = if (changed) p.accent else p.faint, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

/** Three-way choice: Built-in (no network) | Logo.dev | LogoKit. [selected] null = Built-in. */
@Composable
private fun LogoSourceSegments(
    selected: LogoSource?,
    onBuiltIn: () -> Unit,
    onSource: (LogoSource) -> Unit
) {
    val p = LocalPalette.current
    val options: List<LogoSource?> = listOf(null, LogoSource.LOGODEV, LogoSource.LOGOKIT)
    Segmented(
        items = options,
        selected = selected,
        onSelect = { if (it == null) onBuiltIn() else onSource(it) },
        modifier = Modifier.fillMaxWidth(),
        height = 38.dp,
        optionDescription = { it?.label ?: "Built-in" }
    ) { src, on ->
        Text(
            src?.label ?: "Built-in", color = if (on) p.text else p.sub, fontSize = 14.sp,
            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1
        )
    }
}

/** Floating card for the provider key: field, eye toggle, Save, and a quiet red Remove. */
@Composable
private fun LogoKeySheet(
    source: LogoSource,
    token: String,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit
) {
    GlassFloatingCard(onDismiss = onDismiss) { close ->
        val p = LocalPalette.current
        val haptic = rememberHaptic()
        var draft by remember { mutableStateOf(token) }
        var visible by remember { mutableStateOf(false) }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 18.dp)) {
            Text("${source.label} API key", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            KeyHelp(source, onOpen)
            Spacer(Modifier.height(8.dp))
            PasswordField(
                value = draft,
                onChange = { draft = it },
                label = if (source == LogoSource.LOGODEV) "Paste your Logo.dev publishable key (pk_…)" else "Paste your LogoKit token",
                transform = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                trailing = {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .semantics { contentDescription = if (visible) "Hide key" else "Show key" }
                            .pressable { visible = !visible },
                        contentAlignment = Alignment.Center
                    ) { EyeGlyph(open = !visible, tint = p.sub) }
                }
            )
            Spacer(Modifier.height(12.dp))
            FilledButton(
                "Save key",
                { onSave(draft); close() },
                Modifier.fillMaxWidth(),
                enabled = draft.trim().isNotEmpty() && draft.trim() != token
            )
            if (token.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                TextButton(
                    onClick = { haptic(Haptic.CONFIRM); onRemove(); close() },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) { Text("Remove key", color = p.red, fontWeight = FontWeight.Medium) }
            }
        }
    }
}

private fun fmtBytes(b: Long): String = when {
    b >= 1024L * 1024 -> String.format("%.1f MB", b / 1048576.0)
    b >= 1024 -> "${b / 1024} KB"
    else -> "$b B"
}

/**
 * Per-service logo domain. The list shows every service with the domain its logo comes from (custom
 * ones are marked); pick one, type a domain and Save. Saving an empty field or the built-in domain
 * goes back to the built-in one.
 */
@Composable
private fun LogoDomainsDialog(
    config: LogoConfig,
    onSet: (Provider, String) -> Boolean,
    onEmbedded: (Provider, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var provider by remember { mutableStateOf(Provider.CLAUDE) }
    var text by remember(provider, config.custom) { mutableStateOf(config.custom[provider.name] ?: "") }
    var invalid by remember(provider, text) { mutableStateOf(false) }
    val rowShape = AppCardShape

    GlassDialog(
        width = 340.dp,
        onDismissRequest = onDismiss,
        title = { Text("Custom logo domains", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = {
            Column {
                Text(
                    "Pick a service and enter the website its logo should come from.",
                    color = p.sub, fontSize = 13.sp, lineHeight = 17.sp
                )
                Spacer(Modifier.height(10.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 210.dp)
                        .clip(rowShape)
                        .hairlineBorder(rowShape)
                        .verticalScroll(rememberScrollState())
                ) {
                    Provider.entries.forEachIndexed { i, pr ->
                        val on = pr == provider
                        val domain = config.domainFor(pr)
                        if (i > 0) Hairline()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(if (on) p.accent.copy(alpha = if (p.dark) 0.18f else 0.12f) else Color.Transparent)
                                .pressable { provider = pr }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProviderBadge(pr, 26.dp)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(
                                    pr.label, color = p.text, fontSize = 14.sp,
                                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1
                                )
                                Text(
                                    when {
                                        domain.isEmpty() -> "No domain"
                                        config.custom.containsKey(pr.name) -> "$domain · custom"
                                        else -> domain
                                    },
                                    color = if (config.custom.containsKey(pr.name)) p.accent else p.faint,
                                    fontSize = 11.sp, maxLines = 1
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                DomainField(
                    value = text,
                    onChange = { text = it },
                    placeholder = if (provider.domain.isEmpty()) "e.g. example.com" else provider.domain
                )
                if (embeddedRes(context, provider) != 0) {
                    Spacer(Modifier.height(4.dp))
                    SwitchRow(
                        "Use embedded logo",
                        "Ignore the internet logo for ${provider.label}",
                        provider.name in config.embedded,
                        { onEmbedded(provider, it) }
                    )
                }
                if (invalid) {
                    Spacer(Modifier.height(6.dp))
                    Text("That doesn't look like a domain (example: openai.com)", color = p.red, fontSize = 12.sp, lineHeight = 16.sp)
                } else {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (provider.domain.isEmpty()) "Leave empty for the embedded logo"
                        else "Leave empty to use ${provider.domain}",
                        color = p.faint, fontSize = 12.sp, lineHeight = 16.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { invalid = !onSet(provider, text) }) {
                Text("Save", color = p.text, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = p.sub) }
        }
    )
}

/** Password entry for backup (asks twice) and restore (asks once, shows a wrong-password error). */
@Composable
private fun PasswordDialog(
    title: String,
    message: String,
    confirm: Boolean,
    error: String?,
    submitLabel: String,
    onSubmit: (CharArray) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    var visible by remember { mutableStateOf(false) }
    val shown = localError ?: error
    val eye: @Composable () -> Unit = {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .semantics { contentDescription = if (visible) "Hide password" else "Show password" }
                .pressable { visible = !visible },
            contentAlignment = Alignment.Center
        ) { EyeGlyph(open = !visible, tint = p.sub) }
    }
    val transform = if (visible) VisualTransformation.None else PasswordVisualTransformation()
    GlassDialog(
        width = 320.dp,
        onDismissRequest = onDismiss,
        title = { Text(title, color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = {
            Column {
                Text(message, color = p.sub, fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                PasswordField(pw, { pw = it; localError = null }, "Password", transform, eye)
                if (confirm) {
                    Spacer(Modifier.height(8.dp))
                    PasswordField(pw2, { pw2 = it; localError = null }, "Repeat password", transform, eye)
                }
                if (shown != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(shown, color = p.red, fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    confirm && pw.length < BackupCrypto.MIN_PASSWORD ->
                        localError = "Use at least ${BackupCrypto.MIN_PASSWORD} characters"
                    confirm && pw != pw2 -> localError = "The passwords don't match"
                    pw.isEmpty() -> localError = "Enter the password"
                    else -> onSubmit(pw.toCharArray())
                }
            }) { Text(submitLabel, color = p.text, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.sub) }
        }
    )
}

@Composable
private fun ReliabilityRow(title: String, ok: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(if (ok) "OK" else "! Needs attention", color = if (ok) p.green else p.orange, fontSize = 12.sp)
        }
        TintButton("Open", onClick, Modifier.width(84.dp), height = 38.dp)
    }
}

/** Signs in with Google from Settings (for people who skipped the welcome page). */
private fun signInThen(context: android.content.Context, vm: MainViewModel, onSuccess: () -> Unit) {
    val act = context as? MainActivity
    if (act == null) {
        vm.showToast("Couldn't start Google sign-in")
        return
    }
    act.startGoogleSignIn { r ->
        when (r) {
            is GoogleAuth.Outcome.Success -> {
                onSuccess()
                vm.showToast("Signed in. Open Google Drive again to back up.")
            }
            is GoogleAuth.Outcome.Failed -> vm.showToast(r.message)
            GoogleAuth.Outcome.Cancelled -> Unit
        }
    }
}

@Composable
fun SettingsScreen(
    vm: MainViewModel,
    theme: ThemeMode,
    cycleMinutes: Int
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val haptic = rememberHaptic()
    val appearance by vm.appearance.collectAsState()
    val isPro by vm.isPro.collectAsState()
    val license by vm.license.collectAsState()
    var confirmRemovePro by remember { mutableStateOf(false) }
    val cardToggles by vm.cardToggles.collectAsState()
    val saveSharedText by vm.saveSharedText.collectAsState()
    val showUpNext by vm.showUpNext.collectAsState()
    val noTaskStrip by vm.noTaskStrip.collectAsState()
    val powerSave by vm.powerSave.collectAsState()
    val demoMode by vm.demoMode.collectAsState()
    val exportExtras by vm.exportExtras.collectAsState()
    val includeProjects by vm.includeProjects.collectAsState()
    val lastBackup by vm.lastBackup.collectAsState()
    val lastDrive by vm.lastDriveBackup.collectAsState()
    val backupBusy by vm.backupBusy.collectAsState()
    val restorePreview by vm.restorePreview.collectAsState()
    val restoreNeedsPassword by vm.restoreNeedsPassword.collectAsState()
    val restorePasswordError by vm.restorePasswordError.collectAsState()
    var askBackupPassword by remember { mutableStateOf(false) }
    var driveBackupFlow by remember { mutableStateOf(false) }
    var accountTick by remember { mutableStateOf(0) }
    var showDriveMenu by remember { mutableStateOf(false) }
    val autoBackupPrefs = remember { Prefs(context) }
    var autoBackupFrequency by remember { mutableStateOf(autoBackupPrefs.autoBackupFrequency) }
    var showAutoBackupOptions by remember { mutableStateOf(false) }
    var showLocalAutoBackups by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    var showPrivacyDetails by remember { mutableStateOf(false) }
    var askAutoBackupPassword by remember { mutableStateOf(false) }
    var pendingAutoBackupFrequency by remember { mutableStateOf(AutoBackupScheduler.DAILY) }
    val logo by vm.logoConfig.collectAsState()
    var editKey by remember { mutableStateOf(false) }
    var windowList by remember { mutableStateOf(false) }
    var windowEdit by remember { mutableStateOf<Provider?>(null) }
    val accountList by vm.accounts.collectAsState()
    val windowOverrides = ProviderWindows.current
    var editDomains by remember { mutableStateOf(false) }
    var confirmClearLogos by remember { mutableStateOf(false) }
    val logoCacheBytes = remember(logo.epoch) { LogoStore.sizeBytes() }
    // Hidden developer options: tap the footer (app name and version, bottom of the page) 7 times in a row (each tap within 1.5 s of the last).
    val devPrefs = remember { Prefs(context) }
    var devMode by remember { mutableStateOf(devPrefs.devMode) }
    val notificationPrefs = remember { Prefs(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var reliabilityRefresh by remember { mutableStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reliabilityRefresh++
                vm.refreshLastBackup()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationsAllowed = remember(reliabilityRefresh) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val exactAllowed = remember(reliabilityRefresh) {
        Build.VERSION.SDK_INT < 31 || (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    }
    val batteryAllowed = remember(reliabilityRefresh) {
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
    }
    var quietHoursEnabled by remember { mutableStateOf(notificationPrefs.quietEnabled) }
    var quietStart by remember { mutableStateOf(notificationPrefs.quietStartMinutes) }
    var quietEnd by remember { mutableStateOf(notificationPrefs.quietEndMinutes) }
    var quietTimeTarget by remember { mutableStateOf<String?>(null) }
    val dormantDays by vm.dormantDays.collectAsState()
    val dormantNotify by vm.dormantNotify.collectAsState()
    var remindersDialog by remember { mutableStateOf(false) }
    val renewalLeadDays by vm.renewalLeadDays.collectAsState()
    var hookOn by remember { mutableStateOf(notificationPrefs.hookEnabled) }
    var hookToken by remember { mutableStateOf(notificationPrefs.hookToken) }
    var showCrash by remember { mutableStateOf(false) }
    var crashText by remember { mutableStateOf("") }
    val hasCrash = remember(devMode, showCrash) { CrashLog.read(context) != null }
    val tapState = remember { longArrayOf(0L, 0L) } // [count, time of last tap]
    fun devTap() {
        val now = System.currentTimeMillis()
        tapState[0] = if (now - tapState[1] > 1500L) 1L else tapState[0] + 1L
        tapState[1] = now
        val n = tapState[0].toInt()
        if (n >= 7) {
            tapState[0] = 0L
            devMode = !devMode
            devPrefs.devMode = devMode
            if (!devMode) vm.setDemoMode(false)
            haptic(Haptic.CONFIRM)
            vm.showToast(if (devMode) "Developer mode on" else "Developer mode off")
        } else if (n >= 4) {
            haptic(Haptic.TICK)
            vm.showToast("${7 - n} more taps to turn developer mode ${if (devMode) "off" else "on"}")
        }
    }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Files waiting to be saved, as (file name, CSV text). The picker is shown for the first one;
    // when it answers, the next is launched.
    var exportQueue by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var exportFailed by remember { mutableStateOf(false) }
    var askExport by remember { mutableStateOf(false) }
    var showImportExport by remember { mutableStateOf(false) }
    var showBackupMenu by remember { mutableStateOf(false) }
    var showRestoreChoice by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var pickingColour by remember { mutableStateOf(false) }
    val appInfo = remember { readAppInfo(context) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null && demoMode) {
            vm.showToast("Not available in demo mode")
        } else if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text.isNullOrBlank()) vm.showToast("Couldn't read that file") else vm.importText(text)
        }
    }
    // The callback below re-launches the picker for the next queued file, so it reaches the launcher
    // through this holder (a val can't be referenced inside its own initializer).
    val exportLauncherRef = remember { arrayOfNulls<ManagedActivityResultLauncher<String, Uri?>>(1) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        val current = exportQueue.firstOrNull()
        if (uri == null || current == null) {
            exportQueue = emptyList() // picker cancelled: skip the rest
            exportFailed = false
        } else if (demoMode) {
            exportQueue = emptyList()
            vm.showToast("Not available in demo mode")
        } else {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(current.second.toByteArray()) }
            }.isSuccess
            if (!ok) exportFailed = true
            val rest = exportQueue.drop(1)
            exportQueue = rest
            if (rest.isEmpty()) {
                vm.showToast(if (exportFailed) "Export failed" else "Exported")
                exportFailed = false
            } else {
                runCatching { exportLauncherRef[0]!!.launch(rest.first().first) }.onFailure {
                    exportQueue = emptyList()
                    vm.showToast("No file picker available")
                }
            }
        }
    }

    exportLauncherRef[0] = exportLauncher

    // Backup and restore go through the system file picker, so any storage or cloud app that
    // offers itself there (Drive, Dropbox, OneDrive, Proton Drive, …) works without extra code.
    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? -> if (uri != null) vm.backupTo(uri) else vm.cancelBackup() } // null = picker cancelled
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null && demoMode) vm.showToast("Not available in demo mode")
        else if (uri != null) vm.previewRestore(uri)
    }

    run {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = topInset + 6.dp, bottom = bottomInset + 100.dp)
        ) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Settings", color = p.text, fontSize = 28.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp
                )
                if (isPro) {
                    Spacer(Modifier.width(10.dp))
                    ProBadge()
                }
            }

            // ---- Pro ---------------------------------------------------------------------------
            Spacer(Modifier.height(14.dp))
            val lic = license
            if (lic == null) {
                SettingsSection(
                    "Upgrade to Pro", "All accents, more accounts, power rating",
                    collapsible = false,
                    icon = { LockGlyph(p.accent, 18.dp) }
                ) {
                    NavRow("Get Pro", "Activate with a key", { vm.push(Sheet.Pro) })
                }
            } else {
                SettingsSection(
                    "Pro", "Licensed to ${lic.name.ifBlank { "this device" }} · since ${lic.issued.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy"))}",
                    icon = { ProBadge() }
                ) {
                    NavRow("Remove license", "Go back to the free version on this device", { confirmRemovePro = true })
                }
            }
            if (confirmRemovePro) {
                GlassDialog(
                    width = 300.dp,
                    onDismissRequest = { confirmRemovePro = false },
                    title = { Text("Remove Pro license?", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
                    text = { Text("Your data stays. You'll need the key again to turn Pro back on.", color = p.sub, fontSize = 14.sp) },
                    confirmButton = {
                        TextButton(onClick = { confirmRemovePro = false; vm.removePro(); vm.showToast("Pro removed") }) {
                            Text("Remove", color = p.red, fontWeight = FontWeight.SemiBold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmRemovePro = false }) { Text("Cancel", color = p.sub) }
                    }
                )
            }

            GroupLabel("Preferences")
            SettingsGroup {
                // ---- Appearance ------------------------------------------------------------------
                // Reading order: what you're changing (preview), the two things people touch most (mode,
                // accent), then everything else folded away in three short sub-sections.
                SettingsSection(
                    "Appearance", "Theme, card contents, effects",
                    icon = { SettingsIcon(SettingsIconKind.Appearance, p.sub) }, inGroup = true
                ) {
                    CardPreview(cardToggles.global)

                    SubSection(
                        "Card details",
                        "${CardPart.entries.count { cardToggles.global.shows(it) }} of ${CardPart.entries.size} shown"
                    ) {
                        CardPartChips(cardToggles.global) { part, on -> vm.setGlobalToggle(part, on) }
                        // These two used to live in their own "Accounts behaviour" section.
                        SubHeader("Accounts tab")
                        SwitchRow(
                            title = "Show Up next card",
                            subtitle = "Off hides the suggested account at the top of Accounts.",
                            checked = showUpNext,
                            onChange = vm::setShowUpNext
                        )
                        Hairline()
                        SwitchRow(
                            title = "No-task reminder",
                            subtitle = "Colored strip on the card and tab dots until you add a task.",
                            checked = noTaskStrip,
                            onChange = vm::setNoTaskStrip
                        )
                    }
                    Hairline()

                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            ThemeTile(
                                mode, selected = theme == mode,
                                onClick = { haptic(Haptic.SELECT); vm.setTheme(mode) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = theme.resolved() != ThemeMode.LIGHT,
                        enter = expandVertically(pTween(200)) + fadeIn(pTween(200)),
                        exit = shrinkVertically(pTween(160)) + fadeOut(pTween(120))
                    ) {
                        Column {
                            Hairline()
                            SwitchRow(
                                title = "True black",
                                subtitle = "Pure black on OLED screens",
                                checked = appearance.trueBlack,
                                onChange = { haptic(Haptic.SELECT); vm.setTrueBlack(it) }
                            )
                        }
                    }
                    Hairline()

                    // One accent for the whole app (nav bar, icons, names). The old "Separate content accent"
                    // option is gone; MainViewModel folds any saved split back into this single colour.
                    AccentBarRow(
                        title = "Accent colour",
                        subtitle = "Nav bar, icons and names",
                        pick = appearance.accent,
                        onPick = { haptic(Haptic.SELECT); vm.setAccent(it) },
                        onOpenPicker = { haptic(Haptic.SELECT); pickingColour = true },
                        pro = isPro,
                        onLocked = { haptic(Haptic.ERROR); vm.push(Sheet.Pro) }
                    )

                    SubSection(
                        "Effects",
                        "Transparency ${(appearance.transparency * 100).roundToInt()}%" + if (powerSave) " · Power save" else ""
                    ) {
                        // No text size slider: the app follows Android's own font size (Settings > Display).
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Transparency", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                    Text("Nav bar, counter and sheets", color = p.faint, fontSize = 12.sp, lineHeight = 16.sp)
                                }
                                AnimatedVisibility(
                                    visible = kotlin.math.abs(appearance.transparency - 0.5f) > 0.001f,
                                    enter = fadeIn(pTween(150)), exit = fadeOut(pTween(120))
                                ) {
                                    Box(
                                        Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .pressable {
                                                haptic(Haptic.CONFIRM)
                                                vm.setTransparency(0.5f)
                                            }
                                            .semantics { contentDescription = "Reset transparency to 50%" },
                                        contentAlignment = Alignment.Center
                                    ) { UndoGlyph(p.sub, 16.dp) }
                                }
                                Text("${(appearance.transparency * 100).roundToInt()}%", color = p.sub, fontSize = 13.sp, lineHeight = 17.sp)
                            }
                            IosSlider(
                                value = appearance.transparency,
                                onValueChange = { vm.setTransparency(it) },
                                onValueChangeFinished = { haptic(Haptic.SELECT) },
                                valueRange = 0f..1f
                            )
                        }
                        Hairline()
                        SwitchRow(
                            title = "Power save",
                            subtitle = "No blur or animations. Panels turn solid.",
                            checked = powerSave,
                            onChange = vm::setPowerSave
                        )
                    }

                    // "Advanced" (Glass tint, Separate content accent, Hide nav bar when scrolling) was removed:
                    // glass tint is fixed on, there is one accent, and the nav bar always stays visible.

                    // Only while something differs from the defaults (True black is a choice, not customisation).
                    AnimatedVisibility(
                        visible = appearance.copy(trueBlack = false) != Appearance(),
                        enter = expandVertically(pTween(200)) + fadeIn(pTween(200)),
                        exit = shrinkVertically(pTween(160)) + fadeOut(pTween(120))
                    ) {
                        Column {
                            Hairline()
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .pressable(Role.Button) {
                                        haptic(Haptic.CONFIRM)
                                        vm.resetAppearance()
                                    }
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text("Reset appearance", color = p.red, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }

                // ---- Tracking window -------------------------------------------------------------
                SettingsSection(
                    "Tracking window",
                    "Default · ${fmtWindow(cycleMinutes)}" + if (windowOverrides.isEmpty()) "" else " · ${windowOverrides.size} custom",
                    icon = { SettingsIcon(SettingsIconKind.Tracking, p.sub) }, inGroup = true, topDivider = true
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Default window", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    "Starts counting from each check-in",
                                    color = p.faint, fontSize = 12.sp, lineHeight = 16.sp
                                )
                            }
                            StepButton("−", enabled = cycleMinutes > MIN_WINDOW_MINUTES) {
                                val next = cycleMinutes - WINDOW_STEP_MINUTES
                                haptic(windowStepHaptic(next))
                                vm.setCycleMinutes(next)
                            }
                            Text(
                                fmtWindow(cycleMinutes), color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(min = 76.dp).padding(horizontal = 6.dp)
                            )
                            StepButton("+", enabled = cycleMinutes < MAX_WINDOW_MINUTES) {
                                val next = cycleMinutes + WINDOW_STEP_MINUTES
                                haptic(windowStepHaptic(next))
                                vm.setCycleMinutes(next)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        WindowPresets(cycleMinutes) { haptic(Haptic.SELECT); vm.setCycleMinutes(it) }
                        // No slider here on purpose: the − / + buttons and the presets above reach the whole range.
                    }
                    Hairline()
                    NavRow(
                        "Per-service windows",
                        if (windowOverrides.isEmpty()) "Every service uses the default"
                        else "${windowOverrides.size} custom · tap to edit",
                        { windowList = true }
                    )
                }

                // ---- Logos -----------------------------------------------------------------------
                SettingsSection(
                    "Logos",
                    if (logo.enabled) "${logo.source.label} · online" else "Built-in only",
                    icon = { SettingsIcon(SettingsIconKind.Sparkle, p.sub) }, inGroup = true, topDivider = true
                ) {
                    // Source: "Built-in" is the old "show logos from the internet" switch turned off.
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        LogoSourceSegments(
                            selected = if (logo.enabled) logo.source else null,
                            onBuiltIn = {
                                if (logo.enabled) { haptic(Haptic.SELECT); vm.setLogoEnabled(false) }
                            },
                            onSource = { src ->
                                if (!logo.enabled || logo.source != src) haptic(Haptic.SELECT)
                                if (logo.source != src) vm.setLogoSource(src)
                                if (!logo.enabled) vm.setLogoEnabled(true)
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (logo.enabled) "Online logos make network requests to ${logo.source.label}."
                            else "No network requests. Built-in logos and letter badges only.",
                            color = p.faint, fontSize = 12.sp, lineHeight = 16.sp
                        )
                    }
                    if (logo.enabled) {
                        Hairline()
                        val hasKey = logo.token.isNotBlank()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .pressable(Role.Button) { editKey = true }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("API key", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    when {
                                        !hasKey -> "Not set · built-in logos fill the rest"
                                        logo.token.length > 8 -> "•••• ${logo.token.takeLast(4)}"
                                        else -> "Saved"
                                    },
                                    color = p.faint, fontSize = 12.sp, lineHeight = 16.sp
                                )
                            }
                            Text(
                                if (hasKey) "Edit" else "Add",
                                color = p.accent, fontSize = 15.sp, fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Hairline()
                    NavRow(
                        "Custom domains",
                        if (logo.custom.isEmpty()) "Every service uses its built-in domain"
                        else "${logo.custom.size} custom · tap to edit",
                        { editDomains = true }
                    )
                    Hairline()
                    NavRow(
                        "Clear downloaded logos",
                        if (logoCacheBytes > 0) "${fmtBytes(logoCacheBytes)} saved on this device · downloaded again when shown"
                        else "Nothing downloaded yet",
                        { if (logoCacheBytes > 0) confirmClearLogos = true else haptic(Haptic.ERROR) },
                        color = if (logoCacheBytes > 0) p.red else p.faint,
                        trailing = {}
                    )
                }

                // ---- Notifications & feedback ----------------------------------------------------
                SettingsSection(
                    "Notifications", "Quiet hours and reminders",
                    icon = { SettingsIcon(SettingsIconKind.Notifications, p.sub) }, inGroup = true, topDivider = true
                ) {
                    SwitchRow(
                        "Quiet hours", "Delay reset alerts during your quiet period",
                        quietHoursEnabled,
                        { enabled ->
                            quietHoursEnabled = enabled
                            vm.setQuietHours(enabled, quietStart, quietEnd)
                            haptic(Haptic.SELECT)
                        }
                    )
                    if (quietHoursEnabled) {
                        Hairline()
                        QuietHoursTimeRow("Start", quietStart, enabled = true) { quietTimeTarget = "start" }
                        Hairline()
                        QuietHoursTimeRow("End", quietEnd, enabled = true) { quietTimeTarget = "end" }
                    }
                    Hairline()
                    RemindersRow(dormantDays, renewalLeadDays) { remindersDialog = true }
                }

                // ---- Permissions -----------------------------------------------------------------
                // Only shown while one of the three checks fails; when everything is fine there is nothing to do here.
                if (!notificationsAllowed || !exactAllowed || !batteryAllowed) {
                    SettingsSection(
                        "Permissions",
                        when (val bad = listOf(notificationsAllowed, exactAllowed, batteryAllowed).count { !it }) {
                            0 -> "All set"
                            1 -> "1 needs attention"
                            else -> "$bad need attention"
                        },
                        icon = { SettingsIcon(SettingsIconKind.Permissions, p.sub) }, inGroup = true, topDivider = true
                    ) {
                        // Only the checks that need a fix are listed; permissions that are already OK stay hidden.
                        if (!notificationsAllowed) {
                            ReliabilityRow("Notifications", false) {
                                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                            }
                        }
                        if (!exactAllowed) {
                            if (!notificationsAllowed) Hairline()
                            ReliabilityRow("Exact alarms", false) {
                                if (Build.VERSION.SDK_INT >= 31) context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
                            }
                        }
                        if (!batteryAllowed) {
                            if (!notificationsAllowed || !exactAllowed) Hairline()
                            ReliabilityRow("Battery optimization", false) {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        }
                        Text("Some phone makers (for example Xiaomi MIUI and HyperOS) also limit background work. If reminders are late, allow Autostart and set battery saver to No restrictions for this app.", color = p.faint, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                    }
                }

                SettingsSection(
                    "Relay", if (saveSharedText) "Shared replies can be saved as checkpoints" else "Shared text intake is off",
                    icon = { SettingsIcon(SettingsIconKind.Relay, p.sub) }, inGroup = true, topDivider = true
                ) {
                    SwitchRow(
                        "Save text shared from other apps",
                        "Choose a plan and save shared replies as checkpoints.",
                        saveSharedText,
                        vm::setSaveSharedText
                    )
                }

                }

            GroupLabel("Data")
            SettingsGroup {
                // ---- Data & backup ---------------------------------------------------------------
                SettingsSection(
                    "Data & backup", "Import, export, backup, restore, clear",
                    icon = { SettingsIcon(SettingsIconKind.Data, p.sub) }, inGroup = true
                ) {
                    NavRow(
                        "Import & export", "Import from file, export as CSV",
                        { showImportExport = true }
                    )
                    Hairline()
                    NavRow(
                        "Local (Phone storage)",
                        if (lastBackup > 0L) "Encrypted · last backup: ${fmtDateTimeFull(lastBackup)}"
                        else "Back up, automatic backup, restore",
                        { showBackupMenu = true }
                    )
                    Hairline()
                    NavRow(
                        "Google Drive",
                        run {
                            val email = remember(accountTick) { autoBackupPrefs.googleEmail }
                            when {
                                email.isEmpty() -> "Sign in with Google to back up to your Drive"
                                lastDrive > 0L -> "Encrypted · last backup: ${fmtDateTimeFull(lastDrive)}"
                                else -> "Signed in as $email"
                            }
                        },
                        { showDriveMenu = true }
                    )
                    Hairline()
                    NavRow("Clear all history", "Keeps accounts and your own plans", { confirmClear = true }, color = p.red)
                }

                // ---- App lock --------------------------------------------------------------------
                SettingsSection(
                    "App lock",
                    if (AppLock.enabled) "On \u00B7 ${lockDelayLabel(AppLock.delayMs)}" else "Off",
                    icon = { SettingsIcon(SettingsIconKind.Lock, p.sub) }, inGroup = true, topDivider = true
                ) {
                    val lockHaptic = rememberHaptic()
                    val lockActivity = remember(context) { context.hostActivity() }
                    SwitchRow(
                        title = "Require unlock",
                        subtitle = "Uses your fingerprint, face or phone screen lock. Nothing extra to remember.",
                        checked = AppLock.enabled,
                        onChange = { want ->
                            when {
                                lockActivity == null -> vm.showToast("Couldn't open the unlock prompt")
                                want && Build.VERSION.SDK_INT < 28 -> vm.showToast("App lock needs Android 9 or newer")
                                want && !AppLock.isAvailable(context) -> vm.showToast("Set a screen lock on your phone first")
                                else -> AppLock.authenticate(
                                    lockActivity,
                                    if (want) "Turn on app lock" else "Turn off app lock"
                                ) { ok, error ->
                                    if (ok) AppLock.setEnabled(context, want)
                                    else if (error != null) vm.showToast(error)
                                }
                            }
                        }
                    )
                    if (AppLock.enabled) {
                        Hairline()
                        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text("Lock after", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("How long the app can stay in the background before it asks again.", color = p.faint, fontSize = 12.sp)
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LOCK_DELAY_CHOICES.forEach { option ->
                                    Box(
                                        Modifier.weight(1f).heightIn(min = 44.dp)
                                            .clip(AppPillShape)
                                            .background(if (AppLock.delayMs == option) p.cardHigh else p.card)
                                            .pressable(Role.Button) {
                                                lockHaptic(Haptic.SELECT)
                                                AppLock.setDelay(context, option)
                                            }
                                            .padding(horizontal = 4.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            lockDelayChip(option), color = p.text, fontSize = 13.sp,
                                            fontWeight = if (AppLock.delayMs == option) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                        Hairline()
                        SwitchRow(
                            title = "Hide in recent apps",
                            subtitle = if (Build.VERSION.SDK_INT >= 33) "The app preview is blank in the app switcher."
                                else "The app preview is blank in the app switcher. Screenshots are blocked too.",
                            checked = AppLock.hideInRecents,
                            onChange = { AppLock.setHideInRecents(context, it) }
                        )
                    }
                }

                // ---- Privacy ---------------------------------------------------------------------
                // One row that opens the full details (the five quick-fact rows duplicated that page).
                SettingsLinkRow(
                    "Privacy details", "What the app stores, sends and why",
                    icon = { SettingsIcon(SettingsIconKind.Privacy, p.sub) },
                    topDivider = true,
                    onClick = { showPrivacyDetails = true }
                )

            }

            GroupLabel("App")
            // ---- Credits ---------------------------------------------------------------------
            // The About card was removed: the footer at the bottom shows the app name, version and build,
            // and tapping it 7 times toggles developer mode.
            SettingsGroup {
                SettingsLinkRow(
                    "Credits & licenses", "Open-source work this app builds on",
                    icon = { SettingsIcon(SettingsIconKind.Credits, p.sub) },
                    onClick = { showLicenses = true }
                )
            }

            if (devMode) {
                GroupLabel("Developer")
                SettingsGroup {
                    NavRow(
                        "Demo mode",
                        if (demoMode) "Enabled · personal data hidden" else "Disabled · show your real data",
                        { vm.setDemoMode(!demoMode) }
                    )
                    Hairline()
                    var demoLoginPage by remember { mutableStateOf(devPrefs.demoLoginPage) }
                    SwitchRow(
                        title = "Demo login page",
                        subtitle = "Show the login page first when entering demo mode. Your data stays untouched.",
                        checked = demoLoginPage,
                        onChange = { demoLoginPage = it; devPrefs.demoLoginPage = it }
                    )
                    Hairline()
                    var demoEmpty by remember { mutableStateOf(devPrefs.demoEmpty) }
                    SwitchRow(
                        title = "Demo with no data",
                        subtitle = if (demoMode) "Start demo mode with no accounts, groups or history. Exit and re-enter demo mode to apply."
                        else "Start demo mode with no accounts, groups or history, instead of the sample set.",
                        checked = demoEmpty,
                        onChange = { demoEmpty = it; devPrefs.demoEmpty = it }
                    )
                    Hairline()
                    if (demoMode) {
                        NavRow("Exit demo mode", "Return to your real accounts, groups and stats", {
                            vm.setDemoMode(false)
                        })
                        Hairline()
                    }
                    NavRow(
                        "Crash report",
                        if (hasCrash) "Saved · tap to view" else "No crash recorded",
                        {
                            val r = CrashLog.read(context)
                            if (r == null) vm.showToast("No crash recorded") else {
                                crashText = r
                                showCrash = true
                            }
                        }
                    )
                    Hairline()
                    NavRow("Test crash", "Closes the app on purpose to check that reports are saved", {
                        throw RuntimeException("Test crash from Settings > Developer")
                    })
                    Hairline()
                    // Moved here from Notifications.
                    if (demoMode) {
                        NavRow("Send test notification", "Unavailable in Demo Mode", {})
                    } else NavRow("Send test notification", "Arrives in 5 seconds; you can close the app", {
                        scheduleTestNotification(context)
                        vm.showToast("Test in 5 seconds. You can close the app.")
                    })
                    Hairline()
                    // Moved here from its own "Automation" section. Note: if this is switched on and developer mode
                    // is later turned off, the hook keeps working (only its settings are hidden).
                    SwitchRow(
                        "Allow other apps to check in",
                        "For Tasker, MacroDroid and similar. Needs the secret token below.",
                        hookOn,
                        {
                            haptic(Haptic.SELECT)
                            notificationPrefs.hookEnabled = it
                            hookOn = it
                            hookToken = notificationPrefs.hookToken
                        }
                    )
                    if (hookOn) {
                        Hairline()
                        var howTo by remember { mutableStateOf(false) }
                        val copyText = { label: String, text: String ->
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
                            vm.showToast("$label copied")
                        }
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                            Text("Secret token", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(8.dp))
                            val field = RoundedCornerShape(24.dp)
                            Row(
                                Modifier.fillMaxWidth().clip(field).background(p.insetSurface).hairlineBorder(field)
                                    .padding(start = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022" + hookToken.takeLast(4),
                                    color = p.sub, fontSize = 14.sp, fontFamily = FontFamily.Monospace,
                                    maxLines = 1, modifier = Modifier.weight(1f)
                                )
                                Box(
                                    Modifier.heightIn(min = 44.dp).pressable(Role.Button) { copyText("Token", hookToken) }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) { Text("Copy", color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                            }
                            Box(
                                Modifier.heightIn(min = 40.dp)
                                    .pressable(Role.Button) {
                                        haptic(Haptic.CONFIRM)
                                        hookToken = notificationPrefs.newHookToken()
                                        vm.showToast("New token created. Update your automation app.")
                                    },
                                contentAlignment = Alignment.CenterStart
                            ) { Text("Generate new token", color = p.red, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                        }
                        Hairline()
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .pressable(Role.Button) { howTo = !howTo }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "How to use", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            ChevronGlyph(p.faint, rotation = if (howTo) 90f else 0f)
                        }
                        AnimatedVisibility(
                            visible = howTo,
                            enter = expandVertically(pSpring(dampingRatio = 0.85f, stiffness = 400f)) + fadeIn(pTween(160)),
                            exit = shrinkVertically(pTween(180)) + fadeOut(pTween(120))
                        ) {
                            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
                                Text(
                                    "Send a broadcast to this app with the extra \"token\". Tap an action to copy it.",
                                    color = p.faint, fontSize = 12.sp, lineHeight = 16.sp
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("CHECK_IN", "USE_NEXT").forEach { a ->
                                        val chip = RoundedCornerShape(50)
                                        Box(
                                            Modifier.clip(chip).background(p.insetSurface).hairlineBorder(chip)
                                                .pressable(Role.Button) { copyText(a, "com.kyrox.ledger.action.$a") }
                                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                        ) { Text(a, color = p.text, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "CHECK_IN takes \"email\" or \"account_id\". You get a notification with the result. Demo mode ignores these requests.",
                                    color = p.faint, fontSize = 12.sp, lineHeight = 16.sp
                                )
                            }
                        }
                    }
                    Hairline()
                    NavRow("Turn off developer mode", null, {
                        devMode = false
                        devPrefs.devMode = false
                        vm.setDemoMode(false)
                        vm.showToast("Developer mode off")
                    })
                }
            }

            // Footer: official Prism mark + version, centred. The mark keeps its brand colours (never tinted);
            // the dark-background version is used in dark themes and the light-background one in Light.
            Spacer(Modifier.height(22.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures { devTap() } },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(
                        if (p.dark) R.drawable.prism_mark_color else R.drawable.prism_mark_color_light
                    ),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.height(22.dp).aspectRatio(PRISM_MARK_RATIO)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "$APP_DISPLAY_NAME · v${appInfo.versionName} (${appInfo.versionCode})",
                    color = p.faint, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium
                )
            }
        }
    }

    if (showCrash) {
        CrashReportDialog(
            report = crashText,
            onCopy = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("crash report", crashText))
                vm.showToast("Crash report copied")
            },
            onClear = {
                CrashLog.clear(context)
                showCrash = false
                vm.showToast("Crash report cleared")
            },
            onDismiss = { showCrash = false }
        )
    }

    if (editKey) {
        LogoKeySheet(
            source = logo.source,
            token = logo.token,
            onSave = { vm.setLogoToken(logo.source, it) },
            onRemove = { vm.setLogoToken(logo.source, "") },
            onOpen = { url ->
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { vm.showToast("No browser found") }
            },
            onDismiss = { editKey = false }
        )
    }

    if (windowList) {
        ProviderWindowsListSheet(
            providers = (accountList.map { it.provider } + windowOverrides.keys).distinct().sortedBy { it.label },
            overrides = windowOverrides,
            default = cycleMinutes,
            onPick = { windowEdit = it },
            onDismiss = { windowList = false }
        )
    }
    windowEdit?.let { target ->
        ProviderWindowSheet(
            provider = target,
            custom = windowOverrides[target],
            default = cycleMinutes,
            onSet = { vm.setProviderWindow(target, it) },
            onDismiss = { windowEdit = null }
        )
    }

    if (confirmClearLogos) {
        GlassDialog(
            onDismissRequest = { confirmClearLogos = false },
            title = { Text("Clear downloaded logos?", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
            text = {
                Text(
                    "Removes ${fmtBytes(logoCacheBytes)} of saved logos. Each one is downloaded again the next time it is shown.",
                    color = p.sub, fontSize = 14.sp, lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearLogos = false
                    haptic(Haptic.CONFIRM)
                    vm.refreshLogos()
                }) { Text("Clear", color = p.red, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { confirmClearLogos = false }) { Text("Cancel", color = p.sub) } }
        )
    }

    if (editDomains) {
        LogoDomainsDialog(
            config = logo,
            onSet = { provider, raw -> vm.setLogoDomain(provider, raw) },
            onEmbedded = { provider, on -> vm.setLogoEmbedded(provider, on) },
            onDismiss = { editDomains = false }
        )
    }

    if (pickingColour) {
        ColorPickerDialog(
            initial = appearance.accent.custom,
            onApply = { argb ->
                vm.setAccent(AccentPick(ACCENT_CUSTOM, argb))
                pickingColour = false
            },
            onDismiss = { pickingColour = false }
        )
    }

    if (showImportExport) {
        MenuListDialog(
            title = "Import & export",
            rows = listOf(
                MenuListRow("Import from file", "CSV exported from Excel or Google Sheets") {
                    showImportExport = false
                    if (demoMode) vm.showToast("Not available in demo mode")
                    else importLauncher.launch(arrayOf("*/*"))
                },
                MenuListRow("Export", "Choose accounts, history or both as CSV files") {
                    showImportExport = false
                    if (demoMode) vm.showToast("Not available in demo mode") else askExport = true
                }
            ),
            onDismiss = { showImportExport = false }
        )
    }

    if (showBackupMenu) {
        MenuListDialog(
            title = "Local (Phone storage)",
            rows = listOf(
                MenuListRow(
                    "Back up",
                    if (lastBackup > 0L) "Encrypted · last backup: ${fmtDateTimeFull(lastBackup)}"
                    else "Encrypted with your password · saved to a file on this phone"
                ) {
                    showBackupMenu = false
                    if (demoMode) vm.showToast("Not available in demo mode") else if (!backupBusy) askBackupPassword = true
                },
                MenuListRow(
                    "Automatic backup",
                    when (autoBackupFrequency) {
                        AutoBackupScheduler.DAILY -> "Daily · saved privately on this phone"
                        AutoBackupScheduler.WEEKLY -> "Weekly · saved privately on this phone"
                        AutoBackupScheduler.MONTHLY -> "Monthly · saved privately on this phone"
                        else -> "Off · only when you tap Back up"
                    }
                ) {
                    showBackupMenu = false
                    if (demoMode) vm.showToast("Not available in demo mode") else showAutoBackupOptions = true
                },
                MenuListRow("Restore", "From a backup file or an automatic backup · replaces everything") {
                    showBackupMenu = false
                    if (demoMode) vm.showToast("Not available in demo mode") else showRestoreChoice = true
                }
            ),
            onDismiss = { showBackupMenu = false }
        )
    }

    if (showDriveMenu) {
        val email = remember(accountTick) { autoBackupPrefs.googleEmail }
        MenuListDialog(
            title = "Google Drive",
            rows = if (email.isEmpty()) listOf(
                MenuListRow("Sign in with Google", "Needed to back up to your Drive · optional") {
                    showDriveMenu = false
                    if (demoMode) vm.showToast("Not available in demo mode")
                    else signInThen(context, vm) { accountTick++ }
                }
            ) else listOf(
                MenuListRow(
                    "Back up now",
                    if (lastDrive > 0L) "Encrypted · last backup: ${fmtDateTimeFull(lastDrive)}"
                    else "Encrypted with your password · private to this app in your Drive"
                ) {
                    showDriveMenu = false
                    if (demoMode) vm.showToast("Not available in demo mode")
                    else if (!backupBusy) { driveBackupFlow = true; askBackupPassword = true }
                },
                MenuListRow("Restore", "The backup saved in your Drive · replaces everything") {
                    showDriveMenu = false
                    if (demoMode) vm.showToast("Not available in demo mode")
                    else if (!backupBusy) {
                        (context as? MainActivity)?.withDriveToken { token ->
                            if (token == null) vm.showToast("Couldn't connect to Google Drive")
                            else vm.driveRestoreFetch(token)
                        } ?: vm.showToast("Couldn't connect to Google Drive")
                    }
                },
                MenuListRow("Signed in as $email", "Tap to sign out of this app · your Drive backup stays") {
                    showDriveMenu = false
                    autoBackupPrefs.googleEmail = ""
                    autoBackupPrefs.googleName = ""
                    accountTick++
                    vm.showToast("Signed out")
                }
            ),
            onDismiss = { showDriveMenu = false }
        )
    }

    if (showRestoreChoice) {
        MenuListDialog(
            title = "Restore from",
            rows = listOf(
                MenuListRow("A backup file", "Choose an encrypted backup file · replaces everything") {
                    showRestoreChoice = false
                    if (!backupBusy) {
                        runCatching { restoreLauncher.launch(arrayOf("*/*")) }
                            .onFailure { vm.showToast("No file picker available") }
                    }
                },
                MenuListRow("An automatic backup", "Choose one of the backups saved on this phone") {
                    showRestoreChoice = false
                    showLocalAutoBackups = true
                }
            ),
            onDismiss = { showRestoreChoice = false }
        )
    }

    if (askExport) {
        ExportDialog(
            onExport = { accounts, history, projects ->
                askExport = false
                val files = buildList {
                    if (accounts) add("ledger-accounts.csv" to vm.accountsCsv())
                    if (history) add("ledger-history.csv" to vm.historyCsv())
                    if (projects) add("ledger-projects.csv" to vm.projectsCsv())
                }
                if (files.isNotEmpty()) {
                    exportQueue = files
                    exportFailed = false
                    runCatching { exportLauncher.launch(files.first().first) }.onFailure {
                        exportQueue = emptyList()
                        vm.showToast("No file picker available")
                    }
                }
            },
            onDismiss = { askExport = false },
            includeExtras = exportExtras,
            onIncludeExtras = { haptic(Haptic.SELECT); vm.setExportExtras(it) },
            includeProjects = includeProjects,
            onIncludeProjects = { haptic(Haptic.SELECT); vm.setIncludeProjects(it) }
        )
    }

    if (showPrivacyDetails) {
        GlassDialog(
            width = 340.dp,
            onDismissRequest = { showPrivacyDetails = false },
            title = { Text("Privacy details", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    PrivacyItem(
                        "Stays on your phone",
                        "Everything you enter (nicknames, emails, notes, tasks, photos, groups, history, settings) is stored " +
                            "only in this app's private storage. Signing in is optional and there is no server of ours. The app is " +
                            "excluded from Android's automatic cloud backup."
                    )
                    Hairline()
                    PrivacyItem(
                        "Network: logos only",
                        "Only when Logos is set to LogoKit or Logo.dev (not Built-in). Your chosen logo provider (LogoKit or logo.dev) sees " +
                            "the service's website, your own logo key if you entered one, and your IP address, as any web " +
                            "request does. Account names, emails, tasks and history are never sent. Switch it off and the app " +
                            "makes no network requests."
                    )
                    Hairline()
                    PrivacyItem(
                        "What we never do",
                        "No analytics, ads, trackers or crash reporting. Nothing is sold or shared. The app never asks for or " +
                            "stores the passwords of your AI accounts."
                    )
                    Hairline()
                    PrivacyItem(
                        "Backups and permissions",
                        "Manual backups are saved where you choose. Automatic backups stay in private storage (latest five). " +
                            "If you sign in with Google and use Google Drive backup, one encrypted backup is stored in a hidden " +
                            "folder of your own Drive that only this app can read; the app sees only your name and email and that " +
                            "folder, never your other files. Signing out keeps that backup in Drive. " +
                            "Both are AES-256 encrypted; automatic ones use the password you set. Permissions: notifications and " +
                            "exact alarms (reset reminders), run at start-up (restore them after a restart), vibration, the phone's " +
                            "unlock prompt (app lock; the app never sees your fingerprint or face), internet " +
                            "(logos, and Google sign-in and Drive backup if you use them)."
                    )
                    Hairline()
                    PrivacyItem(
                        "Your control",
                        "A photo you pick is copied, resized, into private storage and removed with the account or when you " +
                            "delete it. \"Clear all history\" erases check-ins, current tasks and plans made from check-ins. " +
                            "Uninstalling removes everything the app stored."
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showPrivacyDetails = false }) { Text("Close", color = p.sub) } }
        )
    }

    if (showLicenses) {
        GlassDialog(
            width = 340.dp,
            onDismissRequest = { showLicenses = false },
            title = { Text("Credits & licenses", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    Text("Glass navigation bar", color = p.faint, fontSize = 12.sp)
                    Text("webgl-liquid-glass by Clay Harmon", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Text(LIQUID_GLASS_LICENSE, color = p.sub, fontSize = 12.sp, lineHeight = 16.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showLicenses = false }) { Text("Close", color = p.sub) } },
            dismissButton = {
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/clayharmon/webgl-liquid-glass"))
                        )
                    }.onFailure { vm.showToast("No browser found") }
                }) { Text("Open on GitHub", color = p.accent) }
            }
        )
    }

    if (showLocalAutoBackups) {
        val localBackups = remember(showLocalAutoBackups) {
            File(context.filesDir, "automatic_backups").listFiles()
                ?.filter { it.isFile && it.name.endsWith(".ledgerbak") }
                ?.sortedByDescending { it.lastModified() } ?: emptyList()
        }
        GlassDialog(
            onDismissRequest = { showLocalAutoBackups = false },
            title = { Text("Automatic backups on this phone") },
            text = {
                Column {
                    if (localBackups.isEmpty()) {
                        Text("No automatic backups yet. Choose Daily, Weekly or Monthly to create one.")
                    } else {
                        localBackups.forEach { backup ->
                            TextButton(onClick = {
                                showLocalAutoBackups = false
                                vm.previewRestoreLocal(backup)
                            }) {
                                Column(horizontalAlignment = Alignment.Start) {
                                    Text(backup.name.removePrefix("ledger-auto-").removeSuffix(".ledgerbak"))
                                    Text("${backup.length() / 1024} KB", color = p.sub, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLocalAutoBackups = false }) { Text("Close") } }
        )
    }

    if (showAutoBackupOptions) {
        GlassDialog(
            onDismissRequest = { showAutoBackupOptions = false },
            title = { Text("Automatic backup") },
            text = {
                Column {
                    Text("Choose how often Kyrox saves an encrypted backup to this phone.")
                    listOf(
                        AutoBackupScheduler.DAILY to "Daily",
                        AutoBackupScheduler.WEEKLY to "Weekly",
                        AutoBackupScheduler.MONTHLY to "Monthly",
                        AutoBackupScheduler.OFF to "When I tap Back up (Off)"
                    ).forEach { (value, label) ->
                        TextButton(onClick = {
                            showAutoBackupOptions = false
                            if (value == AutoBackupScheduler.OFF) {
                                autoBackupFrequency = value
                                autoBackupPrefs.autoBackupFrequency = value
                                AutoBackupScheduler.schedule(context, value)
                            } else if (autoBackupPrefs.autoBackupPassword.isNotBlank()) {
                                autoBackupFrequency = value
                                autoBackupPrefs.autoBackupFrequency = value
                                AutoBackupScheduler.schedule(context, value)
                            } else {
                                pendingAutoBackupFrequency = value
                                askAutoBackupPassword = true
                            }
                        }) {
                            Text(label, color = if (autoBackupFrequency == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAutoBackupOptions = false }) { Text("Done") } }
        )
    }

    if (askAutoBackupPassword) {
        PasswordDialog(
            title = "Set automatic backup password",
            message = "Choose a password for scheduled backups. It is protected by Android Keystore on this phone. You will need this same password if you restore one of these backups.",
            confirm = true,
            error = null,
            submitLabel = "Enable",
            onSubmit = { password ->
                val saved = runCatching { AutoBackupPassword.save(context, password) }.isSuccess
                password.fill('\u0000')
                if (saved) {
                    autoBackupPrefs.autoBackupFrequency = pendingAutoBackupFrequency
                    autoBackupFrequency = pendingAutoBackupFrequency
                    AutoBackupScheduler.schedule(context, pendingAutoBackupFrequency)
                    askAutoBackupPassword = false
                    vm.showToast("Automatic backup enabled")
                } else {
                    vm.showToast("Couldn't secure the automatic backup password")
                }
            },
            onDismiss = { askAutoBackupPassword = false }
        )
    }

    if (askBackupPassword) {
        PasswordDialog(
            title = "Set a backup password",
            message = "The backup file is encrypted with this password and you need it to restore. " +
                "If you forget it, the backup can't be opened and the password can't be recovered.",
            confirm = true,
            error = null,
            submitLabel = "Continue",
            onSubmit = { pw ->
                askBackupPassword = false
                vm.setBackupPassword(pw)
                if (driveBackupFlow) {
                    driveBackupFlow = false
                    val act = context as? MainActivity
                    if (act == null) {
                        vm.cancelBackup()
                        vm.showToast("Couldn't connect to Google Drive")
                    } else act.withDriveToken { token ->
                        if (token == null) {
                            vm.cancelBackup()
                            vm.showToast("Couldn't connect to Google Drive")
                        } else vm.driveBackup(token)
                    }
                } else {
                    val name = "ledger-backup-" +
                        java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".ledgerbak"
                    runCatching { backupLauncher.launch(name) }
                        .onFailure { vm.cancelBackup(); vm.showToast("No file picker available") }
                }
            },
            onDismiss = { askBackupPassword = false; driveBackupFlow = false }
        )
    }

    if (restoreNeedsPassword) {
        PasswordDialog(
            title = "Enter backup password",
            message = "Type the password you set when this backup was made.",
            confirm = false,
            error = restorePasswordError,
            submitLabel = "Unlock",
            onSubmit = { vm.unlockRestore(it) },
            onDismiss = { vm.cancelRestore() }
        )
    }

    restorePreview?.let { r ->
        val made = if (r.createdAt > 0L) " made ${fmtDateTimeFull(r.createdAt)}" else ""
        ConfirmDialog(
            title = "Replace current data?",
            message = "This backup$made has ${r.accounts} accounts and ${r.history} history entries. " +
                "Restoring replaces all accounts, history, groups and models now in the app. " +
                "This can't be undone, so back up first if you may need today's data.",
            confirmLabel = "Replace",
            onConfirm = { vm.confirmRestore() },
            onDismiss = { vm.cancelRestore() }
        )
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Clear all history?",
            message = "Every activity-log entry, including check-ins, limit hits and changes, will be erased. Current tasks and plans created from check-ins are also removed. Accounts and plans you made yourself stay.",
            confirmLabel = "Clear",
            onConfirm = {
                confirmClear = false
                vm.clearHistory(null)
            },
            onDismiss = { confirmClear = false }
        )
    }
    if (remindersDialog) {
        RemindersDialog(
            dormantDays = dormantDays,
            dormantNotify = dormantNotify,
            renewalDays = renewalLeadDays,
            onDormantDays = { picked -> vm.setDormantSettings(picked, if (picked == 0) false else dormantNotify) },
            onDormantNotify = { enabled -> vm.setDormantSettings(dormantDays, enabled) },
            onRenewalDays = { vm.setRenewalLeadDays(it) },
            onDismiss = { remindersDialog = false }
        )
    }
    quietTimeTarget?.let { target ->
        val initial = if (target == "start") quietStart else quietEnd
        QuietHoursTimeDialog(
            title = if (target == "start") "Quiet hours start" else "Quiet hours end",
            initialMinutes = initial,
            onDismiss = { quietTimeTarget = null },
            onSave = { picked ->
                if (target == "start") quietStart = picked else quietEnd = picked
                vm.setQuietHours(quietHoursEnabled, quietStart, quietEnd)
                quietTimeTarget = null
            }
        )
    }

}


/**
 * One row for the three reminder settings that used to be separate rows (dormant badge, daily dormant alert,
 * paid-account renewal). The summary shows the current state; tapping opens [RemindersDialog].
 */
@Composable
private fun RemindersRow(dormantDays: Int, renewalDays: Int, onClick: () -> Unit) {
    val p = LocalPalette.current
    val summary = (if (dormantDays == 0) "Dormant off" else "Dormant $dormantDays days") + " \u00B7 " +
        (if (renewalDays == 0) "Renewal off" else "Renewal $renewalDays ${if (renewalDays == 1) "day" else "days"} before")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .pressable(Role.Button, onClick)
            .semantics { contentDescription = "Reminders, $summary" }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Reminders", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(summary, color = p.faint, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
        }
        ChevronGlyph(p.faint)
    }
}

/** One tappable line of a [MenuListDialog]: a name with a short explanation under it. */
private class MenuListRow(val label: String, val sub: String, val onClick: () -> Unit)

/** Small dialog that lists a few actions, so a Settings page can show one row instead of many. */
@Composable
private fun MenuListDialog(title: String, rows: List<MenuListRow>, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = {
            Column {
                rows.forEachIndexed { i, row ->
                    if (i > 0) Hairline()
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .pressable(Role.Button, row.onClick)
                            .padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(row.label, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(row.sub, color = p.sub, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = p.sub) } }
    )
}

@Composable
private fun QuietHoursTimeRow(label: String, minutes: Int, enabled: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (enabled) Modifier.pressable(Role.Button, onClick) else Modifier)
            .semantics { contentDescription = "$label quiet hours time, ${fmt2(minutes / 60, minutes % 60)}" }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = if (enabled) p.text else p.faint, fontSize = 14.sp)
        Spacer(Modifier.weight(1f))
        Text(fmt2(minutes / 60, minutes % 60), color = if (enabled) p.sub else p.faint, fontSize = 14.sp)
        Spacer(Modifier.width(8.dp))
        ChevronGlyph(p.faint, size = 12.dp, rotation = 0f)
    }
}

@Composable
private fun QuietHoursTimeDialog(
    title: String,
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    val p = LocalPalette.current
    var hour by remember(initialMinutes) { mutableStateOf(initialMinutes / 60) }
    var minute by remember(initialMinutes) { mutableStateOf(initialMinutes % 60) }
    // Floating glass card sized to the wheels (the same WheelTimePicker as the Reset time picker).
    GlassDialogShell(onDismissRequest = onDismiss, width = 260.dp) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(title, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            WheelTimePicker(hour, minute, { h, m -> hour = h; minute = m })
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TintButton("Cancel", onDismiss, Modifier.weight(1f))
                FilledButton("Save", { onSave(hour * 60 + minute) }, Modifier.weight(1f))
            }
        }
    }
}

/** A row of equal-width choices (same look as the window presets). Used for the day counts in [RemindersDialog]. */
@Composable
private fun DayChoices(options: List<Int>, selected: Int, label: (Int) -> String, onPick: (Int) -> Unit) {
    val p = LocalPalette.current
    val shape = AppPillShape
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { v ->
            val on = v == selected
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(shape)
                    .background(if (on) p.accent.copy(alpha = 0.20f) else p.insetSurface)
                    .hairlineBorder(shape, if (on) p.accent.copy(alpha = 0.55f) else p.hairline)
                    .pressable(Role.RadioButton) { onPick(v) }
                    .semantics { this.selected = on },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label(v), color = if (on) p.text else p.sub, fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1
                )
            }
        }
    }
}

/**
 * Dormant-account badge threshold, the daily dormant alert and the renewal lead time in one place.
 * Choices apply immediately (no Save button). The daily alert needs a threshold, so it is disabled while that is Off.
 */
@Composable
private fun RemindersDialog(
    dormantDays: Int,
    dormantNotify: Boolean,
    renewalDays: Int,
    onDormantDays: (Int) -> Unit,
    onDormantNotify: (Boolean) -> Unit,
    onRenewalDays: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    GlassDialog(
        width = 340.dp,
        onDismissRequest = onDismiss,
        title = { Text("Reminders", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Dormant accounts", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("Show a badge after this many idle days", color = p.faint, fontSize = 12.sp, lineHeight = 16.sp)
                Spacer(Modifier.height(8.dp))
                DayChoices(
                    options = listOf(0, 14, 30, 60, 90), selected = dormantDays,
                    label = { if (it == 0) "Off" else "${it}d" },
                    onPick = { haptic(Haptic.SELECT); onDormantDays(it) }
                )
                SwitchRow(
                    "Daily alert", "At 9 AM, alert once for accounts idle this long",
                    dormantNotify, onDormantNotify, enabled = dormantDays > 0, inset = 0.dp
                )
                Spacer(Modifier.height(10.dp))
                Text("Paid-account renewal", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("Notify this many days before the billing day", color = p.faint, fontSize = 12.sp, lineHeight = 16.sp)
                Spacer(Modifier.height(8.dp))
                DayChoices(
                    options = Prefs.RENEWAL_LEAD_CHOICES, selected = renewalDays,
                    label = { if (it == 0) "Off" else "${it}d" },
                    onPick = { haptic(Haptic.SELECT); onRenewalDays(it) }
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done", color = p.sub) } }
    )
}

/** MIT notice for webgl-liquid-glass (the glass nav bar). Shown in Settings > Credits > Open-source licenses. */
private const val LIQUID_GLASS_LICENSE =
    "MIT License\n\nCopyright (c) 2026 Clay Harmon\n\n" +
                            "Permission is hereby granted, free of charge, to any person obtaining a copy of this software " +
                            "and associated documentation files (the \"Software\"), to deal in the Software without " +
                            "restriction, including without limitation the rights to use, copy, modify, merge, publish, " +
                            "distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the " +
                            "Software is furnished to do so, subject to the following conditions:\n\n" +
                            "The above copyright notice and this permission notice shall be included in all copies or " +
                            "substantial portions of the Software.\n\n" +
                            "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, " +
                            "INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR " +
                            "PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE " +
                            "FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR " +
                            "OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER " +
                            "DEALINGS IN THE SOFTWARE."
