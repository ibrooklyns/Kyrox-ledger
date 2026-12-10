package com.kyrox.ledger

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** LIGHT and DARK are fixed looks (DARK can switch to pure black, see [Appearance.trueBlack]); AUTO follows the phone. */
enum class ThemeMode { AUTO, LIGHT, DARK }

/**
 * Every AI / LLM service the app knows. [domain] is the built-in website domain used to fetch the logo
 * from LogoKit (a user can override it per service in Settings); [brand] colours the letter badge that
 * is shown while no logo is available. Accounts store the enum NAME, so never rename an entry.
 */
enum class Provider(val label: String, val brand: Color, val domain: String) {
    CLAUDE("Claude", Color(0xFFD97757), "anthropic.com"),
    CHATGPT("ChatGPT", Color(0xFF10A37F), "openai.com"),
    GEMINI("Gemini", Color(0xFF4285F4), "google.com"),
    DEEPSEEK("DeepSeek", Color(0xFF4D6BFE), "deepseek.com"),
    GROK("Grok", Color(0xFF2B2B2E), "x.ai"),
    COPILOT("Microsoft Copilot", Color(0xFF6C5CE7), "copilot.microsoft.com"),
    PERPLEXITY("Perplexity AI", Color(0xFF20808D), "perplexity.ai"),
    GOOGLE_AI_STUDIO("Google AI Studio", Color(0xFF1A73E8), "aistudio.google.com"),
    GITHUB_COPILOT("GitHub Copilot", Color(0xFF24292F), "github.com"),
    CURSOR("Cursor", Color(0xFF3B3B40), "cursor.com"),
    DOUBAO("Doubao", Color(0xFF2F6BFF), "doubao.com"),
    KIMI("Kimi", Color(0xFF2A2A2E), "kimi.com"),
    QWEN("Qwen", Color(0xFF615CED), "qwen.ai"),
    MISTRAL("Mistral AI", Color(0xFFFA520F), "mistral.ai"),
    NOTEBOOKLM("NotebookLM", Color(0xFF34A853), "notebooklm.google.com"),
    LOVABLE("Lovable", Color(0xFFE5484D), "lovable.dev"),
    SUNO("Suno", Color(0xFF3A3A3C), "suno.com"),
    ELEVENLABS("ElevenLabs", Color(0xFF2B2B2E), "elevenlabs.io"),
    KLING("Kling AI", Color(0xFF2B2B2E), "klingai.com"),
    RUNWAY("Runway", Color(0xFF2B2B2E), "runwayml.com"),
    LUMA("Luma AI", Color(0xFF6C5CE7), "lumalabs.ai"),
    ADOBE_FIREFLY("Adobe Firefly", Color(0xFFE5322D), "firefly.adobe.com"),
    DALLE("DALL-E", Color(0xFF10A37F), "openai.com"),
    STABLE_DIFFUSION("Stable Diffusion", Color(0xFF7C3AED), "stability.ai"),
    LEONARDO("Leonardo AI", Color(0xFF8B5CF6), "leonardo.ai"),
    PLAYGROUND("Playground AI", Color(0xFF2F80ED), "playground.com"),
    IDEOGRAM("Ideogram", Color(0xFF2B2B2E), "ideogram.ai"),
    RECRAFT("Recraft", Color(0xFF3A3A3C), "recraft.ai"),
    HUGGING_FACE("Hugging Face", Color(0xFFE5A100), "huggingface.co"),
    META("Meta AI", Color(0xFF0866FF), "meta.ai"),
    OTHER("Other", Color(0xFF636366), "");

