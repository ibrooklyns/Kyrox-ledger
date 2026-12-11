package com.kyrox.ledger

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The Up next picker. It stands alone: it never reads list order, sort, filter or reorder.
 *
 *   Score = Idle x Fav x SwipePenalty x Variety x Match x Match
 *
 * - Idle: how cold the account is, relative to its own usage window (log curve, capped).
 * - Fav: how much the person favours it, from their own choices (recent choices count more).
 * - SwipePenalty: a short, fading "not now" after being swiped off the card.
 * - Variety: a small boost for an account that has not had a turn while others did.
 *
 * Ties are decided by the algorithm's own rules only: higher score, then colder, then fewer
 * total picks, then account id.
 */

/** How a check-in (or a swipe) came about. Stored as text in the pick_events table. */
object PickKind {
    /** Accepted the Up next suggestion as shown. The picker's own choice, so it earns no favour. */
    const val UP_NEXT = "UPNEXT"
    /** Checked in from Up next after swiping other suggestions away first. */
    const val SWIPED = "SWIPED"
    /** Chose it from the list, a sheet or an automation naming the account. */
    const val MANUAL = "MANUAL"
    /** A check-in from before picks were tracked, read from the history. Source unknown, no favour. */
    const val LEGACY = "LEGACY"
    /** Swiped off the Up next card. */
    const val SWIPE = "SWIPE"
}

data class PickEvent(
    val accountId: Long,
    val ts: Long,
    val kind: String,
    /** For [PickKind.SWIPED]: how many suggestions were swiped away before this pick. */
    val swipes: Int = 0
)

internal object PickTuning {
    const val IDLE_CAP = 20.0
    const val FAV_FLOOR = 0.6
    const val FAV_SPAN = 1.4
    const val FAV_HALF_LIFE_DAYS = 14.0
    /** Favour points that count as a full favourite (about four fresh deliberate picks). */
    const val FAV_FULL_POINTS = 4.0
    const val SWIPE_HALF_LIFE_HOURS = 3.0
    const val SWIPE_MAX_CUT = 0.6
    const val VARIETY_STEP = 0.08
    const val VARIETY_MAX_TURNS = 5
    const val MATCH_BOOST = 1.25
    const val MATCH_MISMATCH = 0.85
    /** A swipe run ends at the next check-in, or after this long. */
    const val SESSION_MS = 6 * HOUR_MS
    /** Most recent events the picker looks at. */
    const val EVENT_LIMIT = 600

    const val W_MANUAL = 1.0
    const val W_SWIPED_BASE = 1.0
    const val W_SWIPED_PER_SWIPE = 0.2
    const val W_SWIPED_MAX_BONUS = 0.6
    /** Zero on purpose: counting the picker's own suggestions would make it reinforce itself. */
    const val W_UP_NEXT = 0.0
    const val W_LEGACY = 0.0
}

internal fun matchFactor(account: Account, needs: Skill?): Double = when {
    needs == null || account.bestFor.isEmpty() -> 1.0
    needs in account.bestFor -> PickTuning.MATCH_BOOST
    else -> PickTuning.MATCH_MISMATCH
}

private class Scored(
    val account: Account,
    val score: Double,
    val favRatio: Double,
    val variety: Double,
    val match: Double,
    val matchedSkill: Skill?,
    val picks: Int
)

private fun decay(ageMs: Long, halfLifeMs: Double): Double =
    0.5.pow(max(0L, ageMs).toDouble() / halfLifeMs)

private fun favWeight(e: PickEvent): Double = when (e.kind) {
    PickKind.MANUAL -> PickTuning.W_MANUAL
    PickKind.SWIPED -> PickTuning.W_SWIPED_BASE +
        min(PickTuning.W_SWIPED_MAX_BONUS, PickTuning.W_SWIPED_PER_SWIPE * e.swipes)
    PickKind.UP_NEXT -> PickTuning.W_UP_NEXT
    else -> PickTuning.W_LEGACY
}

internal fun idleText(ms: Long): String {
    val minutes = max(0L, ms) / MINUTE_MS
    return when {
        minutes < 60 -> "$minutes min"
        minutes < 48 * 60 -> "${minutes / 60} h"
        else -> "${minutes / (24 * 60)} d"
    }
}

private fun reasonFor(s: Scored, now: Long): String {
    val a = s.account
    if (a.lastCheckIn <= 0L) return "Never used" + if (s.match > 1.0 && s.matchedSkill != null) " · Good for ${s.matchedSkill.label}" else ""
    val idle = idleText(now - a.lastCheckIn)
    val matchReason = if (s.match > 1.0 && s.matchedSkill != null) " · Good for ${s.matchedSkill.label}" else ""
    return when {
        s.favRatio >= 0.7 && s.picks >= 3 -> "Your go-to, idle $idle$matchReason"
        s.variety >= 1.24 && s.favRatio < 0.4 -> "Due a turn, idle $idle$matchReason"
        else -> "Idle $idle$matchReason"
    }
}

/** The card's top-line label, matching the same rules as [reasonFor]. */
private fun labelFor(s: Scored): String {
    val a = s.account
    if (a.lastCheckIn <= 0L) return "Never used"
    return when {
        s.favRatio >= 0.7 && s.picks >= 3 -> "Your go-to"
        s.variety >= 1.24 && s.favRatio < 0.4 -> "Due a turn"
        else -> "Ready"
    }
}

