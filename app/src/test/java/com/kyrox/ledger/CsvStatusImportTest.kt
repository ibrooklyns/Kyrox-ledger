package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CsvStatusImportTest {
    private fun future(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(System.currentTimeMillis() + 3 * 3_600_000L))

    private fun import(status: String) = rowsToImport(
        parseTable("name,email,status,reset_time\nA,a@x.com,$status,${future()}")
    ).single()

    @Test fun runningStaysRunning() {
        val r = import("running")
        assertTrue(r.active); assertTrue(r.resetAt > 0L); assertFalse(r.limited)
    }

    @Test fun coolingStaysCooling() {
        assertTrue(import("cooling").limited)
    }

    @Test fun readyOrMissingStatusKeepsTimerAsLimit() {
        assertTrue(import("ready").limited)
        val r = rowsToImport(parseTable("name,email,reset_time\nA,a@x.com,${future()}")).single()
        assertTrue(r.limited)
    }

    @Test fun notInUseKeepsItsTimerOnExport() {
        val a = Account(id = 1, name = "A", email = "a@x.com", active = false, resetAt = System.currentTimeMillis() + 3_600_000L, limited = true)
        val csv = accountsToCsv(listOf(a), includeActivity = true, now = System.currentTimeMillis())
        val back = rowsToImport(parseTable(csv)).single()
        assertFalse(back.active); assertTrue(back.resetAt > 0L)
    }

    @Test fun helperRule() {
        assertFalse(importLimited(" Running ")); assertTrue(importLimited("")); assertEquals(true, importLimited("not in use"))
    }
}