    companion object {
        /** An unknown or removed service stays unknown (OTHER); it is never silently turned into another one. */
        fun fromDb(raw: String): Provider = entries.firstOrNull { it.name == raw } ?: OTHER

        /** Understands "claude", "ChatGPT", "gpt", "openai", "Meta AI" … (used by CSV import). */
        fun parse(raw: String): Provider {
            val s = raw.trim().lowercase()
            if (s.isEmpty()) return CLAUDE
            entries.firstOrNull { it.name.lowercase() == s || it.label.lowercase() == s }?.let { return it }
            // Longest label wins, so "GitHub Copilot" is not taken for "Microsoft Copilot" and so on.
            entries.filter { it != OTHER && (s.contains(it.label.lowercase()) || s.contains(it.name.lowercase())) }
                .maxByOrNull { it.label.length }
                ?.let { return it }
            return when {
                s.contains("gpt") || s.contains("openai") -> CHATGPT
                s.contains("bard") -> GEMINI
                s.contains("llama") || s.contains("meta") -> META
                else -> OTHER
            }
        }
    }
}
/** Subscription plan of an account. FREE is the default for new and existing accounts. */
enum class Plan {
    FREE, PAID;

    companion object {
        fun fromDb(raw: String): Plan = entries.firstOrNull { it.name == raw } ?: FREE
    }
}

/**
 * Longest group name that can be typed. It keeps every group pill in the Accounts tab compact.
 * Longer names saved by older versions are kept and simply shown with an ellipsis.
 */
const val GROUP_NAME_MAX = 12

/** Collapses runs of whitespace and trims: what a name is stored as. */
fun cleanName(s: String): String = s.trim().replace(Regex("\\s+"), " ")

/** Key for comparing names: ignores case, outer spaces and repeated inner spaces. */
fun nameKey(s: String): String = cleanName(s).lowercase()

/** Longest task title: fits one line on most phones and wraps to two on narrow screens or large text. */
const val TASK_TITLE_MAX = 30

/**
 * Splits an old, single-field task note into (title, details) for the migration. The title is the
 * first line trimmed to [TASK_TITLE_MAX]. The details keep the whole original text, so nothing
 * is lost; the only exception is a one-line note that already fits the title, which becomes just
 * the title (the details would only repeat it).
 */
fun legacyTaskSplit(text: String): Pair<String, String> {
    val t = text.trim()
    if (t.isEmpty()) return "" to ""
    val title = t.lineSequence().first().trim().take(TASK_TITLE_MAX).trimEnd()
    val repeatsTitle = !t.contains('\n') && t.length <= TASK_TITLE_MAX
    return title to (if (repeatsTitle) "" else t)
}

/** Title and details as one text (title, a line break, details). Used where a task travels as a single string. */
fun composeTask(title: String, details: String): String {
    val t = title.trim()
    val d = details.trim()
    return when {
        t.isEmpty() -> d
        d.isEmpty() -> t
        else -> "$t\n$d"
    }
}

/** Reverse of [composeTask]; also accepts plain old notes. Never drops any text. */
fun splitTask(text: String): Pair<String, String> {
    val t = text.trim()
    if (t.isEmpty()) return "" to ""
    val nl = t.indexOf('\n')
    val first = (if (nl < 0) t else t.substring(0, nl)).trim()
    val rest = if (nl < 0) "" else t.substring(nl + 1).trim()
    return if (first.length <= TASK_TITLE_MAX) first to rest
    else first.take(TASK_TITLE_MAX).trimEnd() to t
}

/** What a card shows as the task: the stored title, or one worked out from older data. */
val Account.displayTitle: String
    get() = taskTitle.ifBlank { legacyTaskSplit(lastTask).first }

/** The task details as shown in the editors: the stored details, unless they only repeat the title. */
val Account.displayDetails: String
    get() = if (lastTask.trim() == displayTitle) "" else lastTask

/** Gives an account from an older backup (no task titles) a title, the same way the database migration does. */
fun Account.withTaskTitles(): Account {
    var a = this
    if (a.taskTitle.isBlank() && a.lastTask.isNotBlank()) {
        val (t, d) = legacyTaskSplit(a.lastTask)
        a = a.copy(taskTitle = t, lastTask = d)
    }
    if (a.prevTaskTitle.isBlank() && a.prevTask.isNotBlank()) {
        val (t, d) = legacyTaskSplit(a.prevTask)
        a = a.copy(prevTaskTitle = t, prevTask = d)
    }
    return a
}

/** A user-created group: a name and an optional description. Members are accounts whose `group` equals [name]. */
data class GroupInfo(val name: String, val description: String = "")

