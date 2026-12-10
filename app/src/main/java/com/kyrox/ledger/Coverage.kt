package com.kyrox.ledger

/** The account Up next suggests, with a short reason shown on the card. See SmartPick.kt. */
data class Pick(
    val account: Account,
    val reason: String,
    /** Short label for the card's top line, e.g. "Due a turn". Blank falls back to [reason]. */
    val label: String = "",
    /** The idle time shown as the card's headline, e.g. "22 h". */
    val idle: String = ""
)

fun nextReadyAt(accounts: List<Account>, now: Long): Long? =
    accounts.asSequence().filter { it.active && it.resetAt > now }.minOfOrNull { it.resetAt }

fun waitUntilReady(accounts: List<Account>, now: Long): Long? {
    if (accounts.none { it.active }) return null
    if (accounts.any { it.isReady(now) }) return 0L
    return nextReadyAt(accounts, now)?.minus(now)
}
