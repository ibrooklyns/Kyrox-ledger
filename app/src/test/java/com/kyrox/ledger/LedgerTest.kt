package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerTest {
    private val now = 1_800_000_000_000L
    private val today0 = startOfDay(now)

    private fun acct(
        id: Long,
        name: String,
        provider: Provider = Provider.CLAUDE,
        group: String = "",
        active: Boolean = true,
        resetAt: Long = 0L,
        title: String = "",
        details: String = "",
        lastCheckIn: Long = 0L,
        position: Int = 0
    ) = Account(
        id = id, name = name, email = "$name@x.com", group = group, active = active, resetAt = resetAt,
        taskTitle = title, lastTask = details, lastCheckIn = lastCheckIn, position = position, provider = provider
    )

    private fun entry(id: Long, accountId: Long, ts: Long, task: String = "") =
        HistoryEntry(id = id, accountId = accountId, ts = ts, task = task)

    private val alpha = acct(1, "Alpha", Provider.CLAUDE, "Work")
    private val beta = acct(2, "Beta", Provider.CHATGPT, "Home")
    private val gamma = acct(3, "Gamma", Provider.CLAUDE, "")
    private val accounts = listOf(alpha, beta, gamma)

    private val log = listOf(
        entry(1, 1, now - 1 * HOUR_MS, "Draft chapter two"),
        entry(2, 2, now - 2 * HOUR_MS, "Refactor parser"),
        entry(3, 3, now - 3 * DAY_MS, "Draft slides"),
        entry(4, 1, now - 40 * DAY_MS, "Old chapter notes"),
        entry(5, 99, now - 5 * HOUR_MS, "Ghost task")   // account 99 was deleted
    )

    private fun ids(f: LedgerFilter) = filterLedger(log, accounts, f, now).map { it.id }

    // ---- filtering -------------------------------------------------------------------------

    @Test fun noFilterKeepsEverythingOldestFirst() {
        assertEquals(listOf(4L, 3L, 5L, 2L, 1L), ids(LedgerFilter()))
    }

    @Test fun equalTimestampsKeepAStableOrder() {
        val tied = listOf(entry(7, 1, now), entry(9, 1, now), entry(8, 1, now))
        assertEquals(listOf(7L, 8L, 9L), filterLedger(tied, accounts, LedgerFilter(), now).map { it.id })
    }

    @Test fun serviceFilter() {
        assertEquals(listOf(4L, 3L, 1L), ids(LedgerFilter(provider = Provider.CLAUDE)))
        assertEquals(listOf(2L), ids(LedgerFilter(provider = Provider.CHATGPT)))
    }

    @Test fun groupFilterIgnoresCaseAndMatchesNoGroup() {
        assertEquals(listOf(4L, 1L), ids(LedgerFilter(group = "work")))
        assertEquals(listOf(3L), ids(LedgerFilter(group = "")))
    }

    @Test fun deletedAccountsNeverMatchServiceOrGroup() {
        assertFalse(5L in ids(LedgerFilter(provider = Provider.CLAUDE)))
        assertFalse(5L in ids(LedgerFilter(group = "")))
        assertTrue(5L in ids(LedgerFilter()))
    }

    @Test fun rangeStartsAtTheOldestIncludedDay() {
        // 7 days = today + the 6 days before it.
        assertEquals(listOf(3L, 5L, 2L, 1L), ids(LedgerFilter(range = LedgerRange.WEEK)))
        assertEquals(listOf(3L, 5L, 2L, 1L), ids(LedgerFilter(range = LedgerRange.MONTH)))
        assertEquals(today0 - 6 * DAY_MS, ledgerSince(LedgerRange.WEEK, now))
        assertEquals(0L, ledgerSince(LedgerRange.ALL, now))
    }

    @Test fun rangeIncludesAnEntryFromTheFirstMinuteOfTheOldestDay() {
        val edge = entry(10, 1, ledgerSince(LedgerRange.WEEK, now))
        val before = entry(11, 1, ledgerSince(LedgerRange.WEEK, now) - 1)
        val out = filterLedger(listOf(edge, before), accounts, LedgerFilter(range = LedgerRange.WEEK), now)
        assertEquals(listOf(10L), out.map { it.id })
    }

    @Test fun filtersCombine() {
        val f = LedgerFilter(provider = Provider.CLAUDE, group = "Work", range = LedgerRange.WEEK)
        assertEquals(listOf(1L), ids(f))
    }

    // ---- search ----------------------------------------------------------------------------

    @Test fun searchMatchesTaskTextIgnoringCase() {
        assertEquals(listOf(3L, 1L), ids(LedgerFilter(query = "DRAFT")))
    }

    @Test fun searchMatchesAccountName() {
        assertEquals(listOf(2L), ids(LedgerFilter(query = "beta")))
    }

    @Test fun searchWordsMayComeFromNameAndTaskInAnyOrder() {
        // Alpha's two chapter entries (ids 1 and 4) both match; Beta's do not.
        assertEquals(listOf(4L, 1L), ids(LedgerFilter(query = "chapter alpha")))
        assertEquals(listOf(4L, 1L), ids(LedgerFilter(query = "  Alpha   chapter ")))
        assertEquals(emptyList<Long>(), ids(LedgerFilter(query = "beta chapter")))
    }

    @Test fun blankSearchDoesNotFilter() {
        assertEquals(5, ids(LedgerFilter(query = "   ")).size)
        assertTrue(searchTokens("  ").isEmpty())
    }

    @Test fun searchFindsTaskOfADeletedAccount() {
        assertEquals(listOf(5L), ids(LedgerFilter(query = "ghost")))
    }

    @Test fun searchFallsBackToEmailWhenNameIsBlank() {
        val noName = acct(4, "").copy(email = "zed@x.com")
        val out = filterLedger(listOf(entry(20, 4, now)), listOf(noName), LedgerFilter(query = "zed"), now)
        assertEquals(1, out.size)
        assertEquals("zed@x.com", ledgerName(noName))
    }

    @Test fun isActiveReflectsAnyNarrowing() {
        assertFalse(LedgerFilter().isActive)
        assertTrue(LedgerFilter(provider = Provider.GROK).isActive)
        assertTrue(LedgerFilter(group = "").isActive)
        assertTrue(LedgerFilter(range = LedgerRange.MONTH).isActive)
        assertTrue(LedgerFilter(query = "x").isActive)
        assertFalse(LedgerFilter(query = "  ").isActive)
    }

    // ---- paging ----------------------------------------------------------------------------

    private fun many(n: Int) = (1..n).map { entry(it.toLong(), 1, now - it * MINUTE_MS) }

    @Test fun firstPageIsThirtyAndShowMoreAddsThirty() {
        val all = many(75)
        assertEquals(30, ledgerPage(all, LEDGER_PAGE).size)
        assertEquals(30, ledgerMoreCount(75, 30))
        assertEquals(60, ledgerNextShown(75, 30))
        assertEquals(15, ledgerMoreCount(75, 60))
        assertEquals(75, ledgerNextShown(75, 60))
        assertEquals(0, ledgerMoreCount(75, 75))
        assertEquals(75, ledgerNextShown(75, 75))
    }

    @Test fun pagingNeverOvershootsOrGoesNegative() {
        assertEquals(0, ledgerMoreCount(10, 30))
        assertEquals(0, ledgerMoreCount(0, 30))
        assertEquals(10, ledgerPage(many(10), 30).size)
        assertEquals(0, ledgerPage(many(10), -5).size)
    }

    @Test fun pagesKeepTheOldestEntriesFirst() {
        val sorted = filterLedger(many(75), accounts, LedgerFilter(), now)
        assertEquals((46L..75L).reversed(), ledgerPage(sorted, LEDGER_PAGE).map { it.id })
    }

    @Test fun dayGroupingOfAPageReusesTheStatsHelper() {
        val page = ledgerPage(filterLedger(log, accounts, LedgerFilter(), now), 30)
        val days = groupActivityByDay(page)
        assertEquals(days.map { it.dayStart }, days.map { it.dayStart }.sorted())
        assertEquals(page.size, days.sumOf { it.entries.size })
    }

    // ---- empty states and chip options ------------------------------------------------------

    @Test fun emptyKinds() {
        assertEquals(LedgerEmpty.NONE, ledgerEmptyKind(10, 3))
        assertEquals(LedgerEmpty.NO_HISTORY, ledgerEmptyKind(0, 0))
        assertEquals(LedgerEmpty.NO_MATCH, ledgerEmptyKind(10, 0))
    }

    @Test fun serviceOptionsFollowTheProviderOrderOnce() {
        val list = listOf(beta, alpha, gamma)
        assertEquals(listOf(Provider.CLAUDE, Provider.CHATGPT), ledgerProviders(list))
        assertEquals(emptyList<Provider>(), ledgerProviders(emptyList()))
    }

    @Test fun groupOptions() {
        val created = listOf(GroupInfo("Home"), GroupInfo("Work"), GroupInfo("Empty"))
        // Created groups first (even empty ones), then "No group" because Gamma has none.
        assertEquals(listOf("Home", "Work", "Empty", ""), ledgerGroupOptions(accounts, created))
        // A group that exists only on an account is still offered, once, ignoring case.
        val extra = accounts + acct(4, "Delta", group = "work") + acct(5, "Eps", group = "Side")
        assertEquals(listOf("Home", "Work", "Empty", "Side", ""), ledgerGroupOptions(extra, created))
        // No named group anywhere: no chips at all.
        assertEquals(emptyList<String>(), ledgerGroupOptions(listOf(gamma), emptyList()))
        // Everyone grouped: no "No group" chip.
        assertEquals(listOf("Work", "Home"), ledgerGroupOptions(listOf(alpha, beta), emptyList()))
    }

    // ---- Now -------------------------------------------------------------------------------

    @Test fun nowListsOnlyActiveAccountsWithATask() {
        val list = listOf(
            acct(1, "A", title = "Write"),
            acct(2, "B"),                                   // no task
            acct(3, "C", title = "Idle one", active = false), // not in use
            acct(4, "D", details = "Only details")           // legacy / details only
        )
        assertEquals(setOf(1L, 4L), nowItems(list, now).map { it.account.id }.toSet())
    }

    @Test fun nowPutsReadyFirstThenSoonestReset() {
        val list = listOf(
            acct(1, "Late", title = "t1", resetAt = now + 3 * HOUR_MS),
            acct(2, "Ready old", title = "t2", resetAt = now - HOUR_MS, lastCheckIn = now - 9 * HOUR_MS),
            acct(3, "Soon", title = "t3", resetAt = now + 10 * MINUTE_MS),
            acct(4, "Ready new", title = "t4", resetAt = 0L, lastCheckIn = now - HOUR_MS)
        )
        val out = nowItems(list, now)
        assertEquals(listOf(4L, 2L, 3L, 1L), out.map { it.account.id })
        assertEquals(
            listOf(NowStatus.READY, NowStatus.READY, NowStatus.COOLING, NowStatus.COOLING),
            out.map { it.status }
        )
    }

    @Test fun nowOrderIsDeterministicOnTies() {
        val list = listOf(
            acct(5, "E", title = "x", position = 1),
            acct(4, "D", title = "x", position = 1),
            acct(6, "F", title = "x", position = 0)
        )
        assertEquals(listOf(6L, 4L, 5L), nowItems(list, now).map { it.account.id })
        assertEquals(nowItems(list, now), nowItems(list.reversed(), now))
    }

    @Test fun nowTitleFallsBackToDetails() {
        val out = nowItems(listOf(acct(1, "A", details = "  Just notes  ")), now)
        assertEquals(1, out.size)
        assertTrue(out[0].title.isNotBlank())
    }

    @Test fun nowStatusText() {
        assertEquals("Ready", nowStatusText(acct(1, "A", title = "t"), now))
        val cooling = nowStatusText(acct(1, "A", title = "t", resetAt = now + 36 * MINUTE_MS), now)
        assertTrue(cooling, cooling.startsWith("Cooling · "))
        assertTrue(cooling, cooling.endsWith("in 36m"))
    }

    @Test fun nowCheckInText() {
        assertEquals("Not checked in yet", nowCheckInText(acct(1, "A"), now))
        assertEquals("Checked in 2h ago", nowCheckInText(acct(1, "A", lastCheckIn = now - 2 * HOUR_MS), now))
    }

    // ---- tab safety ------------------------------------------------------------------------

    @Test fun savedTabNamesNeverCrash() {
        assertEquals(MainTab.LEDGER, parseMainTab("GROUPS"))   // saved before the rename
        assertEquals(MainTab.LEDGER, parseMainTab("LEDGER"))
        assertEquals(MainTab.PROJECTS, parseMainTab("STATS"))
        assertEquals(MainTab.PROMPTS, parseMainTab("RESET"))   // the old Resets tab became the Prompt board
        assertEquals(MainTab.ACCOUNTS, parseMainTab("PLANS"))  // unknown
        assertEquals(MainTab.ACCOUNTS, parseMainTab(""))
        assertEquals(MainTab.ACCOUNTS, parseMainTab(null))
    }
}