/** How the cards in the Groups tab are ordered. My order follows the order set in "Group order". */
enum class GroupSort(val label: String) { MANUAL("My order"), NAME("Name A–Z"), SIZE("Most accounts") }

enum class SortMode(val label: String) {
    /** Activity: the provider with the most active (ready) accounts first, accounts by activity inside it. */
    DEFAULT("Default"),
    MANUAL("My order"), SOONEST("Resets soonest"), LATEST("Resets latest"), NAME("Name A–Z")
}

/**
 * The Default order. Providers are ranked by how many of their accounts are active (ready now), then by
 * how many are waiting, then by how many accounts they have, then by their place in [Provider]. Inside a
 * provider the accounts go ready first (in My order), then waiting (soonest reset first), then not in
 * use. Providers are never interleaved, so each one forms one run that the Accounts tab can head with its name.
 */
fun sortByProviderActivity(list: List<Account>, now: Long): List<Account> {
    val byProvider = list.groupBy { it.provider }
    val rank = byProvider.entries.sortedWith(
        compareBy<Map.Entry<Provider, List<Account>>>(
            { -it.value.count { a -> a.isReady(now) } },
            { -it.value.count { a -> a.isWaiting(now) } },
            { -it.value.size },
            { it.key.ordinal }
        )
    )
    val within = compareBy<Account>(
        { if (!it.active) 2 else if (it.isReady(now)) 0 else 1 },
        { if (it.active && it.resetAt > now) it.resetAt else 0L }
    )
    return rank.flatMap { (_, accounts) -> accounts.sortedWith(within) }
}

/**
 * The running accounts, newest start first. "Started" is the latest check-in; ties keep the user's own
 * order ([Account.position]) and then the id, so the block never reshuffles between refreshes.
 */
fun runningByStart(list: List<Account>, now: Long): List<Account> =
    list.filter { it.isRunning(now) }
        .sortedWith(compareByDescending<Account> { it.lastCheckIn }.thenBy { it.position }.thenBy { it.id })

/** READY = fresh window; RUNNING = window open, limit not hit; COOLING = limit hit, waiting for the reset. */
enum class StatusFilter { ALL, READY, RUNNING, COOLING, NOT_IN_USE }

/** Filters combine: status + AI service are applied together, then the sort. (Groups use the pills.) */
data class ListFilter(
    val status: StatusFilter = StatusFilter.ALL,
    val provider: Provider? = null
) {
    val isDefault: Boolean get() = status == StatusFilter.ALL && provider == null
    /** How many filters are on (shown as "Filter · 2"). */
    val activeCount: Int get() = (if (status != StatusFilter.ALL) 1 else 0) + (if (provider != null) 1 else 0)
}

/** One place for what each status means, so the list and the Filter sheet's tile counts always agree. */
fun Account.matchesStatus(status: StatusFilter, now: Long): Boolean = when (status) {
    StatusFilter.ALL -> true
    StatusFilter.READY -> isReady(now)
    StatusFilter.RUNNING -> isRunning(now)
    StatusFilter.COOLING -> isCooling(now)
    StatusFilter.NOT_IN_USE -> !active
}

fun applyFilter(accounts: List<Account>, filter: ListFilter, sort: SortMode, now: Long): List<Account> {
    var list = accounts
    filter.provider?.let { pr -> list = list.filter { it.provider == pr } }
    list = list.filter { it.matchesStatus(filter.status, now) }
    return when (sort) {
        SortMode.DEFAULT -> sortByProviderActivity(list, now)
        SortMode.MANUAL -> list
        SortMode.SOONEST -> list.sortedWith(
            compareBy<Account>({ !it.active }, { if (it.openRun) Long.MAX_VALUE else if (it.resetAt <= now) 0L else it.resetAt })
        )
        SortMode.LATEST -> list.sortedWith(
            compareBy<Account>(
                { if (!it.active) 2 else if (it.isReady(now)) 1 else 0 },
                { -it.resetAt }
            )
        )
        SortMode.NAME -> list.sortedBy { it.name.lowercase() }
    }
}

