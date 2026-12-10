package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NameIdeasTest {
    private fun ideas(email: String, taken: List<String> = emptyList()) = nameIdeasFromEmail(email, taken)

    @Test fun runTogetherNameDropsMiddleInitial() {
        assertEquals(listOf("David Singleton", "David S.", "D. Singleton"), ideas("davidjsingleton@gmail.com"))
    }

    @Test fun dotsAndMiddleInitialAreHandled() {
        val expected = listOf("David Singleton", "David S.", "D. Singleton")
        assertEquals(expected, ideas("david.j.singleton@gmail.com"))
        assertEquals(expected, ideas("david_singleton@gmail.com"))
    }

    @Test fun realWordStartingWithAClusterIsNotSplitAsInitial() {
        assertEquals("Anna Smith", ideas("annasmith@x.com").first())
        assertEquals("Abebe Kebede", ideas("abebekebede@x.com").first())
        assertEquals("Maria Johnson", ideas("mariajohnson@x.com").first())
    }

    @Test fun numbersAreDroppedByDefault() {
        assertEquals("David Singleton", ideas("david.singleton28@x.com").first())
        assertTrue(ideas("david.singleton28@x.com").none { it.any(Char::isDigit) })
    }

    @Test fun singleWordAddressAlsoOffersItsNumber() {
        assertEquals(listOf("Jan", "Jan 2873456"), ideas("jan2873456@example.com"))
    }

    @Test fun numberReturnsWhenPlainIdeasAreTaken() {
        val taken = listOf("David Singleton", "David S.", "D. Singleton")
        assertEquals(listOf("David Singleton 28", "David S. 28"), ideas("david.singleton28@x.com", taken))
    }

    @Test fun unclearAddressGetsABestGuess() {
        assertEquals(listOf("D. Sing", "Sing"), ideas("dsing92@x.com"))
    }

    @Test fun takenNamesAreSkippedAndTagIsIgnored() {
        assertEquals(listOf("David S.", "D. Singleton"), ideas("david+work@x.com".replace("david", "davidsingleton"), listOf("david singleton")))
    }

    @Test fun nothingUntilThereIsAnAt() {
        assertEquals(emptyList<String>(), ideas("davidsingleton"))
        assertEquals(emptyList<String>(), ideas("@gmail.com"))
        assertEquals(emptyList<String>(), ideas("1234@gmail.com"))
    }
}
