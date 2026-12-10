package com.kyrox.ledger

data class AccountWaste(
    val accountId: Long,
    val capacityWindows: Int,
    val usedWindows: Int,
    val unusedWindows: Int
)

data class AccountCost(
    val accountId: Long,
    val checkIns: Int,
    val costPerCheckIn: Double?,
    val lowUse: Boolean
)

data class InsightsResult(
    val waste: List<AccountWaste>,
    val unusedWindows: Int,
    val costs: List<AccountCost>,
    val lowUseCount: Int,
    val lowUseMonthlyBudget: Double
)

const val LOW_USE_CHECKINS = 4

fun insights(
    accounts: List<Account>,
    history: List<HistoryEntry>,
    now: Long,
    rangeDays: Int,
    globalWindowMinutes: Int,
    overrides: Map<Provider, Int> = ProviderWindows.current
): InsightsResult {
    val days = rangeDays.coerceIn(1, 30)
    val start = now - days * DAY_MS
    val since30 = now - 30 * DAY_MS
    val checkIns = history.filter { it.isCheckIn }
    val waste = accounts.filter { it.active }.map { account ->
        val accountHistory = checkIns.filter { it.accountId == account.id }
        val first = accountHistory.minOfOrNull { it.ts }
        val effectiveStart = maxOf(start, first ?: start)
        val windowMs = windowFor(account, globalWindowMinutes, overrides) * MINUTE_MS
        val capacity = if (effectiveStart > now) 0 else ((now - effectiveStart) / windowMs).toInt().coerceAtLeast(0)
        val used = accountHistory.asSequence().filter { it.ts in effectiveStart..now }
            .map { ((it.ts - effectiveStart) / windowMs).toInt() }.distinct().count()
        val unused = (capacity - used).coerceAtLeast(0)
        AccountWaste(account.id, capacity, used, unused)
    }.sortedByDescending { it.unusedWindows }
    val costs = accounts.filter { it.plan == Plan.PAID }.map { account ->
        val count = checkIns.count { it.accountId == account.id && it.ts >= since30 && it.ts <= now }
        val cost = if (count == 0 || account.budget == null) null else account.budget / count
        AccountCost(account.id, count, cost, count < LOW_USE_CHECKINS)
    }
    val low = costs.filter { it.lowUse }
    return InsightsResult(
        waste, waste.sumOf { it.unusedWindows }, costs,
        low.size, low.sumOf { accounts.firstOrNull { a -> a.id == it.accountId }?.budget ?: 0.0 }
    )
}