data class Account(
    val id: Long,
    val name: String,
    val email: String,
    val group: String = "",
    val note: String = "",
    val active: Boolean = true,
    val notifyOn: Boolean = true,
    /** Use a silent, low-importance notification channel for this account. */
    val quietAlerts: Boolean = false,
    val resetAt: Long = 0L,
    /** Details of the current task (free text, may be empty). The short headline is [taskTitle]. */
    val lastTask: String = "",
    /** Short headline of the current task, shown on the cards. Blank = fall back to [displayTitle]. */
    val taskTitle: String = "",
    val lastCheckIn: Long = 0L,
    val position: Int = 0,
    val provider: Provider = Provider.CLAUDE,
    val photo: String = "",
    /** History row written by the latest check-in; 0 = nothing to cancel. */
    val undoHistId: Long = 0L,
    /** State before the latest check-in, restored by "Cancel check-in". */
    val prevResetAt: Long = 0L,
    val prevActive: Boolean = true,
    val prevTask: String = "",
    val prevTaskTitle: String = "",
    val prevCheckIn: Long = 0L,
    /** Name of the LLM model chosen from the catalog; blank = none. Stored as text. */
    val model: String = "",
    val plan: Plan = Plan.FREE,
    /** Monthly budget (plain number, no currency). Only meaningful for PAID; null = not set. */
    val budget: Double? = null,
    /** Billing day for paid subscriptions; null means no renewal tracking. */
    val billingDay: Int? = null,
    val bestFor: Set<Skill> = emptySet(),
    /**
     * The limit was hit (marked by hand, or by "move on"). With a timer still ahead the account is
     * COOLING; without this flag a timer ahead is a RUNNING window that can still be used.
     */
    val limited: Boolean = false,
    /** [limited] before the latest check-in, restored by "Cancel check-in". */
    val prevLimited: Boolean = false,
    /**
     * Checked in on a service with no timed window (window set to Off). There is no reset time, so the
     * account is RUNNING (counting up from the check-in) until it is finished, a limit is marked, or the
     * task is handed off. Always false while [resetAt] is set.
     */
    val openRun: Boolean = false,
    /** [openRun] before the latest check-in, restored by "Cancel check-in". */
    val prevOpenRun: Boolean = false,
    /**
     * Id of the history row (the check-in) this account's current task belongs to; 0 = none. Unlike
     * [undoHistId] it is never dropped by a timer edit or a handoff, so a title typed later always lands
     * on the check-in it describes.
     */
    val currentCheckInId: Long = 0L,
    /** [currentCheckInId] before the latest check-in, restored by "Cancel check-in". */
    val prevCurrentCheckInId: Long = 0L
)

/** Budget as shown to the user: whole numbers without decimals, otherwise up to 2 decimals. */
fun fmtBudget(v: Double): String =
    if (v == Math.floor(v) && v < 1e15) v.toLong().toString()
    else String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

/**
 * User-controlled look: text size, two accent colours and how see-through the nav bar and sheets are.
 * [accent] tints the nav bar (soft); [contentAccent] colours the nav bar
 * icons and titles, group names and account names.
 */
data class Appearance(
    val fontScale: Float = 1f,
    val accent: AccentPick = AccentPick(),
    val contentAccent: AccentPick = AccentPick(),
    /** 0..1, 0.5 = the designed default. */
    val transparency: Float = 0.5f,
    /** Dark themes only: pure black page and cards instead of the dark grey. */
    val trueBlack: Boolean = false,
    /** Dark themes: a faint white tint on dialogs, menus and the nav bar so they separate from the page. On by default. */
    val glassTint: Boolean = true,
    /** false = [accent] drives the content colours too; true = [contentAccent] is picked on its own. */
    val separateContent: Boolean = false
)