/** The card's headline: how long the account has been idle, or "New" when it was never used. */
private fun idleHeadline(s: Scored, now: Long): String =
    if (s.account.lastCheckIn <= 0L) "New" else idleText(now - s.account.lastCheckIn)

/**
 * The account Up next should suggest, or null when none is ready.
 *
 * [events] is the person's pick history (check-ins with how they were made, plus swipes); with
 * no events the pick is simply the coldest account. A swipe keeps that account off the card for
 * the rest of the current swipe run, as long as another ready account exists; after that it
 * only carries a fading penalty.
 */
fun pickNext(
    accounts: List<Account>,
    now: Long,
    events: List<PickEvent> = emptyList(),
    windowMinutesFor: (Account) -> Int = { DEFAULT_WINDOW_MINUTES },
    needs: Skill? = null
): Pick? {
    val ready = accounts.filter { it.isReady(now) }
    if (ready.isEmpty()) return null

    val picks = events.filter { it.kind != PickKind.SWIPE }
    val swipes = events.filter { it.kind == PickKind.SWIPE }
    val picksBy = picks.groupBy { it.accountId }
    val swipesBy = swipes.groupBy { it.accountId }

    // The current swipe run: swipes after the latest check-in and within the last few hours.
    val lastPickTs = picks.maxOfOrNull { it.ts } ?: 0L
    val runStart = max(lastPickTs, now - PickTuning.SESSION_MS)
    val swipedAt = HashMap<Long, Long>()
    for (e in swipes) {
        if (e.ts <= runStart) continue
        val seen = swipedAt[e.accountId]
        if (seen == null || e.ts > seen) swipedAt[e.accountId] = e.ts
    }
    val fresh = ready.filter { it.id !in swipedAt }
    val pool = if (fresh.isNotEmpty()) fresh else ready

    val favHalfLifeMs = PickTuning.FAV_HALF_LIFE_DAYS * 24.0 * HOUR_MS
    val swipeHalfLifeMs = PickTuning.SWIPE_HALF_LIFE_HOURS * HOUR_MS
    val points = pool.associate { a ->
        var sum = 0.0
        for (e in picksBy[a.id].orEmpty()) sum += favWeight(e) * decay(now - e.ts, favHalfLifeMs)
        a.id to sum
    }
    // Weak evidence stays weak: a favourite needs real, recent, deliberate picks behind it.
    val fullPoints = max(PickTuning.FAV_FULL_POINTS, points.values.maxOrNull() ?: 0.0)

    val scored = pool.map { a ->
        val windowHours = max(MIN_WINDOW_MINUTES, windowMinutesFor(a)) / 60.0
        val r = if (a.lastCheckIn <= 0L) PickTuning.IDLE_CAP
        else min(PickTuning.IDLE_CAP, max(0L, now - a.lastCheckIn).toDouble() / HOUR_MS / windowHours)
        val idle = ln(1.0 + r)

        val favRatio = (points[a.id] ?: 0.0) / fullPoints
        val fav = PickTuning.FAV_FLOOR + PickTuning.FAV_SPAN * favRatio

        // Only swipes from this ready period count; a reset since then wipes them.
        var swipeSum = 0.0
        for (e in swipesBy[a.id].orEmpty()) if (e.ts >= a.resetAt) swipeSum += decay(now - e.ts, swipeHalfLifeMs)
        val penalty = 1.0 - PickTuning.SWIPE_MAX_CUT * min(1.0, swipeSum)

        val lastOwn = picksBy[a.id]?.maxOf { it.ts } ?: 0L
        val turnsMissed = min(PickTuning.VARIETY_MAX_TURNS, picks.count { it.ts > lastOwn })
        val variety = 1.0 + PickTuning.VARIETY_STEP * turnsMissed

        val match = matchFactor(a, needs)
        Scored(a, idle * fav * penalty * variety * match, favRatio, variety, match,
            needs?.takeIf { it in a.bestFor }, picksBy[a.id]?.size ?: 0)
    }

    val best = if (fresh.isNotEmpty()) {
        scored.sortedWith(
            compareByDescending<Scored> { Math.round(it.score * 1e9) }
                .thenBy { if (it.account.lastCheckIn <= 0L) Long.MIN_VALUE else it.account.lastCheckIn }
                .thenBy { it.picks }
                .thenBy { it.account.id }
        ).first()
    } else {
        // Every ready account was swiped: the one swiped longest ago comes back first.
        scored.sortedWith(compareBy<Scored>({ swipedAt[it.account.id] ?: 0L }, { it.account.id })).first()
    }
    return Pick(best.account, reasonFor(best, now), labelFor(best), idleHeadline(best, now))
}

/**
 * Ready accounts in the order the smart picker would offer them: the first is what [pickNext]
 * suggests, the second is what it would suggest next, and so on. Built by repeating [pickNext]
 * so there is only one set of rules.
 */
fun rankNext(
    accounts: List<Account>,
    now: Long,
    events: List<PickEvent> = emptyList(),
    windowMinutesFor: (Account) -> Int = { DEFAULT_WINDOW_MINUTES },
    needs: Skill? = null
): List<Account> {
    val out = ArrayList<Account>()
    var rest = accounts.filter { it.isReady(now) }
    while (rest.isNotEmpty()) {
        val best = pickNext(rest, now, events, windowMinutesFor, needs)?.account ?: break
        out += best
        rest = rest.filter { it.id != best.id }
    }
    return out
}
