package com.kyrox.ledger

/**
 * What the free version allows. Pro removes every limit here. Limits only block adding:
 * data that is already over them (imports, restores, a removed license) is never touched.
 */
object ProLimits {
    const val FREE_PER_PROVIDER = 2
    const val FREE_PROVIDERS = 5

    /** Accent indexes open to free users: 0 = Auto, 1 = Blue. */
    fun accentFree(index: Int): Boolean = index == 0 || index == 1

    /** The accent actually applied: a locked pick falls back to Auto for free users (the saved pick is kept). */
    fun effective(pick: AccentPick, pro: Boolean): AccentPick =
        if (pro || accentFree(pick.index)) pick else pick.copy(index = 0)

    /**
     * Why an account on [provider] can't be added (or moved there when [movingId] is the edited account),
     * or null when it can. [accounts] is the current list.
     */
    fun blockReason(accounts: List<Account>, provider: Provider, pro: Boolean, movingId: Long? = null): String? {
        if (pro) return null
        val others = accounts.filter { it.id != movingId }
        if (others.count { it.provider == provider } >= FREE_PER_PROVIDER) {
            return "Free version: $FREE_PER_PROVIDER accounts per AI service. Get Pro for more."
        }
        val used = others.map { it.provider }.toSet()
        if (provider !in used && used.size >= FREE_PROVIDERS) {
            return "Free version: $FREE_PROVIDERS AI services. Get Pro for more."
        }
        return null
    }

    fun overFree(accounts: List<Account>): Boolean =
        accounts.groupBy { it.provider }.let { g -> g.size > FREE_PROVIDERS || g.values.any { it.size > FREE_PER_PROVIDER } }
}