/** The pieces of an account card that can be switched off. The name is always shown. */
enum class CardPart(val label: String, val hint: String, val bit: Int) {
    AVATAR("Profile picture", "The round avatar on the left", 1),
    LOGO("Provider badge", "The small AI service badge next to the name", 32),
    EMAIL("Email address", "The line under the name", 2),
    TASK("Task title", "The task bar at the bottom of the card", 4),
    WINDOW("Window length", "Time left and the exact reset time", 8),
    STATUS("Account status", "The Ready / Running / Cooling pill", 16),
    RATING("Power rating", "The power tab on the card's top-left corner", 64)
}

/** Which card parts are shown. Everything is on by default. Stored as a bitmask of [CardPart.bit]. */
@JvmInline
value class CardToggles(val mask: Int = ALL) {
    fun shows(part: CardPart): Boolean = mask and part.bit != 0
    fun with(part: CardPart, on: Boolean): CardToggles =
        CardToggles(if (on) mask or part.bit else mask and part.bit.inv())

    companion object {
        const val ALL = 127
    }
}

/**
 * Card-content switches: [global] applies to every group that has no choice of its own; [perGroup]
 * holds the groups that were set from their own menu (key = group name, lower case).
 */
data class CardTogglesState(
    val global: CardToggles = CardToggles(),
    val perGroup: Map<String, CardToggles> = emptyMap()
) {
    fun forGroup(group: String): CardToggles = perGroup[group.trim().lowercase()] ?: global
}

val AccentChoices = listOf(
    Color(0xFF0A84FF), Color(0xFF30B0C7), Color(0xFF30D158),
    Color(0xFFFF9F0A), Color(0xFFFF375F), Color(0xFFBF5AF2)
)

/** Index of the colour-picker choice: always the last option, right after [AccentChoices]. */
val ACCENT_CUSTOM = AccentChoices.size + 1

const val DEFAULT_CUSTOM_ACCENT = 0xFF0A84FF.toInt()

/**
 * One accent setting. [index]: 0 = Auto (the app's own default, nothing altered),
 * 1..[AccentChoices].size = a preset, [ACCENT_CUSTOM] = the colour picked in the picker ([custom]).
 * [custom] is kept even while a preset is selected so the picker reopens on the last pick.
 */
data class AccentPick(val index: Int = 0, val custom: Int = DEFAULT_CUSTOM_ACCENT) {
    /** The chosen colour, or null for Auto. */
    val color: Color?
        get() = when (index) {
            in 1..AccentChoices.size -> AccentChoices[index - 1]
            ACCENT_CUSTOM -> Color(custom or 0xFF000000.toInt())
            else -> null
        }
}

/** Key under which the last expanded account id is stored in the `app_state` table. */
const val STATE_LAST_EXPANDED = "last_expanded_account"

/** Persisted UI state: the account card that was expanded last (null = none). */
data class ExpandedState(val accountId: Long? = null)

enum class ThreadStatus { ACTIVE, WAITING, PLANNED, DONE }

data class WorkThread(
    val id: Long,
    val title: String,
    val status: ThreadStatus = ThreadStatus.ACTIVE,
    val priority: Int = 2,
    val due: Long? = null,
    val preferredProvider: Provider? = null,
    val nextStep: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    /** Who made the plan: [ThreadSource.CHECK_IN], [ThreadSource.MANUAL], or blank for plans from before this was tracked. */
    val source: String = "",
    val briefGoal: String = "",
    val briefDecisions: String = "",
    val briefState: String = "",
    val briefAt: Long = 0L,
    val needs: Skill? = null
)

enum class Skill(val label: String) {
    CODE("Code"), WRITE("Write"), RESEARCH("Research"), MEDIA("Media"), ANALYSIS("Analysis");

    companion object {
        fun fromDb(value: String?): Skill? =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }
    }
}

fun skillsFromCsv(value: String?): Set<Skill> = value.orEmpty()
    .split(',')
    .mapNotNull { Skill.fromDb(it) }
    .toSet()

fun skillsToCsv(skills: Set<Skill>): String =
    Skill.entries.filter { it in skills }.joinToString(",") { it.name }

const val BRIEF_FIELD_MAX = 600
const val CHECKPOINT_MAX = 6000
const val CHECKPOINT_LIMIT = 20

