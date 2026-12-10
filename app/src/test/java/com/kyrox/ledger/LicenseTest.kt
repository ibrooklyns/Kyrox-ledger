package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.time.LocalDate

class LicenseTest {
    private val pair: KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val device = License.hashOf("test-device")
    private val day = LocalDate.of(2026, 12, 9).toEpochDay()

    private fun makeKey(hash: ByteArray = device, name: String = "Abel"): String {
        val payload = License.payload(hash, day, name)
        val der = Signature.getInstance("SHA256withECDSA").apply { initSign(pair.private); update(payload) }.sign()
        return License.format(payload, License.derToRaw(der))
    }

    @Test fun validKeyPasses() {
        val c = License.check(makeKey(), device, pair.public)
        assertTrue(c is License.Check.Valid)
        c as License.Check.Valid
        assertEquals("Abel", c.info.name)
        assertEquals(LocalDate.of(2026, 12, 9), c.info.issued)
    }

    @Test fun otherDeviceFails() {
        assertEquals(License.Check.OtherDevice, License.check(makeKey(), License.hashOf("other"), pair.public))
    }

    @Test fun tamperedKeyFails() {
        val key = makeKey()
        val body = License.normalize(key).toCharArray()
        val i = 20
        body[i] = if (body[i] == 'A') 'B' else 'A'
        assertEquals(License.Check.Invalid, License.check(String(body), device, pair.public))
    }

    @Test fun formattingIsIgnored() {
        val key = makeKey()
        val messy = " " + key.lowercase().replace("-", " ") + "\n"
        assertTrue(License.check(messy, device, pair.public) is License.Check.Valid)
        assertTrue(License.check(License.normalize(key), device, pair.public) is License.Check.Valid)
    }

    @Test fun garbageDoesNotCrash() {
        listOf("", "KLP-", "hello world", "KLP-11111-00000", "A".repeat(500)).forEach {
            assertEquals(License.Check.Invalid, License.check(it, device, pair.public))
        }
    }

    @Test fun wrongSignerFails() {
        val other = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        assertEquals(License.Check.Invalid, License.check(makeKey(), device, other.public))
    }

    @Test fun shippedPublicKeyLoads() {
        License.decodePublicKey("MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEwB9RFvRn1ArJQbNTVjsvk26oZW5CcNb7GmxAYIriqvUyqEUg2FhmKVcxJBSls4JgRjXmbGuJ+wRLJ0G91j3rZQ==")
    }

    @Test fun deviceCodeRoundTrips() {
        val code = License.deviceCode(device)
        assertEquals(19, code.length)
        assertTrue(Base32.decode(code.replace("-", ""))!!.contentEquals(device))
    }
}
