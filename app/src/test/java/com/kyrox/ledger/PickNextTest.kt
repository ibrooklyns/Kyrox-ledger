package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PickNextTest {
    private val now = 100L * 24 * HOUR_MS
    private fun h(hours: Double) = (hours * HOUR_MS).toLong()
    private fun ago(hours: Double) = now - h(hours)

    private fun account(
        id: Long,
        position: Int = 0,
        active: Boolean = true,
        resetAt: Long = 0L,
        lastCheckIn: Long = 0L
    ) = Account(
        id = id,
        name = "Account $id",
        email = "a$id@example.test",
        position = position,
        active = active,
        resetAt = resetAt,
        lastCheckIn = lastCheckIn
    )

    private fun pickId(list: List<Account>, events: List<PickEvent> = emptyList()): Long? =
        pickNext(list, now, events) { 300 }?.account?.id

    private fun manual(id: Long, vararg agesHours: Double) =
        agesHours.map { PickEvent(id, ago(it), PickKind.MANUAL) }

    @Test fun emptyListReturnsNull() {
        assertNull(pickNext(emptyList(), now))
    }

    @Test fun nothingReadyReturnsNull() {
        assertNull(pickNext(listOf(account(1, resetAt = now + 1)), now))
    }

    @Test fun inactiveAccountsAreExcluded() {
        assertNull(pickNext(listOf(account(1, active = false)), now))
    }

    @Test fun neverUsedBeatsUsed() {
        val pick = pickNext(listOf(account(1, lastCheckIn = ago(30.0)), account(2)), now)
        assertEquals(2L, pick?.account?.id)
        assertEquals("Never used", pick?.reason)
    }

    @Test fun coldestWinsWithNoHistory() {
        val pick = pickNext(listOf(account(1, lastCheckIn = ago(6.0)), account(2, lastCheckIn = ago(20.0))), now)
        assertNotNull(pick)
        assertEquals(2L, pick!!.account.id)
        assertTrue(pick.reason.startsWith("Idle"))
    }

    @Test fun listOrderNeverDecidesATie() {
        val first = account(1, position = 9, lastCheckIn = ago(10.0))
        val second = account(2, position = 0, lastCheckIn = ago(10.0))
        assertEquals(1L, pickId(listOf(first, second)))
        assertEquals(1L, pickId(listOf(second, first)))
    }

    @Test fun sameInputAlwaysReturnsSamePick() {
        val list = listOf(account(3, lastCheckIn = ago(5.0)), account(1, lastCheckIn = ago(5.0)), account(2))
        assertEquals(pickNext(list, now), pickNext(list, now))
    }

    @Test fun favouriteBeatsEqualIdle() {
        val list = listOf(account(1, lastCheckIn = ago(10.0)), account(2, lastCheckIn = ago(10.0)))
        assertEquals(1L, pickId(list, manual(1, 30.0, 54.0)))
    }

    @Test fun veryColdNeglectedAccountBeatsLukewarmFavourite() {
        val list = listOf(account(1, lastCheckIn = ago(6.0)), account(2, lastCheckIn = ago(48.0)))
        assertEquals(2L, pickId(list, manual(1, 6.0, 30.0, 54.0, 78.0, 102.0)))
    }

    @Test fun coldFavouriteBeatsNeglectedAccount() {
        val list = listOf(account(1, lastCheckIn = ago(12.0)), account(2, lastCheckIn = ago(48.0)))
        assertEquals(1L, pickId(list, manual(1, 12.0, 36.0, 60.0, 84.0, 108.0)))
    }

    @Test fun acceptingSuggestionsDoesNotMakeFavourites() {
        val list = listOf(account(1, lastCheckIn = ago(10.0)), account(2, lastCheckIn = ago(10.0)))
        val accepted = listOf(1.0, 3.0, 5.0, 7.0, 9.0).map { PickEvent(1, ago(it), PickKind.UP_NEXT) }
        assertEquals(2L, pickId(list, accepted))
    }

    @Test fun swipedAccountLeavesTheCardAtOnce() {
        val list = listOf(account(1, lastCheckIn = ago(30.0)), account(2, lastCheckIn = ago(10.0)))
        assertEquals(2L, pickId(list, listOf(PickEvent(1, now - 60_000, PickKind.SWIPE))))
    }

    @Test fun whenEverythingIsSwipedTheOldestSwipeComesBackFirst() {
        val list = listOf(account(1, lastCheckIn = ago(30.0)), account(2, lastCheckIn = ago(10.0)))
        val swipes = listOf(
            PickEvent(1, now - 600_000, PickKind.SWIPE),
            PickEvent(2, now - 300_000, PickKind.SWIPE)
        )
        assertEquals(1L, pickId(list, swipes))
    }

    @Test fun swipeRunEndsAtTheNextCheckIn() {
        val list = listOf(account(1, lastCheckIn = ago(30.0)), account(2, lastCheckIn = ago(10.0)))
        val events = listOf(
            PickEvent(1, ago(2.0), PickKind.SWIPE),
            PickEvent(3, ago(1.0), PickKind.MANUAL)
        )
        assertEquals(1L, pickId(list, events))
    }

    @Test fun swipePenaltyFadesAndResetsWithTheWindow() {
        val pick = PickEvent(3, ago(0.5), PickKind.MANUAL)
        val a = account(1, lastCheckIn = ago(10.0))
        val b = account(2, lastCheckIn = ago(8.0))
        // A fresh swipe on the colder account lets the other one lead.
        assertEquals(2L, pickId(listOf(a, b), listOf(pick, PickEvent(1, ago(1.0), PickKind.SWIPE))))
        // The same swipe a day and a half ago has faded away.
        assertEquals(1L, pickId(listOf(a, b), listOf(pick, PickEvent(1, ago(40.0), PickKind.SWIPE))))
        // A swipe from before the account's latest reset no longer counts.
        val reset = a.copy(resetAt = ago(0.5))
        assertEquals(1L, pickId(listOf(reset, b), listOf(pick, PickEvent(1, ago(1.0), PickKind.SWIPE))))
    }

    @Test fun acceptingEveryPickRotatesEvenly() {
        var accounts = (1L..10L).map { account(it) }
        val events = ArrayList<PickEvent>()
        val counts = HashMap<Long, Int>()
        var t = now
        repeat(150) {
            t += 2 * HOUR_MS
            val pick = pickNext(accounts, t, events) { 300 } ?: return@repeat
            events.add(PickEvent(pick.account.id, t, PickKind.UP_NEXT))
            accounts = accounts.map {
                if (it.id == pick.account.id) it.copy(lastCheckIn = t, resetAt = t + 5 * HOUR_MS) else it
            }
            counts[pick.account.id] = (counts[pick.account.id] ?: 0) + 1
        }
        assertEquals(10, counts.size)
        counts.values.forEach { assertTrue("uneven rotation: $counts", it in 12..18) }
    }

    @Test fun oldHistoryDoesNotKeepAnOldLoopAlive() {
        // Four accounts were checked in over and over before picks were tracked.
        val legacy = (0 until 60).map { PickEvent((it % 4 + 1).toLong(), ago((60 - it) * 5.0), PickKind.LEGACY) }
        var accounts = (1L..10L).map { account(it) }
        val events = ArrayList(legacy)
        val counts = HashMap<Long, Int>()
        var t = now
        repeat(100) {
            t += 2 * HOUR_MS
            val pick = pickNext(accounts, t, events) { 300 } ?: return@repeat
            events.add(PickEvent(pick.account.id, t, PickKind.UP_NEXT))
            accounts = accounts.map {
                if (it.id == pick.account.id) it.copy(lastCheckIn = t, resetAt = t + 5 * HOUR_MS) else it
            }
            counts[pick.account.id] = (counts[pick.account.id] ?: 0) + 1
        }
        assertEquals(10, counts.size)
        counts.values.forEach { assertTrue("loop survived: $counts", it in 7..13) }
    }
}