data class Checkpoint(
    val id: Long,
    val threadId: Long,
    val accountId: Long?,
    val provider: Provider,
    val ts: Long,
    val text: String,
    val source: String = CheckpointSource.MANUAL
)

object CheckpointSource {
    const val MANUAL = "MANUAL"
    const val SHARED = "SHARED"
}

fun newestCheckpointsPerThread(checkpoints: List<Checkpoint>, limit: Int = CHECKPOINT_LIMIT): List<Checkpoint> =
    checkpoints.groupBy { it.threadId }.values
        .flatMap { rows -> rows.sortedWith(compareByDescending<Checkpoint> { it.ts }.thenByDescending { it.id }).take(limit.coerceAtLeast(0)) }

data class SlotBooking(
    val id: Long,
    val threadId: Long,
    val accountId: Long,
    val slotAt: Long,
    val createdAt: Long,
    val done: Boolean = false
)

/** How a plan came to exist. Only check-in plans are removed by "Clear all history". */
object ThreadSource {
    const val CHECK_IN = "CHECK_IN"
    const val MANUAL = "MANUAL"
}

data class HistoryEntry(
    val id: Long,
    val accountId: Long,
    val ts: Long,
    val task: String,
    val threadId: Long? = null,
    val kind: String? = null,
    val pinned: Boolean = false,
    /** How a check-in came about (see [HistoryVia]); null for older rows and non-check-in rows. */
    val via: String? = null,
    /** For a handoff check-in ([HistoryVia.PASSED]): the account that passed the task. Null for other rows and older handoffs. */
    val fromAccountId: Long? = null
)

const val HOUR_MS = 3_600_000L
const val MINUTE_MS = 60_000L

/** Usage-window bounds: 10 minutes to 12 hours, moving in 10-minute steps. */
const val WINDOW_STEP_MINUTES = 10
const val MIN_WINDOW_MINUTES = 10
const val MAX_WINDOW_MINUTES = 720
const val DEFAULT_WINDOW_MINUTES = 300

/** Rounds to the nearest 10 minutes and keeps the value inside the allowed window range. */
fun snapWindowMinutes(minutes: Int): Int =
    (((minutes + WINDOW_STEP_MINUTES / 2) / WINDOW_STEP_MINUTES) * WINDOW_STEP_MINUTES)
        .coerceIn(MIN_WINDOW_MINUTES, MAX_WINDOW_MINUTES)

/** "40 min", "5 h", "1 h 30 min". */
fun fmtWindow(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "$m min"
        m == 0 -> "$h h"
        else -> "$h h $m min"
    }
}
const val DAY_MS = 86_400_000L

/** An account is "ready" when it is in use and its reset time has passed (or was never set). */
fun Account.isReady(now: Long): Boolean = active && !openRun && resetAt <= now

/** RUNNING: a window is open and the limit has not been hit, so the account can still be used. */
fun Account.isRunning(now: Long): Boolean = active && ((resetAt > now && !limited) || openRun)

/** COOLING: the limit was hit and the account waits for its reset. */
fun Account.isCooling(now: Long): Boolean = active && resetAt > now && limited

/** "Checked in" = the latest check-in is still cancellable and its timer is still running. */
fun Account.isCheckedIn(now: Long): Boolean = undoHistId > 0 && active && (resetAt > now || openRun)

/**
 * Whether the card offers "Undo check-in". Not while Cooling: a limit was hit (by hand or by a handoff), and undoing
 * the check-in would make an account Ready that really is limited. Use "Cancel limit" first for a mis-tap.
 */
fun Account.canUndoCheckIn(now: Long): Boolean = isCheckedIn(now) && !limited

/**
 * The account after its reset time is set by hand. A timer set on a ready account means it is blocked until
 * then (limit hit), and there is no check-in behind it to undo. Editing the time of a timer that is already
 * ahead keeps its state: a running window stays running, and its check-in can still be undone.
 */
fun Account.withManualTimer(resetAt: Long, now: Long): Account {
    val timerAhead = active && this.resetAt > now
    return copy(
        resetAt = resetAt, active = true, openRun = false,
        limited = if (timerAhead) limited else true,
        undoHistId = if (timerAhead) undoHistId else 0L
    )
}

