package com.kyrox.ledger

import kotlin.math.roundToInt

/**
 * The questions of the window rating flow. Every answer is a 1-based option number; a question that was
 * skipped is simply not answered (null). Only [LASTED] feeds the power score; the others add detail to the
 * rating history.
 */
enum class RatingQ(val short: String, val title: String, val options: List<String>) {
    LASTED("Lasted", "How long did it last?", listOf("<5m", "10m", "20m", "1h", "Full")),
    OUTCOME("Outcome", "How was the outcome?", listOf("Poor", "OK", "Good", "Great")),
    UNDERSTOOD("Understood", "Did it understand your prompt?", listOf("Missed", "Partly", "Mostly", "Nailed")),
    CONTEXT("Context", "Did it keep the context?", listOf("Forgot", "Some", "Most", "All")),
    SPEED("Speed", "How was the speed?", listOf("Slow", "Normal", "Fast"))
}

/**
 * One rated check-in window of one account. [histId] is the check-in (history row) it rates, so a window
 * is rated once and re-rating replaces the answers. A row with no answers at all means the prompt was
 * dismissed (Later / Skip) and is ignored by the power score.
 */
data class WindowRating(
    val accountId: Long,
    val histId: Long,
    val ts: Long,
    val lasted: Int? = null,
    val outcome: Int? = null,
    val understood: Int? = null,
    val context: Int? = null,
    val speed: Int? = null
) {
    fun answer(q: RatingQ): Int? = when (q) {
        RatingQ.LASTED -> lasted
        RatingQ.OUTCOME -> outcome
        RatingQ.UNDERSTOOD -> understood
        RatingQ.CONTEXT -> context
        RatingQ.SPEED -> speed
    }

    fun with(q: RatingQ, value: Int?): WindowRating = when (q) {
        RatingQ.LASTED -> copy(lasted = value)
        RatingQ.OUTCOME -> copy(outcome = value)
        RatingQ.UNDERSTOOD -> copy(understood = value)
        RatingQ.CONTEXT -> copy(context = value)
        RatingQ.SPEED -> copy(speed = value)
    }

    val hasAnswers: Boolean get() = RatingQ.entries.any { answer(it) != null }
}

/** The power score averages the "Lasted" answer of this many most recent windows. */
const val POWER_WINDOWS = 5

/** The per-question averages in the history use this many most recent windows. */
const val POWER_DETAIL_ROWS = 10

/** A return prompt waits this long after a check-in (so it never shows right after checking in)... */
const val RATING_MIN_AGE_MS = 3 * 60_000L

/** ...and stops being offered this long after it. */
const val RATING_MAX_AGE_MS = 12 * 3_600_000L

/**
 * [value] is 1.0 to 5.0 (the average "Lasted" option number over the last [POWER_WINDOWS] windows that
 * answered it), [windows] how many windows it is based on, [filled] the value rounded to 1..5 (the ring and
 * pips), [averages] the average option number per answered question over the last [POWER_DETAIL_ROWS] windows.
 */
data class AccountPower(
    val value: Double,
    val windows: Int,
    val filled: Int,
    val averages: Map<RatingQ, Double>
)

/** Power of one account from its ratings (any order); null while no window has a "Lasted" answer. */
fun powerOf(ratings: List<WindowRating>): AccountPower? {
    val recent = ratings.sortedByDescending { it.ts }
    val lasted = recent.mapNotNull { it.lasted }.take(POWER_WINDOWS)
    if (lasted.isEmpty()) return null
    val value = lasted.average()
    val detail = recent.take(POWER_DETAIL_ROWS)
    val averages = HashMap<RatingQ, Double>()
    RatingQ.entries.forEach { q ->
        val xs = detail.mapNotNull { it.answer(q) }
        if (xs.isNotEmpty()) averages[q] = xs.average()
    }
    return AccountPower(value, lasted.size, value.roundToInt().coerceIn(1, 5), averages)
}

/** Power per account id; accounts without a score are left out. */
fun powerByAccount(all: List<WindowRating>): Map<Long, AccountPower> {
    val out = HashMap<Long, AccountPower>()
    all.groupBy { it.accountId }.forEach { (id, list) -> powerOf(list)?.let { out[id] = it } }
    return out
}

/**
 * The window to offer for rating when the person is back: the active account with the newest check-in that
 * is between [RATING_MIN_AGE_MS] and [RATING_MAX_AGE_MS] old and has no rating row yet (answered or dismissed).
 */
fun pendingWindow(accounts: List<Account>, ratings: List<WindowRating>, now: Long): Account? {
    val rated = HashSet<Long>()
    ratings.forEach { rated += it.histId }
    return accounts
        .filter { a ->
            a.active && a.currentCheckInId > 0L && a.lastCheckIn > 0L &&
                (now - a.lastCheckIn) in RATING_MIN_AGE_MS..RATING_MAX_AGE_MS &&
                a.currentCheckInId !in rated
        }
        .maxByOrNull { it.lastCheckIn }
}

/** Option label for an average option number. */
fun optionLabel(q: RatingQ, average: Double): String =
    q.options[average.roundToInt().coerceIn(1, q.options.size) - 1]

/** "Typically lasts ..." wording for a rounded power (1..5). */
fun typicalLastedText(filled: Int): String = when (filled.coerceIn(1, 5)) {
    1 -> "Typically lasts under 5m"
    2 -> "Typically lasts about 10m"
    3 -> "Typically lasts about 20m"
    4 -> "Typically lasts about 1h"
    else -> "Typically lasts the full window"
}

/** One decimal with a dot, whatever the phone's language ("4.1"). */
fun fmtPower(value: Double): String = String.format(java.util.Locale.US, "%.1f", value)
