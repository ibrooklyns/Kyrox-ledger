package com.kyrox.ledger

import org.junit.Assert.*
import org.junit.Test

class EmailToolsTest {
    @Test fun normalizationTrimsAndLowercases() { assertEquals("a@b.com", normalizeEmail("  A@B.COM ")) }
    @Test fun validShapeAndInvalidShapes() {
        assertTrue(isEmailShape("a@b.com"))
        listOf("", "a", "a@b", "@b.com", "a@.com", "a@b.", "a@@b.com", "a b@c.com").forEach { assertFalse(isEmailShape(it)) }
    }
    @Test fun duplicateAcrossServicesAndEditingException() {
        val account = Account(1, "First", "A@B.COM", provider = Provider.CLAUDE)
        val list = listOf(account)
        assertEquals(account, duplicateEmailAccount(list, " a@b.com "))
        assertNull(duplicateEmailAccount(list, "a@b.com", exceptId = 1))
        assertNull(duplicateEmailAccount(list, "", exceptId = 1))
    }
}