/**
 * Handoff Undo restores snapshots, so it is only safe while both accounts are still as the move left them
 * (their place in the list does not count). Returns the name of the first account that changed, or null.
 */
fun handoffChangedAccount(
    fromNow: Account?, fromAfter: Account?, toNow: Account?, toAfter: Account?,
    fromName: String, toName: String
): String? = when {
    fromNow == null || fromAfter == null || fromNow.copy(position = 0) != fromAfter.copy(position = 0) -> fromName
    toNow == null || toAfter == null || toNow.copy(position = 0) != toAfter.copy(position = 0) -> toName
    else -> null
}

/** Forgets the "Undo check-in" snapshot: nothing is left to cancel. */
fun Account.withoutUndo(): Account = copy(
    undoHistId = 0L, prevResetAt = 0L, prevActive = true, prevTask = "", prevTaskTitle = "",
    prevCheckIn = 0L, prevLimited = false, prevOpenRun = false, prevCurrentCheckInId = 0L
)

/**
 * The account that hands its task away: it is limited until [limitedUntil]. Its "Undo check-in" survives only if
 * the window was still open when the handoff was confirmed; if it had already ended, that check-in is old
 * history and must not be cancelable from the new limit.
 */
fun Account.afterHandoffAway(limitedUntil: Long, now: Long): Account {
    val windowOpen = isRunning(now) || isCooling(now)
    val limitedNow = copy(resetAt = limitedUntil, limited = true, openRun = false)
    return if (windowOpen) limitedNow else limitedNow.withoutUndo()
}

/** In use but not available: a timer is ahead (RUNNING or COOLING), or it runs with no timer ([openRun]). */
fun Account.isWaiting(now: Long): Boolean = active && (resetAt > now || openRun)

/** "2h 10m" / "1d 3h" / "45m": a length of time, for a run that has no end time. */
fun fmtElapsed(ms: Long): String {
    val totalMin = (ms / 60_000L).toInt().coerceAtLeast(0)
    val d = totalMin / 1440
    val h = (totalMin % 1440) / 60
    val m = totalMin % 60
    return when {
        d > 0 -> "${d}d ${h}h"
        h > 0 -> "${h}h ${m}m"
        else -> "${m}m"
    }
}

/** A run with no end time that has gone on this long is shown in the warning colour ("still running?"). */
const val OPEN_RUN_STALE_MS = 24L * 60L * 60_000L

/** Next time the clock shows hour:minute (today if still ahead, otherwise tomorrow). */
fun nextOccurrence(hour: Int, minute: Int): Long {
    val c = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    if (c.timeInMillis <= System.currentTimeMillis()) c.add(Calendar.DAY_OF_YEAR, 1)
    return c.timeInMillis
}

/**
 * The single source of truth for "when does a window that starts at [startMs] end".
 * It is exactly [windowMinutes] later, measured on whole minutes (the seconds of the start are
 * dropped), so a 5 h window checked in at 12:03 ends at 17:03 and the countdown starts at 5h 0m.
 * Check-in, the check-in sheet preview and the notification button all use this, so they cannot
 * disagree. The window length is already snapped to 10-minute steps; the end time is not rounded.
 */
fun windowEnd(startMs: Long, windowMinutes: Int): Long {
    val wholeMinute = startMs - Math.floorMod(startMs, MINUTE_MS)
    return wholeMinute + windowMinutes * MINUTE_MS
}

/** Rounds a moment up to the next minute that is a multiple of 10 (…:00, :10, :20 …). Used only for the default of the manual time picker. */
fun roundUp10(ms: Long): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = ms
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    c.add(Calendar.MINUTE, 1)
    val r = c.get(Calendar.MINUTE) % 10
    if (r != 0) c.add(Calendar.MINUTE, 10 - r)
    return c.timeInMillis
}

fun hourOf(ms: Long): Int {
    val c = Calendar.getInstance()
    c.timeInMillis = ms
    return c.get(Calendar.HOUR_OF_DAY)
}

fun minuteOf(ms: Long): Int {
    val c = Calendar.getInstance()
    c.timeInMillis = ms
    return c.get(Calendar.MINUTE)
}

fun startOfDay(ms: Long): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = ms
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

fun fmt2(hour: Int, minute: Int): String = String.format(Locale.US, "%02d:%02d", hour, minute)

fun fmtTime(ms: Long): String = fmt2(hourOf(ms), minuteOf(ms))

fun fmtRemaining(ms: Long): String {
    val totalMin = ((ms + 59_999L) / 60_000L).toInt().coerceAtLeast(0)
    val d = totalMin / 1440
    val h = (totalMin % 1440) / 60
    val m = totalMin % 60
    return when {
        d > 0 -> "${d}d ${h}h"
        h > 0 -> "${h}h ${m}m"
        else -> "${m}m"
    }
}

fun fmtDateTime(ms: Long): String =
    SimpleDateFormat("EEE d MMM · HH:mm", Locale.getDefault()).format(Date(ms))

fun fmtDateTimeFull(ms: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ms))

fun fmtAgo(ms: Long, now: Long): String {
    val diff = (now - ms).coerceAtLeast(0L)
    val min = diff / 60_000L
    return when {
        ms <= 0L -> "never"
        min < 1 -> "just now"
        min < 60 -> "${min}m ago"
        min < 1440 -> "${min / 60}h ago"
        else -> "${min / 1440}d ago"
    }
}


/**
 * Window length of one service when it differs from the default (minutes). The ViewModel keeps [current]
 * up to date; it is Compose state, so every screen that reads it through [windowFor] redraws when it
 * changes. Code that can run without the ViewModel (notifications) passes Prefs.providerWindows explicitly.
 */
/** Override value meaning "this service has no timed window" (weekly or monthly allowance only). */
const val NO_WINDOW = 0

/** Like [snapWindowMinutes], but keeps [NO_WINDOW] as it is. */
fun snapOrOff(minutes: Int): Int = if (minutes <= NO_WINDOW) NO_WINDOW else snapWindowMinutes(minutes)

/** "Off" for [NO_WINDOW], otherwise "3 h". */
fun fmtProviderWindow(minutes: Int): String = if (minutes == NO_WINDOW) "Off" else fmtWindow(minutes)

object ProviderWindows {
    var current: Map<Provider, Int> by mutableStateOf(emptyMap())

    /** "CLAUDE:300,CHATGPT:180"; entries that are unknown or out of range are dropped. */
    fun serialize(m: Map<Provider, Int>): String =
        m.entries.sortedBy { it.key.name }.joinToString(",") { "${it.key.name}:${snapOrOff(it.value)}" }

    fun parse(raw: String): Map<Provider, Int> = raw.split(',').mapNotNull { part ->
        val bits = part.split(':')
        val provider = bits.getOrNull(0)?.let { n -> Provider.entries.firstOrNull { it.name == n } }
        val minutes = bits.getOrNull(1)?.toIntOrNull()
        if (provider == null || minutes == null) null else provider to snapOrOff(minutes)
    }.toMap()
}

/** Length used for countdown maths. A service set to [NO_WINDOW] falls back to the default here; see [checkInMinutes]. */
fun windowFor(a: Account, globalMinutes: Int, overrides: Map<Provider, Int> = ProviderWindows.current): Int =
    snapWindowMinutes(overrides[a.provider]?.takeIf { it != NO_WINDOW } ?: globalMinutes)

/** False when the account's service has no timed window, so a check-in starts no countdown. */
fun hasWindow(a: Account, overrides: Map<Provider, Int> = ProviderWindows.current): Boolean =
    overrides[a.provider] != NO_WINDOW

/** What a check-in should schedule: the window length, or [NO_WINDOW] for "no reset time". */
fun checkInMinutes(a: Account, globalMinutes: Int, overrides: Map<Provider, Int> = ProviderWindows.current): Int =
    if (hasWindow(a, overrides)) windowFor(a, globalMinutes, overrides) else NO_WINDOW
